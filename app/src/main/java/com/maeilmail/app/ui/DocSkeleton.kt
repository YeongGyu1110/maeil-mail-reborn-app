package com.maeilmail.app.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.maeilmail.app.R
import com.maeilmail.app.ui.MarkdownOutline.Block
import com.maeilmail.app.ui.MarkdownOutline.HtmlKind
import com.maeilmail.app.ui.MarkdownOutline.Run
import com.maeilmail.app.ui.MarkdownOutline.Style
import com.maeilmail.app.ui.theme.AppTheme

/** 제목 아래에 보일 학습 상태 (본문 문서 머리의 .doc-status): 이해도 이름(미학습이면 null)과 메모(초안)가 있는지 */
data class SkeletonStatus(val level: String?, val memo: Boolean)

/**
 * 답변을 그리는 동안 본문 자리에 덮는 스켈레톤. 웹 질문 화면(questions/index.html)의 스켈레톤처럼 분류는 글자로, 제목과 본문은 막대로 보이고,
 * 막대 위로 빛이 지나간다 (base.css .skeleton).
 * 웹은 본문을 불러오기 전이라 막대 여섯 줄을 늘어놓지만, 앱은 본문을 이미 읽어 두었으므로 그 답변의 모양대로 그린다:
 * 제목과 문단은 실제로 줄이 바뀌는 자리에서 막대를 끊고, 소제목은 굵은 막대와 그 위아래 여백으로, 목록은 글머리표와 들여쓰기로,
 * 코드는 옅은 면 안의 짧은 줄들로, 인용은 왼쪽 세로줄로, 표는 위아래 선과 칸으로 보인다. 그래서 다 그린 본문으로 바뀔 때 글이 제자리에 들어선다.
 * 자리는 본문 페이지(viewer.css)의 값을 그대로 썼다. 여백은 그대로(dp), 글자에서 나온 크기는 휴대폰 글자 크기를 따른다(sp, 본문의 textZoom과 같다).
 * 첫 화면 아래 끝까지만 그린다. 스켈레톤은 스크롤하기 전에 사라진다.
 *
 * @param markdown 답변 본문. 읽는 동안(null)은 머리만 그린다
 */
@Composable
fun DocSkeleton(meta: String, title: String, markdown: String?, status: SkeletonStatus?, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val shine = rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        // CSS ease-in-out
        animationSpec = infiniteRepeatable(tween(1400, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f))),
        label = "shine",
    )
    val outline = remember(markdown) { markdown?.let(MarkdownOutline::parse) }
    val measure = remember(context) { PaintWidth(context) }

    // .page 여백 28px 20px 안에 머리(분류 → 제목 → 구분선)와 본문
    BoxWithConstraints(modifier.background(colors.bgPaper).padding(start = 20.dp, end = 20.dp, top = 28.dp).clipToBounds()) {
        val width = constraints.maxWidth.toFloat()
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() else with(density) { 600.dp.toPx() }
        val shapes = remember(outline, meta, title, status, width, height, density) {
            SkeletonLayout(measure, dp = density.density, sp = density.density * density.fontScale, width = width, bottom = height)
                .apply {
                    header(meta, title, status)
                    outline?.let(::body)
                }
                .shapes
        }
        Canvas(Modifier.fillMaxSize()) {
            val t = shine.value // 빛의 위치는 그릴 때만 읽어, 움직이는 동안 화면을 다시 짜지 않는다
            val bar = CornerRadius(2.dp.toPx())
            for (s in shapes) {
                val at = Offset(s.x, s.y)
                val size = Size(s.w, s.h)
                when (s.kind) {
                    Kind.Bar -> {
                        // 웹 .skeleton의 빛: 막대 폭의 두 배인 무늬(바탕 → 밝은 색 → 바탕)를 이어 깔고, 1.4초마다 왼쪽에서 오른쪽으로
                        // 막대 폭의 네 배만큼 옮긴다 (background-size 200%, background-position 200% → -200%)
                        val x = s.x - 2 * s.w + 4 * s.w * t
                        val brush = Brush.horizontalGradient(
                            0.25f to colors.skeletonBase, 0.5f to colors.skeletonHighlight, 0.75f to colors.skeletonBase,
                            startX = x, endX = x + 2 * s.w, tileMode = TileMode.Repeated,
                        )
                        drawRoundRect(brush, at, size, bar)
                    }
                    Kind.CodeBlock -> drawRoundRect(colors.codeBlockBg, at, size, CornerRadius(3.dp.toPx()))
                    Kind.RuleStrong -> drawRect(colors.ruleStrong, at, size)
                    Kind.Rule -> drawRect(colors.rule, at, size)
                    Kind.Ink -> drawRect(colors.textMain, at, size)
                    // 분류는 글자로 (y는 글자의 기준선)
                    Kind.Meta -> drawIntoCanvas { canvas ->
                        val paint = measure.paint(s.font!!).apply { color = colors.textMuted.toArgb() }
                        canvas.nativeCanvas.drawText(s.text!!, s.x, s.y, paint)
                    }
                }
            }
        }
    }
}

internal enum class Kind {
    /** 글자 자리의 막대 (빛이 지나간다) */
    Bar,
    /** 코드 블록의 옅은 면 */
    CodeBlock,
    /** 진한 구분선 (머리 아래, 인용 세로줄, 표 머리 아래) */
    RuleStrong,
    /** 옅은 구분선 (hr, 표의 줄 사이) */
    Rule,
    /** 표 위아래의 굵은 선 (글자 색) */
    Ink,
    /** 분류 글자 (text, font. y는 기준선) */
    Meta,
}

internal class Shape(
    val kind: Kind, val x: Float, val y: Float, val w: Float, val h: Float,
    val text: String? = null, val font: Font? = null,
)

/** 글자를 그릴 글꼴. size·tracking은 화면 픽셀 */
internal data class Font(val size: Float, val weight: Int = 400, val mono: Boolean = false, val tracking: Float = 0f)

/** 글자의 폭 (화면 픽셀) */
internal fun interface TextWidth {
    fun of(text: String, font: Font): Float

    /** 높이 line인 줄에서 글자의 기준선 자리 (CSS처럼 글꼴의 위아래 높이를 줄 가운데에 둔다) */
    fun baseline(font: Font, line: Float): Float = line * 0.75f
}

/**
 * 본문 페이지와 같은 글꼴로 잰다: Pretendard(앱의 res/font), 코드는 시스템 고정폭 글꼴 (본문의 monospace와 같다).
 * 분류 글자도 이것으로 그린다. Compose Text는 같은 글자를 본문 페이지보다 몇 px 좁게 그려, 바뀔 때 글자가 움찔한다
 */
private class PaintWidth(context: Context) : TextWidth {
    private val resources = context.resources
    private val faces = HashMap<Int, Typeface>()
    private val paints = HashMap<Font, Paint>()

    private fun face(weight: Int) = faces.getOrPut(weight) {
        resources.getFont(
            when {
                weight >= 700 -> R.font.pretendard_bold
                weight >= 600 -> R.font.pretendard_semibold
                weight >= 500 -> R.font.pretendard_medium
                else -> R.font.pretendard_regular
            },
        )
    }

    private var advances = FloatArray(64)

    fun paint(font: Font): Paint = paints.getOrPut(font) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = if (font.mono) Typeface.MONOSPACE else face(font.weight)
            textSize = font.size
            letterSpacing = font.tracking / font.size
        }
    }

    /**
     * 글자마다의 폭을 더한다. measureText는 이 휴대폰(갤럭시 A25)에서 폭을 픽셀 단위로 반올림해, 낱말마다 따로 재면
     * 한 줄에서 몇 px씩 길어지고 웹과 다른 자리에서 줄이 바뀌었다. 안드로이드는 글자 '사이'에만 letter-spacing을 넣고
     * 본문 페이지(Chrome)는 끝 글자 뒤에도 넣으므로 하나를 더한다. 이렇게 잰 폭은 본문 페이지와 0.1px 안팎으로 같았다.
     */
    override fun of(text: String, font: Font): Float {
        if (text.isEmpty()) return 0f
        if (advances.size < text.length) advances = FloatArray(text.length * 2)
        val count = paint(font).getTextWidths(text, 0, text.length, advances)
        var sum = 0f
        for (i in 0 until count) sum += advances[i]
        return sum + font.tracking
    }

    override fun baseline(font: Font, line: Float): Float {
        val metrics = paint(font).fontMetrics
        return (line - (metrics.descent - metrics.ascent)) / 2 - metrics.ascent
    }
}

/**
 * 스켈레톤 조각들의 자리. 본문 페이지(viewer.css)를 그대로 따른다:
 * 블록의 위아래 여백은 이웃한 것끼리 겹치고(CSS 여백 겹침, 큰 쪽만 남는다), 줄은 word-break: keep-all처럼 빈칸에서만 바뀐다.
 * 값은 CSS 픽셀로 적고, 여백은 dp로, 글자 크기·줄 높이는 sp로 바꾼다.
 */
internal class SkeletonLayout(
    private val measure: TextWidth,
    private val dp: Float,
    private val sp: Float,
    private val width: Float,
    private val bottom: Float,
) {
    val shapes = ArrayList<Shape>()
    private var y = 0f
    /** 아직 쌓지 않은 여백. 다음 블록의 위 여백과 겹쳐 큰 쪽만 남는다 */
    private var pending = 0f
    /** 다음 블록의 위 여백을 버린다 (.doc-content > *:first-child, blockquote > :first-child) */
    private var dropTop = false
    /** 목록 항목의 첫 줄에 그릴 글머리표 (줄 위, 줄 높이) */
    private var marker: ((Float, Float) -> Unit)? = null

    // body는 font-size를 적지 않아 16px, 그 자리에서 정한 letter-spacing -0.015em(-0.24px)을 모든 글자가 물려받는다.
    // 글자 사이는 휴대폰 글자 크기를 따르지 않는다 (textZoom은 글자 크기만 키우고, em은 그 전에 px로 정해진다)
    private val tracking = -0.24f * dp
    private val bodyFont = Font(15.5f * sp, tracking = tracking)
    private val bodyLine = 15.5f * 1.85f * sp

    private val full get() = y > bottom

    private fun add(kind: Kind, x: Float, top: Float, w: Float, h: Float) {
        if (w > 0f && h > 0f) shapes += Shape(kind, x, top, w, h)
    }

    /** 막대의 높이: 글자 크기쯤 (본문 15.5px → 15px, 웹 .skeleton-line과 같다) */
    private fun barHeight(font: Font) = font.size * 0.95f

    private fun margin(css: Float) {
        if (dropTop) dropTop = false else pending = maxOf(pending, css * dp)
    }

    private fun place() {
        y += pending
        pending = 0f
        dropTop = false
    }

    // ---------- 머리: 분류 → 12px 아래 제목 → (학습 상태) → 아래 26px 띄우고 진한 선 → 36px 아래 본문 ----------

    fun header(meta: String, title: String, status: SkeletonStatus?) {
        // .doc-meta: 12.5px(600), 글자 사이 0.01em(0.125px), 줄 높이 1.6 (본문 페이지의 body). 웹 스켈레톤처럼 글자로 보인다
        val metaFont = Font(12.5f * sp, weight = 600, tracking = 0.125f * dp)
        val metaLine = 12.5f * 1.6f * sp
        shapes += Shape(Kind.Meta, 0f, measure.baseline(metaFont, metaLine), measure.of(meta, metaFont), metaLine, meta, metaFont)
        y = metaLine + 12f * dp
        val font = Font(23f * sp, weight = 700, tracking = -0.025f * 23f * dp)
        // 제목은 마크다운이 아닌 글자 그대로다 (본문 스크립트가 textContent로 넣는다)
        text(listOf(Run(title.trim().replace(Regex("\\s+"), " "), Style.Plain)), 0f, width, font, 23f * 1.45f * sp)
        if (status != null && (status.level != null || status.memo)) {
            // .doc-status: 위 16px, 높이 24px. 이해도는 칠한 표시(.level-badge: 8px + 점 6px + 6px + 이름 + 8px), 메모는 글자 링크(아이콘 12px + 5px + 글자)
            y += 16f * dp
            val small = Font(12.5f * sp, weight = 600, tracking = tracking)
            var x = 0f
            status.level?.let {
                val w = 28f * dp + measure.of(it, small)
                add(Kind.Bar, x, y, w, 24f * dp)
                x += w + 12f * dp
            }
            if (status.memo) {
                val h = barHeight(small)
                add(Kind.Bar, x, y + (24f * dp - h) / 2, 17f * dp + measure.of("내 메모", small), h)
            }
            y += 24f * dp
        }
        y += 26f * dp
        add(Kind.RuleStrong, 0f, y, width, 1f * dp)
        y += 1f * dp
        pending = 36f * dp
        dropTop = false
    }

    // ---------- 본문 (.doc-content) ----------

    fun body(blocks: List<Block>) {
        dropTop = true
        blocks(blocks, 0f, width, tight = false)
    }

    /** 블록들을 x에서 시작하는 폭 w 안에 쌓는다. tight는 빈 줄 없이 쓴 목록의 항목 안 (글을 문단으로 감싸지 않아 문단 여백이 없다) */
    private fun blocks(list: List<Block>, x: Float, w: Float, tight: Boolean) {
        var folded = false
        for (block in list) {
            if (full) return
            // 접힌 <details>의 내용은 보이지 않는다
            if (folded) {
                if (block is MarkdownOutline.Html && block.kind == HtmlKind.DetailsClose) folded = false
                continue
            }
            when (block) {
                is MarkdownOutline.Paragraph -> {
                    if (!tight) margin(18f)
                    place()
                    // 끝의 <br>은 빈 줄을 만들지 않는다
                    val pieces = if (block.pieces.size > 1 && block.pieces.last().isEmpty()) block.pieces.dropLast(1) else block.pieces
                    for (piece in pieces) text(piece, x, w, bodyFont, bodyLine)
                    if (!tight) pending = 18f * dp
                }
                is MarkdownOutline.Heading -> heading(block, x, w)
                is MarkdownOutline.Bullets -> bullets(block, x, w)
                is MarkdownOutline.Code -> code(block, x, w)
                is MarkdownOutline.Quote -> {
                    // blockquote: 여백 22px, 왼쪽 2px 선 + 18px, 위아래 2px. 안의 처음·끝 블록은 여백을 버린다
                    margin(22f)
                    place()
                    val top = y
                    y += 2f * dp
                    dropTop = true
                    blocks(block.blocks, x + 20f * dp, w - 20f * dp, tight = false)
                    pending = 0f
                    y += 2f * dp
                    add(Kind.RuleStrong, x, top, 2f * dp, y - top)
                    pending = 22f * dp
                }
                is MarkdownOutline.Table -> table(block, x, w)
                MarkdownOutline.Rule -> {
                    margin(36f)
                    place()
                    add(Kind.Rule, x, y, w, 1f * dp)
                    y += 1f * dp
                    pending = 36f * dp
                }
                is MarkdownOutline.Html -> when (block.kind) {
                    // 가운데 둔 그림 (<p align="center"><img>): 크기는 받아 봐야 알므로 지면 폭의 절반 높이로 둔다
                    HtmlKind.Image -> {
                        margin(18f)
                        place()
                        add(Kind.Bar, x, y, w, w / 2)
                        y += w / 2
                        pending = 18f * dp
                    }
                    HtmlKind.Break -> {
                        place()
                        y += bodyLine
                    }
                    // 접힌 <details>: 펼침 표시(▶)와 요약 한 줄
                    HtmlKind.DetailsOpen -> {
                        place()
                        val runs = listOf(Run(block.text.ifEmpty { "Details" }, Style.Plain))
                        val h = barHeight(bodyFont)
                        add(Kind.Bar, x, y + (bodyLine - h) / 2, 16f * sp + width(runs, bodyFont), h)
                        y += bodyLine
                        folded = true
                    }
                    HtmlKind.DetailsClose, HtmlKind.Other -> Unit
                }
            }
        }
    }

    private fun heading(block: MarkdownOutline.Heading, x: Float, w: Float) {
        // h2 20px/1.5 위 48 아래 14, h3 17px 위 32 아래 10, h4 15.5px(600) 위 24 아래 8. 줄 높이를 적지 않은 것은 본문의 1.85를 따른다
        val (size, line, gaps) = when (block.level) {
            1, 2 -> Triple(20f, 1.5f, 48f to 14f)
            3 -> Triple(17f, 1.85f, 32f to 10f)
            else -> Triple(15.5f, 1.85f, 24f to 8f)
        }
        margin(gaps.first)
        place()
        text(block.runs, x, w, Font(size * sp, weight = if (block.level <= 3) 700 else 600, tracking = tracking), size * line * sp)
        pending = gaps.second * dp
    }

    private fun bullets(block: MarkdownOutline.Bullets, x: Float, w: Float) {
        // ul, ol: 여백 18px, 왼쪽 22px. 항목(li) 아래 6px. 글머리표는 항목 첫 줄의 왼쪽, 글이 시작하는 자리 바로 앞에 둔다
        margin(18f)
        val indent = 22f * dp
        for ((i, item) in block.items.withIndex()) {
            if (full) return
            marker = { top, line ->
                val h = barHeight(bodyFont)
                if (block.ordered) {
                    // 번호와 점(1.) 뒤에 빈칸 하나
                    val number = "${block.start + i}."
                    val numberWidth = measure.of(number, bodyFont)
                    add(Kind.Bar, x + indent - measure.of("$number ", bodyFont), top + (line - h) / 2, numberWidth, h)
                } else {
                    val dot = 5f * sp
                    add(Kind.Bar, x + indent - 0.6f * bodyFont.size - dot / 2, top + (line - dot) / 2, dot, dot)
                }
            }
            val top = y + pending
            blocks(item, x + indent, w - indent, tight = !block.loose)
            // 글로 시작하지 않는 항목(코드 등): 항목 맨 위에 둔다
            marker?.invoke(top, bodyLine)
            marker = null
            pending = maxOf(pending, 6f * dp)
        }
        pending = maxOf(pending, 18f * dp)
    }

    private fun code(block: MarkdownOutline.Code, x: Float, w: Float) {
        // .code-wrapper 여백 24px, pre: 안쪽 위 38px(복사 버튼 자리) 옆 20px 아래 18px, 13.5px/1.65 고정폭. 긴 줄은 넘기지 않고 옆으로 넘어간다
        margin(24f)
        place()
        val font = Font(13.5f * sp, mono = true, tracking = tracking)
        val line = 13.5f * 1.65f * sp
        val height = 56f * dp + block.lines.size * line
        add(Kind.CodeBlock, x, y, w, height)
        // 오른쪽 위의 '복사' 버튼 (위·오른쪽 6px, 안쪽 4px 10px, 12px)
        val copy = Font(12f * sp, weight = 600, tracking = tracking)
        val copyWidth = measure.of("복사", copy)
        add(Kind.Bar, x + w - 16f * dp - copyWidth, y + 10f * dp + 1.5f * sp, copyWidth, barHeight(copy))
        val h = barHeight(font)
        val space = measure.of(" ", font)
        val right = x + w - 20f * dp
        var top = y + 38f * dp
        for (raw in block.lines) {
            if (top > bottom) break
            val text = raw.replace("\t", "  ") // pre의 tab-size 2
            val lead = text.length - text.trimStart().length
            val start = x + 20f * dp + lead * space
            if (text.isNotBlank() && start < right) add(Kind.Bar, start, top + (line - h) / 2, minOf(measure.of(text.trim(), font), right - start), h)
            top += line
        }
        y += height
        pending = 24f * dp
    }

    private fun table(block: MarkdownOutline.Table, x: Float, w: Float) {
        // 표: 여백 28px, 위아래 1.5px 글자색 선, 머리 아래 진한 선, 줄 사이 옅은 선. 칸은 안쪽 10px 14px, 14.5px/1.65로 한 줄. 넓으면 옆으로 넘어간다
        margin(28f)
        place()
        val font = Font(14.5f * sp, tracking = tracking)
        val head = font.copy(weight = 600)
        val line = 14.5f * 1.65f * sp
        val pad = 14f * dp
        // 칸 수는 머리를 따른다 (GFM: 더 많은 칸은 버리고, 모자란 칸은 비운다)
        val columns = block.rows[0].size
        val widths = (0 until columns).map { c ->
            block.rows.withIndex().maxOf { (r, row) -> row.getOrNull(c)?.let { width(it, if (r == 0) head else font) } ?: 0f } + 2 * pad
        }
        val rowsWidth = minOf(widths.sum(), w)
        val h = barHeight(font)
        add(Kind.Ink, x, y, w, 1.5f * dp)
        y += 1.5f * dp
        for ((r, row) in block.rows.withIndex()) {
            if (full) break
            if (r >= 2) {
                add(Kind.Rule, x, y, rowsWidth, 1f * dp)
                y += 1f * dp
            }
            var left = x
            for ((c, cell) in row.take(columns).withIndex()) {
                val start = left + pad
                if (start >= x + w) break
                add(Kind.Bar, start, y + 10f * dp + (line - h) / 2, minOf(width(cell, if (r == 0) head else font), x + w - start), h)
                left += widths[c]
            }
            y += 20f * dp + line
            if (r == 0) {
                add(Kind.RuleStrong, x, y, rowsWidth, 1f * dp)
                y += 1f * dp
            }
        }
        add(Kind.Ink, x, y, w, 1.5f * dp)
        y += 1.5f * dp
        pending = 28f * dp
    }

    // ---------- 줄 ----------

    /** 글을 폭 w에 맞춰 줄로 나누고 줄마다 막대를 놓는다. 목록 항목의 첫 줄이면 글머리표도 놓는다 */
    private fun text(runs: List<Run>, x: Float, w: Float, font: Font, line: Float) {
        val h = barHeight(font)
        for (lineWidth in wrap(runs, w, font)) {
            marker?.invoke(y, line)
            marker = null
            add(Kind.Bar, x, y + (line - h) / 2, lineWidth, h)
            y += line
            if (full) return
        }
    }

    private fun fontOf(style: Style, base: Font) = when (style) {
        Style.Plain -> base
        Style.Bold -> base.copy(weight = 700)
        // 글 속 코드: 0.86em 고정폭, 좌우 안쪽 5px
        Style.Code -> base.copy(size = base.size * 0.86f, weight = 400, mono = true)
    }

    /** 낱말 하나: 앞 빈칸의 폭과 낱말의 폭 */
    private class Word(val space: Float, var width: Float)

    /** 빈칸으로 나눈 낱말들. 낱말 안에서 글자 모양이 바뀌면(굵게·코드) 모양마다 따로 재어 더한다 */
    private fun words(runs: List<Run>, base: Font): List<Word> {
        val words = ArrayList<Word>()
        var current: Word? = null
        var space = 0f
        val pad = 5f * dp
        for (run in runs) {
            val font = fontOf(run.style, base)
            val parts = run.text.split(' ')
            for ((k, part) in parts.withIndex()) {
                if (k > 0) {
                    current = null
                    space = measure.of(" ", font)
                }
                val pieces = hyphenated(part)
                for ((j, piece) in pieces.withIndex()) {
                    // 붙임표 뒤에서 나뉜 조각은 빈칸 없이 이어지는 새 낱말이다
                    if (j > 0) {
                        current = null
                        space = 0f
                    }
                    var w = if (piece.isEmpty()) 0f else measure.of(piece, font)
                    if (run.style == Style.Code && k == 0 && j == 0) w += pad
                    if (run.style == Style.Code && k == parts.lastIndex && j == pieces.lastIndex) w += pad
                    if (w == 0f) continue
                    val word = current
                    if (word == null) {
                        current = Word(if (words.isEmpty()) 0f else space, w).also { words += it }
                    } else {
                        word.width += w
                    }
                }
            }
        }
        return words
    }

    /**
     * 빈칸 말고도 줄을 바꿀 수 있는 자리: 낱말 안의 붙임표 뒤 (Scale-|Up, maeil-|mail.kr). 본문 페이지(Chrome)가 그렇게 바꾼다.
     * 숫자 앞(20-25%)과 '--'에서는 바꾸지 않는다 (유니코드 줄바꿈 규칙 UAX #14)
     */
    private fun hyphenated(part: String): List<String> {
        if ('-' !in part && '–' !in part) return listOf(part)
        val out = ArrayList<String>()
        var start = 0
        for (i in 1 until part.length - 1) {
            val c = part[i]
            if ((c == '-' || c == '–') && part[i - 1] != c && part[i + 1] != c && !part[i + 1].isDigit()) {
                out += part.substring(start, i + 1)
                start = i + 1
            }
        }
        out += part.substring(start)
        return out
    }

    /** 한 줄로 늘어놓은 폭 (표의 칸, 요약) */
    private fun width(runs: List<Run>, base: Font): Float = words(runs, base).sumOf { (it.space + it.width).toDouble() }.toFloat()

    /** 줄마다의 폭. 빈칸과 붙임표 뒤에서만 줄을 바꾸고(keep-all), 한 줄보다 긴 낱말은 줄 끝에서 자른다(overflow-wrap: break-word) */
    internal fun wrap(runs: List<Run>, w: Float, font: Font): List<Float> {
        val lines = ArrayList<Float>()
        var current = -1f // 지금 줄의 폭 (-1이면 아직 낱말이 없다)
        for (word in words(runs, font)) {
            var rest = word.width
            if (current >= 0f && current + word.space + rest <= w + 0.5f) {
                current += word.space + rest
                continue
            }
            if (current >= 0f) lines += current
            while (rest > w) {
                lines += w
                rest -= w
            }
            current = rest
        }
        // 빈 조각(<br><br>)도 한 줄을 차지한다
        lines += maxOf(current, 0f)
        return lines
    }
}
