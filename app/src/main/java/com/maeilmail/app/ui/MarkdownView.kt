package com.maeilmail.app.ui

import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.maeilmail.app.account.Records
import com.maeilmail.app.data.Question
import com.maeilmail.app.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import org.json.JSONObject
import kotlin.math.roundToInt

/** 본문 끝 학습 기록 칸(이해도 · 내 메모)에 넘길 이 질문의 기록 */
data class StudyState(val item: Records.Item, val canCommit: Boolean, val repo: String?) {
    fun toJson(): JSONObject = JSONObject()
        .put("level", item.level.key ?: "new")
        .put("memo", item.memo ?: "")
        .put("memoAt", item.memoAt ?: JSONObject.NULL)
        .put("uncommitted", item.memoUncommitted)
        .put("canCommit", canCommit)
        .put("repo", repo ?: JSONObject.NULL)
        .put("draft", item.draft?.toJson() ?: JSONObject.NULL)
}

/** 본문 스크립트에 넘기는 초안 { text, at, base } */
fun Records.Draft.toJson(): JSONObject = JSONObject().put("text", text).put("at", at).put("base", base)

/**
 * 좌우로 밀면 손가락을 따라 함께 보일 이전·다음 질문. 본문 스크립트가 이 질문의 문서를 미리 그려 두고,
 * 넘기면 이것으로 그 질문을 바로 그린다. markdown이 ""이면 아직 읽지 못했거나 받아 둔 답변이 없다.
 */
data class Neighbor(
    val question: Question,
    val meta: String,
    val markdown: String,
    val study: StudyState?,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", question.id)
        .put("title", question.title)
        .put("meta", meta)
        .put("markdown", markdown)
        .put("study", study?.toJson() ?: JSONObject.NULL)
}

/**
 * 열어 둔 질문 화면에서 앱이 다른 질문으로 바꿀 때 새 문서가 들어오는 쪽 (본문의 링크 → 앞, 링크로 들른 질문에서 뒤로 → 뒤).
 * 본문 스크립트가 앱의 화면 전환과 같은 움직임으로 보인다. 좌우로 넘기는 것은 본문 스크립트가 따로 움직인다
 */
enum class DocEntry(internal val js: String) { Forward("forward"), Back("back") }

/** 화면이 본문 스크립트에 시키는 일 */
class ViewerController {
    internal var webView: WebView? = null

    /** 메모 창의 뒤로 가기: 펼친 목록을 닫거나, 겹친 곳 고르기를 그만두거나, 메모 창을 닫는다 (바뀐 것이 있으면 묻는다) */
    fun back() {
        webView?.evaluateJavascript("memoBack()", null)
    }

    /** 메모 창을 닫아도 되는지 묻는다 (저장하지 않은 변경이 있으면 초안 저장·버리기를 묻는다). 답은 본문 스크립트가 leave로 알린다 */
    fun requestLeave(seq: Int) {
        webView?.evaluateJavascript("requestLeave($seq)", null)
    }
}

/**
 * 마크다운 본문을 웹 서비스와 같은 방식(marked + Prism)으로 그린다. assets/viewer/viewer.html 참고.
 * WebView는 앱 화면이 하나를 두고 질문 화면마다 빌려 쓴다 (ViewerHost). 질문을 열면 새 질문만 그리고, 닫으면 앞 질문의 것을 비운다.
 * 한 화면에서 질문을 넘길 때도 render()로 내용만 바꾼다.
 * 본문 끝의 학습 기록도 이 안에서 그린다. 메모 편집기는 웹과 같은 memo-ui.js다.
 * 좌우로 밀어 옆 질문으로 넘기는 것도 본문 스크립트가 한다: 옆 질문을 미리 그려 두고 손가락을 따라 보이다가, 넘기면 navigate로 알린다.
 *
 * onRequest: 본문 스크립트가 앱에 부탁하는 일 (확인 창, 메모 저장 등). reply로 답하면 스크립트가 이어서 한다.
 */
@Composable
fun MarkdownView(
    /** 바뀌면 다시 그리고 맨 위로 올린다 (질문 ID) */
    key: String,
    meta: String,
    title: String,
    markdown: String,
    modifier: Modifier = Modifier,
    /** 이전·다음 질문: 좌우로 밀면 손가락을 따라 함께 보인다 */
    prev: Neighbor? = null,
    next: Neighbor? = null,
    /** 그 너머의 질문. 넘긴 직후 앱이 따라잡기 전에 한 번 더 넘겨도 옆 질문이 있게 미리 넘긴다 */
    prev2: Neighbor? = null,
    next2: Neighbor? = null,
    /** 이 질문의 학습 기록. null이면 학습 기록 칸을 감춘다 (로그인하지 않음) */
    study: StudyState? = null,
    /** 본문이 화면 아래 끝(손잡이 뒤)까지 닿을 때, 본문의 끝을 그만큼 더 띄운다 */
    bottomInset: Dp = 0.dp,
    /** key가 바뀌어 다른 질문을 그릴 때 새 문서가 들어오는 쪽 (화면을 처음 열 때와 넘기기에는 쓰지 않는다) */
    entry: DocEntry = DocEntry.Forward,
    controller: ViewerController = remember { ViewerController() },
    /** 이 화면에서 처음 받은 질문을 글꼴까지 다 그려 화면에 보였을 때 한 번 부른다 (그 전에는 덮어 둔다). 본문 화면을 다 읽은 뒤 알림이 오지 않아도 잠시 뒤에는 부른다 */
    onReady: () -> Unit = {},
    onRequest: (name: String, payload: JSONObject, reply: (JSONObject) -> Unit) -> Unit = { _, _, _ -> },
) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val density = LocalDensity.current
    val fontScale = density.fontScale
    // 앱 화면이 둔 본문 화면을 빌린다 (ViewerHost). 없으면(미리보기 등) 이 화면만 쓸 것을 만든다
    val shared = LocalViewerHost.current
    val host = shared ?: remember { ViewerHost(context) }
    if (shared == null) DisposableEffect(host) { onDispose { host.destroy() } }
    val pageReady = host.loaded
    // 본문 스크립트가 이 화면에서 처음 그린 질문을 다 그렸다고 알렸는지 (ready)
    var drawn by remember(host.version) { mutableStateOf(false) }
    val currentOnRequest by rememberUpdatedState(onRequest)
    val currentOnReady by rememberUpdatedState(onReady)

    val webView = remember(host.version) {
        host.prepare(colors.isDark, colors.bgPaper.toArgb()).apply {
            // 휴대폰의 글자 크기 설정을 따른다
            settings.textZoom = (fontScale * 100).toInt()
            setBackgroundColor(colors.bgPaper.toArgb())
        }
    }
    // 빌린 번호. 본문 스크립트에는 이 화면에서 처음 그리는 질문인지 알리는 데 쓴다 (render의 open)
    val ticket = remember(host.version) {
        var mine = 0
        mine = host.acquire { name, id, payload ->
            if (name == "ready") {
                if (payload.optInt("open") == mine) drawn = true
            } else {
                currentOnRequest(name, payload) { result ->
                    // 화면을 닫은 뒤에 끝난 일(메모 저장 등)의 답은 다음 화면의 문서에 보내지 않는다
                    if (id != 0 && host.owns(mine)) webView.evaluateJavascript("__reply($id, $result)", null)
                }
            }
        }
        mine
    }

    LaunchedEffect(drawn) { if (drawn) currentOnReady() }
    // 다 그렸다는 알림이 오지 않아도(스크립트 오류 등) 덮개가 남지 않게, 잠시 뒤에는 다 그린 것으로 친다.
    // 본문 화면이 viewer.html을 다 읽은 뒤부터 센다. 읽는 동안에는 그리라고 넘기지도 못했으니, 그때부터 세면 휴대폰이 느릴 때
    // 다 그리기 전에 덮개가 걷힌다
    LaunchedEffect(drawn, pageReady) {
        if (drawn || !pageReady) return@LaunchedEffect
        delay(READY_TIMEOUT_MS)
        drawn = true
    }

    DisposableEffect(webView, ticket) {
        controller.webView = webView
        onDispose {
            if (controller.webView === webView) controller.webView = null
            host.release(ticket)
        }
    }

    // 차례: render → setStudy → setNeighbors. 좌우로 넘기면 본문 스크립트가 먼저 그 질문을 그리고 navigate로 알리므로,
    // 여기서 넘기는 것은 뒤따라 맞추는 것이다. 빠르게 여러 번 넘기면 지나간 질문의 것이 늦게 가므로 질문 ID를 함께 넘긴다
    LaunchedEffect(pageReady, ticket, key, markdown, title) {
        if (!pageReady) return@LaunchedEffect
        val payload = JSONObject()
            .put("id", key)
            .put("meta", meta)
            .put("title", title)
            .put("markdown", markdown)
            .put("dark", colors.isDark)
            // 메모 창의 아이콘도 앱의 아이콘처럼 휴대폰 글자 크기를 따른다 (scaledIcon과 같은 비율)
            .put("iconScale", fontScale.coerceIn(0.8f, 1.3f).toDouble())
            // 이 화면에서 처음 그리는 것이면 본문 스크립트가 앞 화면의 것을 비우고 그린 뒤, 다 그리면 이 번호로 알린다
            .put("open", ticket)
            // 보던 질문을 다른 질문으로 바꾸면 새 문서가 이쪽에서 들어온다
            .put("enter", entry.js)
        webView.evaluateJavascript("render($payload)", null)
    }

    // 학습 기록은 본문을 다시 그리지 않고 그 칸만 바꾼다 (웹에서 바뀐 기록을 받아 와도 읽던 자리가 그대로다)
    LaunchedEffect(pageReady, key, study) {
        if (!pageReady) return@LaunchedEffect
        webView.evaluateJavascript("setStudy(${study?.toJson() ?: "null"}, ${JSONObject.quote(key)})", null)
    }

    // 옆 질문은 본문과 따로 넘긴다 (옆 질문의 기록이나 본문만 바뀌어도 지금 문서를 다시 그리지 않는다)
    LaunchedEffect(pageReady, key, prev, next, prev2, next2) {
        if (!pageReady) return@LaunchedEffect
        val payload = JSONObject()
            .put("id", key)
            .put("prev2", prev2?.toJson() ?: JSONObject.NULL)
            .put("prev", prev?.toJson() ?: JSONObject.NULL)
            .put("next", next?.toJson() ?: JSONObject.NULL)
            .put("next2", next2?.toJson() ?: JSONObject.NULL)
        webView.evaluateJavascript("setNeighbors($payload)", null)
    }

    // WebView의 CSS 픽셀은 dp와 같다
    LaunchedEffect(pageReady, bottomInset) {
        if (!pageReady) return@LaunchedEffect
        webView.evaluateJavascript("setInsets({ bottom: ${bottomInset.value} })", null)
    }

    // 키보드가 본문 화면을 가리는 높이(CSS 픽셀)를 키보드가 오르내리는 장면마다 알린다. 본문 스크립트가 메모 창과 커밋 창의 아래 끝을
    // 그만큼 올린다. 본문 화면의 크기는 바꾸지 않는다: 크기를 바꿀 때마다 앱의 화면 그리기가 멈춘다 (QuestionScreen, 이슈 #21)
    var belowView by remember { mutableIntStateOf(0) } // 본문 화면 아래 끝부터 화면 아래 끝까지 (px)
    val ime = WindowInsets.ime
    LaunchedEffect(pageReady, webView, ime, density) {
        if (!pageReady) return@LaunchedEffect
        snapshotFlow { (ime.getBottom(density) - belowView).coerceAtLeast(0) }
            .distinctUntilChanged()
            .collect { webView.evaluateJavascript("setKeyboard(${it / density.density})", null) }
    }

    LaunchedEffect(pageReady, colors.isDark) {
        if (!pageReady) return@LaunchedEffect
        webView.setBackgroundColor(colors.bgPaper.toArgb())
        webView.evaluateJavascript("setTheme(${colors.isDark})", null)
    }

    // 자기 자리 밖에는 그리지 못하게 자른다. WebView는 첫 화면이 준비되기 전에 바탕색을 그릴 수 있는 곳 전체에 칠해,
    // 자르지 않으면 질문을 여는 동안 위 막대까지 바탕색으로 덮인다
    // 본문 화면은 앞 질문 화면의 자리에 붙어 있을 수 있다 (닫히며 흐려지는 동안 다시 열었을 때). 거기서 떼어 이 자리에 붙인다.
    // 본문 화면을 새로 만들면(렌더러가 끝나 다시 만듦) 자리도 새로 만든다
    key(webView) {
        AndroidView(
            factory = { webView.also { (it.parent as? ViewGroup)?.removeView(it) } },
            modifier = modifier
                .clipToBounds()
                .onGloballyPositioned { belowView = (it.findRootCoordinates().size.height - it.boundsInRoot().bottom).roundToInt() },
        )
    }
}

/** 본문 화면이 viewer.html을 다 읽은 뒤, 다 그렸다는 알림을 이만큼 기다린다 (그리라고 넘긴 뒤 글꼴까지 0.2초 안팎이면 온다) */
private const val READY_TIMEOUT_MS = 3_000L

