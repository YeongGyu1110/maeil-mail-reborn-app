package com.maeilmail.app.ui

import com.maeilmail.app.ui.MarkdownOutline.Bullets
import com.maeilmail.app.ui.MarkdownOutline.Code
import com.maeilmail.app.ui.MarkdownOutline.Heading
import com.maeilmail.app.ui.MarkdownOutline.Html
import com.maeilmail.app.ui.MarkdownOutline.HtmlKind
import com.maeilmail.app.ui.MarkdownOutline.Paragraph
import com.maeilmail.app.ui.MarkdownOutline.Run
import com.maeilmail.app.ui.MarkdownOutline.Style
import com.maeilmail.app.ui.MarkdownOutline.Table
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 스켈레톤이 쓰는 답변의 뼈대. marked가 나누는 것과 같아야 한다
 * (2026-11-29에 답변 220개 전부를 marked와 견주어 블록·문단 글·목록 항목 글이 모두 같았다).
 */
class MarkdownOutlineTest {
    private fun kinds(md: String) = MarkdownOutline.parse(md).map { it::class.simpleName }

    @Test
    fun `문단 제목 목록 코드를 나눈다`() {
        val md = """
            첫 문단입니다.
            이어 쓴 줄도 같은 문단입니다.

            ## 소제목 🤓

            목록 앞 문단
             - **첫째** 항목
             - 둘째 항목

            ```js
            const a = 1;

            console.log(a);
            ```
        """.trimIndent()
        val blocks = MarkdownOutline.parse(md)
        assertEquals(listOf("Paragraph", "Heading", "Paragraph", "Bullets", "Code"), blocks.map { it::class.simpleName })
        assertEquals(listOf(listOf(Run("첫 문단입니다. 이어 쓴 줄도 같은 문단입니다.", Style.Plain))), (blocks[0] as Paragraph).pieces)
        assertEquals(2, (blocks[1] as Heading).level)
        val list = blocks[3] as Bullets
        assertFalse(list.ordered)
        assertFalse(list.loose)
        assertEquals(2, list.items.size)
        assertEquals(listOf(Run("첫째", Style.Bold), Run(" 항목", Style.Plain)), (list.items[0][0] as Paragraph).pieces[0])
        assertEquals(listOf("const a = 1;", "", "console.log(a);"), (blocks[4] as Code).lines)
    }

    @Test
    fun `번호 뒤가 탭이면 문단을 끊지 못한다`() {
        // marked는 문단 안에서 "1." 뒤에 빈칸이 올 때만 목록을 시작한다 (fe-52)
        assertEquals(listOf("Paragraph"), kinds("규칙들입니다.\n1.\t**첫째**: 설명\n2.\t둘째"))
        assertEquals(listOf("Paragraph", "Bullets"), kinds("규칙들입니다.\n1. 첫째\n2. 둘째"))
        // 빈 줄 뒤에서는 탭도 목록이다
        assertEquals(listOf("Paragraph", "Bullets"), kinds("규칙들입니다.\n\n1.\t첫째\n2.\t둘째"))
    }

    @Test
    fun `빈 줄로 띄운 목록과 항목 안의 코드`() {
        val list = MarkdownOutline.parse("1. 첫째\n\n2. 둘째\n   ```\n   code\n   ```").single() as Bullets
        assertTrue(list.ordered)
        assertTrue(list.loose)
        assertEquals(listOf("Paragraph", "Code"), list.items[1].map { it::class.simpleName })
    }

    @Test
    fun `강제 줄바꿈은 새 줄에서 시작한다`() {
        val pieces = (MarkdownOutline.parse("첫 줄  \n둘째 줄<br />셋째 줄\n넷째").single() as Paragraph).pieces
        assertEquals(listOf("첫 줄", "둘째 줄", "셋째 줄 넷째"), pieces.map { p -> p.joinToString("") { it.text } })
    }

    @Test
    fun `글자는 굵게와 코드만 가리고 링크는 글자만 남긴다`() {
        val runs = MarkdownOutline.inline("`innerFunction`은 [[10분 테코톡] DNS](https://x.y/(a)) 와 **굵게 `a**b`** \\*별\\* &lt;T&gt;").single()
        assertEquals(
            listOf(
                Run("innerFunction", Style.Code), Run("은 [10분 테코톡] DNS 와 ", Style.Plain), Run("굵게 ", Style.Bold),
                Run("a**b", Style.Code), Run(" *별* <T>", Style.Plain),
            ),
            runs,
        )
    }

    @Test
    fun `접는 details와 그림, 표`() {
        val blocks = MarkdownOutline.parse(
            "<details>\n  <summary>답변 보기</summary>\n<br />\n\n**답:** 9\n</details>\n\n" +
                "<p align = \"center\">\n  <img src = \"https://x.y/a.png\" />\n</p>\n\n| | 방향 |\n|---|---|\n| 폴링 | 클라이언트 → 서버 |",
        )
        assertEquals(Html(HtmlKind.DetailsOpen, "답변 보기"), blocks[0])
        assertEquals(Html(HtmlKind.Image), blocks[3])
        val table = blocks[4] as Table
        assertEquals(2, table.rows.size)
        assertEquals("클라이언트 → 서버", table.rows[1][1].single().text)
    }

    // ---------- 자리 ----------

    /** 글자마다 10px로 재는 자리 (dp = sp = 1) */
    private fun layout(width: Float = 200f) = SkeletonLayout({ text, _ -> text.length * 10f }, dp = 1f, sp = 1f, width = width, bottom = 10_000f)

    @Test
    fun `빈칸과 붙임표 뒤에서만 줄을 바꾸고 너무 긴 낱말은 자른다`() {
        val l = layout()
        val font = Font(15.5f)
        assertEquals(listOf(70f, 30f), l.wrap(listOf(Run("aaa bbb ccc", Style.Plain)), 75f, font))
        assertEquals(listOf(75f, 75f, 50f), l.wrap(listOf(Run("a".repeat(20), Style.Plain)), 75f, font))
        // 붙임표 뒤에서는 바꾸지만 숫자 앞에서는 바꾸지 않는다
        assertEquals(listOf(60f, 20f), l.wrap(listOf(Run("Scale-Up", Style.Plain)), 75f, font))
        assertEquals(listOf(20f, 50f), l.wrap(listOf(Run("ab 20-25", Style.Plain)), 75f, font))
        // 글 속 코드는 좌우 안쪽 5px씩
        assertEquals(listOf(50f), l.wrap(listOf(Run("ab", Style.Code), Run("cd", Style.Plain)), 75f, font))
    }

    @Test
    fun `블록 사이 여백은 겹쳐 큰 쪽만 남는다`() {
        val l = layout()
        l.header("BE-1 · 분류", "제목", null)
        l.body(MarkdownOutline.parse("가\n\n## 나\n\n다"))
        val bars = l.shapes.filter { it.kind == Kind.Bar }
        val rule = l.shapes.single { it.kind == Kind.RuleStrong }
        // 줄 위 = 막대 위 - (줄 높이 - 막대 높이) / 2
        fun top(s: Shape, size: Float, line: Float) = s.y - (size * line - size * 0.95f) / 2
        val first = top(bars[1], 15.5f, 1.85f)
        val heading = top(bars[2], 20f, 1.5f)
        val after = top(bars[3], 15.5f, 1.85f)
        // 머리 선 아래 36px (첫 블록의 위 여백은 버린다) → 문단 → 48px(문단 18과 겹친다) → 소제목 → 18px(소제목 14와 겹친다) → 문단
        assertEquals(rule.y + 1f + 36f, first, 0.01f)
        assertEquals(first + 15.5f * 1.85f + 48f, heading, 0.01f)
        assertEquals(heading + 20f * 1.5f + 18f, after, 0.01f)
    }
}
