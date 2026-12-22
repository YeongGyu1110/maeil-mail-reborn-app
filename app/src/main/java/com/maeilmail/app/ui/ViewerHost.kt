package com.maeilmail.app.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.maeilmail.app.BuildConfig
import com.maeilmail.app.data.WebLink
import org.json.JSONObject

/**
 * 본문 화면(WebView) 하나를 앱 화면(Activity)이 살아 있는 동안 두고, 질문 화면을 열 때마다 빌려 쓴다.
 * 질문을 열 때마다 WebView를 새로 만들면 viewer.html·스크립트·글꼴을 매번 다시 읽어, 앱을 켜 둔 채 열어도 0.5초,
 * 앱을 켜고 처음 열면 1초가 걸렸다. 이제 앱을 켤 때(시작 화면을 보이는 동안) 미리 만들어 읽어 두고, 질문을 열면 새 질문만 그린다.
 *
 * 질문 화면을 닫으면 본문 스크립트가 앞 질문의 것(본문, 읽던 자리, 메모 창, 옆 질문, 학습 기록)을 모두 비운다 (resetDoc).
 * 앞 화면이 기다리던 답(메모 저장 등)은 새 화면에 넘기지 않는다: 빌린 번호가 바뀌면 버린다.
 * 화면 방향이 바뀌어 앱 화면을 다시 만들면 WebView도 그때의 테마(?theme=)로 새로 만든다.
 * 테마가 바뀔 때는 앱 화면을 다시 만들지 않으므로(AndroidManifest의 configChanges="uiMode") WebView도 그대로 두고,
 * 질문을 열 때 render와 setTheme이 지금 테마를 붙인다 (다 그릴 때까지는 덮개가 가린다).
 */
class ViewerHost(private val context: Context) {
    private var view: WebView? = null

    /** viewer.html을 다 읽었는지. 다 읽었으면 질문을 0.2초 안팎에 그린다 */
    var loaded by mutableStateOf(false)
        private set

    /** 본문 화면을 새로 만들 때마다 바뀐다 (렌더러가 죽어 다시 만들면 빌린 화면도 새로 받는다) */
    var version by mutableIntStateOf(0)
        private set

    /** 지금 빌려 쓰는 질문 화면의 번호 (없으면 0) */
    private var owner = 0
    private var lastTicket = 0

    /** 빌려 쓰는 화면이 받을 본문 스크립트의 부탁 */
    private var onRequest: ((name: String, id: Int, payload: JSONObject) -> Unit)? = null

    /** 아직 없으면 만들고 viewer.html을 읽기 시작한다 */
    fun prepare(dark: Boolean, background: Int): WebView = view ?: create(dark, background).also { view = it }

    /**
     * 질문 화면이 빌린다. 본문 스크립트의 부탁은 이제 request로 간다.
     * 돌려받는 번호는 놓을 때와 답을 보낼 때 쓴다 (그사이 다른 화면이 빌렸으면 아무것도 하지 않는다)
     */
    fun acquire(request: (name: String, id: Int, payload: JSONObject) -> Unit): Int {
        owner = ++lastTicket
        onRequest = request
        return owner
    }

    fun owns(ticket: Int) = ticket == owner

    /** 질문 화면을 닫았다: 앞 질문의 것을 비워 다음에 열 때 남지 않게 한다 */
    fun release(ticket: Int) {
        if (ticket != owner) return
        owner = 0
        onRequest = null
        view?.evaluateJavascript("resetDoc()", null)
    }

    fun destroy() {
        view?.let(::drop)
        view = null
        loaded = false
        owner = 0
        onRequest = null
    }

    private fun drop(webView: WebView) {
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(dark: Boolean, background: Int): WebView {
        val started = SystemClock.uptimeMillis()
        val webView = WebView(context).apply {
            // 자리를 가득 채운다고 미리 정해 둔다. 정하지 않으면 붙이는 자리(Compose AndroidView)가 기본값인 WRAP_CONTENT를 주는데,
            // WebView는 높이가 WRAP_CONTENT이면 화면 높이를 0으로 여겨 CSS의 vh가 모두 0이 된다
            // (커밋 창의 '바뀐 줄 보기' 상자가 max-height: 36vh = 0으로 접혀 보이지 않았다. 이슈 #20)
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            settings.javaScriptEnabled = true
            // 편집기 보기 설정을 이 기기에 둔다 (localStorage). 예전 앱이 여기에 보관하던 쓰던 메모는 처음 열 때 계정의 초안으로 옮긴다
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            isVerticalScrollBarEnabled = false
            setBackgroundColor(background)
            addJavascriptInterface(Bridge(context) { name, id, payload -> this@ViewerHost.onRequest?.invoke(name, id, payload) }, "MaeilApp")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    if (view !== this@ViewerHost.view) return
                    loaded = true
                    // 미리 만들어 둔 것이면 글꼴과 마크다운·코드 색칠을 미리 한 번 돌려 둔다 (질문을 열고 있으면 그 질문을 먼저 그린다)
                    if (owner == 0) view.evaluateJavascript("warmUp()", null)
                    if (BuildConfig.DEBUG) Log.d(TAG, "page loaded ${SystemClock.uptimeMillis() - started}ms after create")
                }

                // 본문 안의 링크: 다른 질문으로 가는 링크(추가 학습 자료의 "?q=fe-5", 웹 질문 주소)는 앱 안에서 그 질문을 열고,
                // 그 밖은 앱 밖(브라우저)에서 연다. 상대 링크는 웹 질문 화면을 기준으로 쓰였으므로 웹 주소로 옮겨 본다. 그 밖의 이동은 막는다
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val uri = WebLink.webUrl(request.url)
                    val linked = WebLink.questionId(uri)
                    if (linked != null) {
                        onRequest?.invoke("openQuestion", 0, JSONObject().put("id", linked))
                    } else if (uri.scheme in setOf("http", "https", "mailto")) {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                        } catch (_: ActivityNotFoundException) {
                            Toast.makeText(context, "링크를 열 앱이 없어요", Toast.LENGTH_SHORT).show()
                        }
                    }
                    return true
                }

                // 앱을 오래 뒤에 둔 사이 휴대폰이 본문 렌더러를 끝내면, 이 WebView는 더 쓰지 못한다.
                // 앱이 함께 꺼지지 않게 받아 내고, 다음에 쓸 때 새로 만든다
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    if (view === this@ViewerHost.view) {
                        this@ViewerHost.view = null
                        loaded = false
                        version++
                    }
                    drop(view)
                    return true
                }
            }
            // 테마는 처음 그리기 전에 붙도록 주소로 넘긴다 (viewer.html 머리의 스크립트가 읽는다).
            // render()만 기다리면 다크에서도 로딩이 끝날 때까지 라이트 색으로 그려져, 질문을 열 때 하얗게 반짝인다
            loadUrl("file:///android_asset/viewer/viewer.html?theme=${if (dark) "dark" else "light"}")
        }
        if (BuildConfig.DEBUG) Log.d(TAG, "WebView created in ${SystemClock.uptimeMillis() - started}ms")
        return webView
    }

    companion object {
        private const val TAG = "ViewerHost"
    }
}

/** 앱 화면이 둔 본문 화면. 없으면(미리보기 등) 질문 화면이 제 것을 만들어 쓴다 */
val LocalViewerHost = staticCompositionLocalOf<ViewerHost?> { null }

/** 본문 스크립트가 부르는 앱 기능. 스크립트는 WebView의 별도 스레드에서 부르므로 화면 스레드로 넘긴다 */
private class Bridge(
    private val context: Context,
    private val onRequest: (name: String, id: Int, payload: JSONObject) -> Unit,
) {
    private val main = Handler(context.mainLooper)

    /** 앱에 부탁한다. id가 0이 아니면 앱이 __reply(id, 결과)로 답한다 */
    @JavascriptInterface
    fun request(name: String, id: Int, payload: String) {
        val json = runCatching { JSONObject(payload) }.getOrDefault(JSONObject())
        main.post { onRequest(name, id, json) }
    }

    @JavascriptInterface
    fun copy(text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("코드", text))
        // Android 13부터는 시스템이 복사했다고 알려 준다
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            main.post { Toast.makeText(context, "코드를 복사했어요", Toast.LENGTH_SHORT).show() }
        }
    }
}
