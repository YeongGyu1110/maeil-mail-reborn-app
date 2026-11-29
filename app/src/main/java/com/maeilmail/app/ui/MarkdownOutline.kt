package com.maeilmail.app.ui

/**
 * 답변 마크다운의 뼈대: 문단·제목·목록·코드·인용·표를 나누고 그 글자만 남긴다. 스켈레톤(DocSkeleton)이 본문과 같은 자리에 같은 모양을 그리는 데 쓴다.
 * 본문 스크립트가 쓰는 marked(기본값, GFM)가 블록을 나누는 규칙을 따랐다. 답변들에 쓰인 문법만 다룬다
 * (들여 쓴 목록 없음, 이미지는 HTML <img>로만, 접는 <details>가 셋).
 * 글자는 굵게와 코드만 가린다. 이 둘은 글꼴이 달라 폭이 다르고, 폭이 다르면 줄이 바뀌는 자리가 달라진다.
 */
internal object MarkdownOutline {
    sealed interface Block

    /** 문단. 강제 줄바꿈(끝의 공백 두 개, <br>)으로 나뉜 조각마다 새 줄에서 시작한다 */
    data class Paragraph(val pieces: List<List<Run>>) : Block
    data class Heading(val level: Int, val runs: List<Run>) : Block

    /** 목록. 항목마다 그 안의 블록들. 빈 줄로 띄운 목록(loose)은 항목의 글을 문단으로 감싸 문단 여백이 생긴다 */
    data class Bullets(val ordered: Boolean, val start: Int, val loose: Boolean, val items: List<List<Block>>) : Block
    data class Code(val lines: List<String>) : Block
    data class Quote(val blocks: List<Block>) : Block

    /** 표. 첫 줄이 머리, 칸마다 그 글자 */
    data class Table(val rows: List<List<List<Run>>>) : Block
    data object Rule : Block
    data class Html(val kind: HtmlKind, val text: String = "") : Block

    /** HTML 블록 중 모양이 있는 것. 접는 <details>는 열기 전에는 요약(text) 한 줄만 보인다 */
    enum class HtmlKind { Image, Break, DetailsOpen, DetailsClose, Other }

    data class Run(val text: String, val style: Style)
    enum class Style { Plain, Bold, Code }

    fun parse(markdown: String): List<Block> =
        blocks(markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n'))

    // ---------- 블록 ----------

    private val FENCE = Regex("^( {0,3})(`{3,}|~{3,})(.*)$")
    private val ATX = Regex("^ {0,3}(#{1,6})(?:[ \\t]+(.*?))?(?:[ \\t]+#+)?[ \\t]*$")
    private val HR = Regex("^ {0,3}(?:(?:-[ \\t]*){3,}|(?:\\*[ \\t]*){3,}|(?:_[ \\t]*){3,})$")
    private val QUOTE = Regex("^ {0,3}> ?(.*)$")
    private val ITEM = Regex("^( {0,3})([-*+]|\\d{1,9}[.)])(?:([ \\t]+)(.*))?$")
    private val SETEXT = Regex("^ {0,3}(=+|-+)[ \\t]*$")
    private val TABLE_DELIMITER = Regex("^ {0,3}\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?\\s*$")
    private val HTML_TAG = Regex("^ {0,3}<(/?)([a-zA-Z][a-zA-Z0-9-]*)")

    /** 문단을 끊고 시작할 수 있는 HTML 블록의 태그 (CommonMark 1·6종) */
    private val BLOCK_TAGS = setOf(
        "address", "article", "aside", "base", "basefont", "blockquote", "body", "caption", "center", "col", "colgroup",
        "dd", "details", "dialog", "dir", "div", "dl", "dt", "fieldset", "figcaption", "figure", "footer", "form", "frame",
        "frameset", "h1", "h2", "h3", "h4", "h5", "h6", "head", "header", "hr", "html", "iframe", "legend", "li", "link",
        "main", "menu", "menuitem", "nav", "noframes", "ol", "optgroup", "option", "p", "param", "search", "section",
        "summary", "table", "tbody", "td", "tfoot", "th", "thead", "title", "tr", "track", "ul",
        "script", "pre", "style", "textarea",
    )

    /** 목록 항목의 첫 줄. spaced는 표시 바로 뒤가 빈칸인지 (탭이면 문단을 끊지 못한다, marked) */
    private class Item(val indent: Int, val marker: String, val content: String, val contentIndent: Int, val spaced: Boolean) {
        val ordered get() = marker.last() == '.' || marker.last() == ')'
        /** 같은 목록으로 이어지는 표시인지 (글머리표는 같은 기호, 번호는 같은 구분자) */
        fun sameListAs(other: Item) = if (ordered) other.ordered && other.marker.last() == marker.last() else other.marker == marker
    }

    private fun item(line: String): Item? {
        if (HR.matches(line)) return null
        val m = ITEM.matchEntire(line) ?: return null
        val indent = m.groupValues[1].length
        val marker = m.groupValues[2]
        val gap = m.groupValues[3]
        val spaces = columns(gap, indent + marker.length) - (indent + marker.length)
        val content = m.groupValues[4]
        // 표시 뒤 공백이 다섯 칸 이상이거나 글이 없으면 한 칸만 표시에 속한다
        val after = if (content.isBlank() || spaces > 4) 1 else spaces
        return Item(
            indent, marker, if (spaces > 4) " ".repeat(spaces - 1) + content else content, indent + marker.length + after,
            spaced = gap.startsWith(" "),
        )
    }

    /** start 칸에서 시작한 공백 s가 끝나는 칸 (탭은 네 칸 단위로 맞춘다) */
    private fun columns(s: String, start: Int = 0): Int {
        var col = start
        for (c in s) col = if (c == '\t') (col / 4 + 1) * 4 else col + 1
        return col
    }

    /** 줄 앞의 공백이 차지하는 칸 */
    private fun indentOf(line: String) = columns(line.takeWhile { it == ' ' || it == '\t' })

    /** 줄 앞에서 공백 n칸을 지운다 (걸친 탭은 남는 칸만큼 빈칸으로) */
    private fun dedent(line: String, n: Int): String {
        var col = 0
        var i = 0
        while (i < line.length && col < n && (line[i] == ' ' || line[i] == '\t')) {
            col = if (line[i] == '\t') (col / 4 + 1) * 4 else col + 1
            i++
        }
        return " ".repeat(maxOf(0, col - n)) + line.substring(i)
    }

    private fun htmlStart(line: String, interruptsParagraph: Boolean): Boolean {
        if (line.trimStart().startsWith("<!--")) return true
        val m = HTML_TAG.find(line) ?: return false
        if (m.groupValues[2].lowercase() in BLOCK_TAGS) return true
        // 그 밖의 태그(img, br …)는 한 줄에 태그 하나만 있을 때 블록이 되고, 문단을 끊지는 못한다
        return !interruptsParagraph && Regex("^ {0,3}</?[a-zA-Z][^>]*>\\s*$").matches(line)
    }

    private fun tableAt(lines: List<String>, i: Int) =
        '|' in lines[i] && i + 1 < lines.size && TABLE_DELIMITER.matches(lines[i + 1]) &&
            cells(lines[i]).size == cells(lines[i + 1]).size

    /** 문단 다음 줄이 새 블록을 시작해 문단을 끊는지 */
    private fun interrupts(lines: List<String>, i: Int): Boolean {
        val line = lines[i]
        if (ATX.matches(line) || FENCE.matches(line) || HR.matches(line) || QUOTE.matches(line)) return true
        if (htmlStart(line, interruptsParagraph = true)) return true
        if (tableAt(lines, i)) return true
        val item = item(line) ?: return false
        // 목록은 표시 뒤에 빈칸과 글이 있는 글머리표나 1로 시작하는 번호만 문단을 끊는다
        return item.spaced && item.content.isNotBlank() && (!item.ordered || item.marker.dropLast(1) == "1")
    }

    private fun blocks(lines: List<String>): List<Block> {
        val out = ArrayList<Block>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            when {
                line.isBlank() -> i++
                indentOf(line) >= 4 -> {
                    // 들여 쓴 코드: 네 칸 이상 들여 쓴 줄과 그 사이의 빈 줄
                    val code = ArrayList<String>()
                    while (i < lines.size && (lines[i].isBlank() || indentOf(lines[i]) >= 4)) code += dedent(lines[i++], 4)
                    while (code.isNotEmpty() && code.last().isBlank()) code.removeAt(code.lastIndex)
                    out += Code(code)
                }
                FENCE.matches(line) -> {
                    val m = FENCE.matchEntire(line)!!
                    val indent = m.groupValues[1].length
                    val fence = m.groupValues[2]
                    val close = Regex("^ {0,3}" + Regex.escape(fence.substring(0, 1)) + "{${fence.length},}[ \\t]*$")
                    val code = ArrayList<String>()
                    i++
                    while (i < lines.size && !close.matches(lines[i])) {
                        val l = lines[i++]
                        code += dedent(l, indent)
                    }
                    i++ // 닫는 줄
                    out += Code(code)
                }
                ATX.matches(line) -> {
                    val m = ATX.matchEntire(line)!!
                    out += Heading(m.groupValues[1].length, inline(m.groupValues[2]).flatten())
                    i++
                }
                HR.matches(line) -> { out += Rule; i++ }
                QUOTE.matches(line) -> {
                    // 인용: '>'로 시작하는 줄과 그 뒤에 이어 쓴 문단 줄
                    val inner = ArrayList<String>()
                    while (i < lines.size) {
                        val q = QUOTE.matchEntire(lines[i])
                        if (q != null) inner += q.groupValues[1]
                        else if (lines[i].isBlank() || inner.lastOrNull().isNullOrBlank() || interrupts(lines, i)) break
                        else inner += lines[i]
                        i++
                    }
                    out += Quote(blocks(inner))
                }
                htmlStart(line, interruptsParagraph = false) -> {
                    // HTML 블록은 빈 줄까지 (답변들에 쓰인 것은 모두 그렇다)
                    val html = StringBuilder()
                    while (i < lines.size && !lines[i].isBlank()) html.append(lines[i++]).append('\n')
                    out += html(html.toString())
                }
                tableAt(lines, i) -> {
                    val rows = arrayListOf(cells(lines[i]))
                    i += 2
                    while (i < lines.size && !lines[i].isBlank() && '|' in lines[i] && !interrupts(lines, i)) rows += cells(lines[i++])
                    out += Table(rows.map { row -> row.map { inline(it).flatten() } })
                }
                item(line) != null -> i = list(lines, i, out)
                else -> {
                    val text = arrayListOf(line)
                    i++
                    while (i < lines.size && !lines[i].isBlank()) {
                        val setext = SETEXT.matchEntire(lines[i])
                        if (setext != null) {
                            out += Heading(if (setext.groupValues[1][0] == '=') 1 else 2, inline(text.joinToString("\n")).flatten())
                            text.clear()
                            i++
                            break
                        }
                        if (interrupts(lines, i)) break
                        text += lines[i++]
                    }
                    if (text.isNotEmpty()) out += Paragraph(inline(text.joinToString("\n")))
                }
            }
        }
        return out
    }

    /** i번째 줄에서 시작하는 목록을 읽어 out에 넣고, 목록 다음 줄의 번호를 돌려준다 */
    private fun list(lines: List<String>, start: Int, out: MutableList<Block>): Int {
        val first = item(lines[start])!!
        val items = ArrayList<List<Block>>()
        var loose = false
        var i = start
        while (i < lines.size) {
            val item = item(lines[i]) ?: break
            if (!first.sameListAs(item)) break
            val body = arrayListOf(item.content)
            i++
            var blank = false
            while (i < lines.size) {
                val l = lines[i]
                when {
                    l.isBlank() -> { body += ""; blank = true }
                    indentOf(l) >= item.contentIndent -> { body += dedent(l, item.contentIndent); blank = false }
                    // 빈 줄 뒤에 덜 들여 쓴 줄, 또는 새 항목·새 블록이 오면 이 항목이 끝난다. 아니면 앞 문단에 이어 쓴 줄이다
                    blank || item(l) != null || interrupts(lines, i) -> break
                    else -> body += l.trim()
                }
                i++
            }
            var trailing = 0
            while (body.size > 1 && body.last().isBlank()) { body.removeAt(body.lastIndex); trailing++ }
            // 항목 안의 블록 사이나 항목 사이에 빈 줄이 있으면 띄운 목록이다
            if (body.any { it.isBlank() }) loose = true
            items += blocks(body)
            if (trailing > 0 && i < lines.size && item(lines[i])?.let(first::sameListAs) == true) loose = true
        }
        out += Bullets(first.ordered, first.marker.dropLast(if (first.ordered) 1 else 0).toIntOrNull() ?: 1, loose, items)
        return i
    }

    private fun html(text: String): Html {
        val lower = text.lowercase()
        return when {
            "<details" in lower -> Html(
                HtmlKind.DetailsOpen,
                Regex("<summary[^>]*>(.*?)</summary>", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1)?.trim().orEmpty(),
            )
            "</details" in lower -> Html(HtmlKind.DetailsClose)
            "<img" in lower -> Html(HtmlKind.Image)
            Regex("^\\s*(<br\\s*/?>\\s*)+$").matches(lower) -> Html(HtmlKind.Break)
            else -> Html(HtmlKind.Other)
        }
    }

    /** 표의 한 줄을 칸으로 나눈다 (양 끝의 '|'는 버리고, '\|'는 글자로 둔다) */
    private fun cells(row: String): List<String> {
        var s = row.trim()
        if (s.startsWith("|")) s = s.drop(1)
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.dropLast(1)
        return s.split(Regex("(?<!\\\\)\\|")).map { it.trim().replace("\\|", "|") }
    }

    // ---------- 글자 ----------

    private const val BREAK = '\u0000'
    private val ENTITIES = mapOf("&nbsp;" to " ", "&lt;" to "<", "&gt;" to ">", "&amp;" to "&", "&quot;" to "\"", "&#39;" to "'")
    private const val PUNCTUATION = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

    /**
     * 문단 글을 강제 줄바꿈으로 나눈 조각들로. 조각마다 글자 모양(보통·굵게·코드)이 같은 덩어리로 묶는다.
     * 링크는 글자만, HTML 태그는 지우고(<br>은 줄바꿈), 빈칸은 하나로 줄인다 (화면에서 줄바꿈 자리를 셀 때 필요한 만큼만)
     */
    fun inline(source: String): List<List<Run>> {
        // 끝에 공백 두 개 이상이나 '\'를 둔 줄바꿈은 강제 줄바꿈, 나머지 줄바꿈은 빈칸이다
        val text = source.trim().replace(Regex("( {2,}|\\\\)\n"), "$BREAK").replace('\n', ' ')
        val chars = ArrayList<Pair<Char, Style>>()
        var bold = false
        // '**'가 짝이 맞을 때만 굵게로 본다
        val boldMarks = Regex("\\*\\*").findAll(text.replace(Regex("`+[^`]*`+"), "")).count()
        var pairsLeft = boldMarks / 2 * 2
        var i = 0
        fun add(s: String, style: Style) { for (c in s) chars += c to style }
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\\' && i + 1 < text.length && text[i + 1] in PUNCTUATION -> { add(text[i + 1].toString(), if (bold) Style.Bold else Style.Plain); i += 2 }
                c == '`' -> {
                    val ticks = text.drop(i).takeWhile { it == '`' }.length
                    val end = Regex("(?<!`)" + "`".repeat(ticks) + "(?!`)").find(text, i + ticks)
                    if (end == null) { add("`".repeat(ticks), if (bold) Style.Bold else Style.Plain); i += ticks }
                    else {
                        var code = text.substring(i + ticks, end.range.first).replace(BREAK, ' ')
                        if (code.length > 2 && code.startsWith(' ') && code.endsWith(' ') && code.isNotBlank()) code = code.substring(1, code.length - 1)
                        add(code, Style.Code)
                        i = end.range.last + 1
                    }
                }
                text.startsWith("**", i) && pairsLeft > 0 -> { bold = !bold; pairsLeft--; i += 2 }
                c == '!' && text.startsWith("![", i) -> i = link(text, i + 1)?.let { it.second } ?: run { add("!", style(bold)); i + 1 }
                c == '[' -> {
                    val l = link(text, i)
                    if (l == null) { add("[", style(bold)); i++ }
                    else {
                        // 링크 글자 안의 굵게·코드도 그대로 본다
                        for (run in inline(l.first).flatten()) add(run.text, if (run.style == Style.Plain && bold) Style.Bold else run.style)
                        i = l.second
                    }
                }
                c == '<' -> {
                    val tag = Regex("^<(/?[a-zA-Z][^<>]*|https?://[^<>\\s]+)>").find(text.substring(i))
                    when {
                        tag == null -> { add("<", style(bold)); i++ }
                        tag.groupValues[1].startsWith("http") -> { add(tag.groupValues[1], style(bold)); i += tag.value.length }
                        else -> {
                            if (Regex("^br\\b", RegexOption.IGNORE_CASE).containsMatchIn(tag.groupValues[1])) chars += BREAK to Style.Plain
                            i += tag.value.length
                        }
                    }
                }
                c == '&' -> {
                    val entity = ENTITIES.keys.firstOrNull { text.startsWith(it, i) }
                    if (entity == null) { add("&", style(bold)); i++ } else { add(ENTITIES.getValue(entity), style(bold)); i += entity.length }
                }
                else -> { chars += c to style(bold); i++ }
            }
        }
        // 강제 줄바꿈으로 나누고, 빈칸을 하나로 줄여 같은 모양끼리 묶는다
        val pieces = ArrayList<List<Run>>()
        var runs = ArrayList<Run>()
        val buffer = StringBuilder()
        var current: Style? = null
        fun flush() {
            if (buffer.isNotEmpty()) runs += Run(buffer.toString(), current!!)
            buffer.clear()
        }
        fun endPiece() {
            flush()
            pieces += trim(runs)
            runs = ArrayList()
        }
        for ((c, style) in chars) {
            if (c == BREAK) { endPiece(); current = null; continue }
            val ch = if (c == ' ' || c == '\t') ' ' else c
            if (ch == ' ' && (buffer.endsWith(" ") || (buffer.isEmpty() && runs.lastOrNull()?.text?.endsWith(" ") == true))) continue
            if (style != current) { flush(); current = style }
            buffer.append(ch)
        }
        endPiece()
        return pieces
    }

    private fun style(bold: Boolean) = if (bold) Style.Bold else Style.Plain

    /** 줄 앞뒤의 빈칸을 지운다 (코드 덩어리 안의 빈칸은 둔다) */
    private fun trim(runs: List<Run>): List<Run> {
        val out = runs.toMutableList()
        while (out.isNotEmpty() && out.first().style != Style.Code && out.first().text.isBlank()) out.removeAt(0)
        while (out.isNotEmpty() && out.last().style != Style.Code && out.last().text.isBlank()) out.removeAt(out.lastIndex)
        if (out.isNotEmpty() && out.first().style != Style.Code) out[0] = out[0].copy(text = out[0].text.trimStart())
        if (out.isNotEmpty() && out.last().style != Style.Code) out[out.lastIndex] = out.last().copy(text = out.last().text.trimEnd())
        return out
    }

    /** text[at]의 '['에서 시작하는 [글자](주소)를 찾아 (글자, 링크 다음 자리)로. 링크가 아니면 null */
    private fun link(text: String, at: Int): Pair<String, Int>? {
        var depth = 0
        var close = -1
        var i = at
        while (i < text.length) {
            when (text[i]) {
                '\\' -> i++
                '[' -> depth++
                ']' -> if (--depth == 0) { close = i; break }
            }
            i++
        }
        if (close < 0 || close + 1 >= text.length || text[close + 1] != '(') return null
        depth = 0
        i = close + 1
        while (i < text.length) {
            when (text[i]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return text.substring(at + 1, close) to i + 1
            }
            i++
        }
        return null
    }
}
