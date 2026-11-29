package com.maeilmail.app.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maeilmail.app.ui.theme.AppTheme
import com.maeilmail.app.ui.theme.TextStyles

/**
 * 답변을 그리는 동안 본문 자리에 덮는 스켈레톤. 웹 질문 화면(questions/index.html)이 답변을 불러오는 동안 보이는 것과 같다:
 * 분류는 글자로, 제목은 막대 하나로, 본문은 막대 줄로 보이고, 막대 위로 빛이 지나간다 (base.css .skeleton).
 * 웹은 본문을 여섯 줄만 보이지만, 앱은 첫 화면이 다 차도록 이어 그린다. 답변이 보이면 늘 화면이 글로 가득하므로, 반쯤 빈 화면에서 바뀌지 않게 한다.
 * 자리는 본문 페이지(viewer.css)에 맞췄다. 여백은 그대로(dp), 글자에서 나온 높이는 휴대폰 글자 크기를 따른다(sp, 본문의 textZoom과 같다).
 */
@Composable
fun DocSkeleton(meta: String, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    val density = LocalDensity.current
    fun text(px: Float): Dp = with(density) { px.sp.toDp() }
    val shine = rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        // CSS ease-in-out
        animationSpec = infiniteRepeatable(tween(1400, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f))),
        label = "shine",
    )

    // .page 여백 28px 20px → .doc-header (분류, 제목, 아래 26px 띄우고 선, 그 아래 36px) → 본문
    Column(modifier.background(colors.bgPaper).padding(start = 20.dp, end = 20.dp, top = 28.dp)) {
        Text(
            meta,
            style = TextStyles.meta.copy(lineHeight = 20.sp), // 본문 페이지는 줄 높이 1.6
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(12.dp))
        Bar(width = 0.7f, height = text(30f), shine)
        Spacer(Modifier.height(26.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.ruleStrong))
        Spacer(Modifier.height(36.dp))
        // 본문 줄은 화면 아래 끝까지 채운다 (답변은 가장 짧은 것도 한 화면보다 길다). 그 아래는 볼 수 없으니 그리지 않는다
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val height = if (constraints.hasBoundedHeight) maxHeight else 600.dp
            Column {
                for ((width, after) in linesThatFit(height, line = text(15f), gap = text(14f), paragraphGap = text(28f))) {
                    Bar(width = width, height = text(15f), shine)
                    Spacer(Modifier.height(after))
                }
            }
        }
    }
}

/**
 * 본문 줄의 폭을 문단마다 묶었다. 웹 .skeleton-line의 여섯 줄(높이 15px, 아래 14px, 넷째 줄 위 28px = 세 줄씩 두 문단)로 시작하고,
 * 그 뒤로는 아래 문단들을 되풀이한다. 실제 글처럼 문단의 끝 줄만 짧다.
 */
private val WEB_PARAGRAPHS = listOf(listOf(0.85f, 1f, 0.72f), listOf(0.4f, 0.9f, 0.8f))
private val MORE_PARAGRAPHS = listOf(
    listOf(1f, 0.97f, 1f, 0.64f),
    listOf(0.98f, 1f, 0.41f),
    listOf(1f, 0.95f, 1f, 0.98f, 0.72f),
    listOf(0.96f, 1f, 0.55f),
)

/** 높이 안에 다 들어가는 줄들: (폭, 그 아래 간격). 줄 사이는 gap, 문단 사이는 paragraphGap */
private fun linesThatFit(height: Dp, line: Dp, gap: Dp, paragraphGap: Dp): List<Pair<Float, Dp>> {
    val lines = ArrayList<Pair<Float, Dp>>()
    var used = 0.dp
    val paragraphs = sequence {
        yieldAll(WEB_PARAGRAPHS)
        while (true) yieldAll(MORE_PARAGRAPHS)
    }
    for (paragraph in paragraphs) {
        for ((i, width) in paragraph.withIndex()) {
            if (used + line > height) return lines
            val after = if (i == paragraph.lastIndex) paragraphGap else gap
            lines += width to after
            used += line + after
        }
    }
    return lines
}

@Composable
private fun Bar(width: Float, height: Dp, shine: State<Float>) {
    val colors = AppTheme.colors
    Box(
        Modifier
            .fillMaxWidth(width)
            .height(height)
            .shimmer(shine, colors.skeletonBase, colors.skeletonHighlight),
    )
}

/**
 * 웹 .skeleton의 빛: 막대 폭의 두 배인 무늬(바탕 → 밝은 색 → 바탕)를 이어 깔고, 1.4초마다 왼쪽에서 오른쪽으로 막대 폭의 네 배만큼 옮긴다
 * (background-size 200%, background-position 200% → -200%). 빛의 위치는 그릴 때만 읽어, 움직이는 동안 화면을 다시 짜지 않는다.
 */
private fun Modifier.shimmer(shine: State<Float>, base: Color, highlight: Color) = drawBehind {
    val w = size.width
    val x = -2 * w + 4 * w * shine.value
    drawRoundRect(
        brush = Brush.horizontalGradient(
            0.25f to base, 0.5f to highlight, 0.75f to base,
            startX = x, endX = x + 2 * w, tileMode = TileMode.Repeated,
        ),
        cornerRadius = CornerRadius(2.dp.toPx()),
    )
}
