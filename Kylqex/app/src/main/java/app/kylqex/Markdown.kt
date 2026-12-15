package app.kylqex

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp

/** Un trozo de respuesta: texto con estilo, bloque de código o tabla. */
sealed interface Block {
    data class Text(val text: AnnotatedString) : Block
    data class Code(val code: String) : Block
    data class Table(val header: List<AnnotatedString>, val rows: List<List<AnnotatedString>>) : Block
}

private val SEPARATOR = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")
private val HEADING = Regex("^#{1,6}[ \t]+")
private val LIST_ITEM = Regex("""^([ \t]*)([-*+•]|(?:[0-9]{1,6}|[a-zA-Z])[.)])[ \t]+(?=\S)""")
private val INLINE_STYLE = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`")

internal fun formatDraftLists(text: String, codeColor: Color): AnnotatedString =
    if ("```" !in text && text.lineSequence().any { LIST_ITEM.containsMatchIn(it) }) inline(text, codeColor)
    else AnnotatedString(text)

internal fun appendListMarker(draft: String, ordered: Boolean): String {
    val lastLine = draft.trimEnd('\n').substringAfterLast('\n')
    val previousNumber = LIST_ITEM.find(lastLine)?.groupValues?.get(2)?.dropLast(1)?.toIntOrNull()
    val marker = if (ordered) "${(previousNumber ?: 0) + 1}. " else "- "
    val separator = if (draft.isEmpty() || draft.endsWith('\n')) "" else "\n"
    return draft + separator + marker
}

// shortcut: Markdown mínimo (negrita, código, títulos, viñetas, tablas); cambiar a una librería si hacen falta enlaces o anidados
fun parseMarkdown(src: String, codeColor: Color): List<Block> =
    src.split("```").flatMapIndexed { i, part ->
        if (i % 2 == 1) listOf(Block.Code(part.substringAfter('\n', part).trimEnd()))
        else prose(part, codeColor)
    }

/** Separa tablas (cabecera + línea |---| + filas) del texto normal. */
private fun prose(part: String, codeColor: Color): List<Block> {
    val out = mutableListOf<Block>()
    val lines = part.lines()
    val text = mutableListOf<String>()
    fun flushText() {
        text.joinToString("\n").trim('\n').takeIf { it.isNotBlank() }?.let { out += Block.Text(inline(it, codeColor)) }
        text.clear()
    }
    var i = 0
    while (i < lines.size) {
        if (lines[i].contains('|') && i + 1 < lines.size && SEPARATOR.matches(lines[i + 1])) {
            flushText()
            val header = cells(lines[i]).map { inline(it, codeColor) }
            i += 2
            val rows = mutableListOf<List<AnnotatedString>>()
            while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) {
                rows += cells(lines[i]).map { inline(it, codeColor) }.let { r -> List(header.size) { r.getOrElse(it) { AnnotatedString("") } } }
                i++
            }
            out += Block.Table(header, rows)
        } else text += lines[i++]
    }
    flushText()
    return out
}

private fun cells(line: String) = line.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }

private fun inline(text: String, codeColor: Color) = buildAnnotatedString {
    text.lines().forEachIndexed { n, raw ->
        if (n > 0) append('\n')
        val heading = HEADING.find(raw)
        val item = if (heading == null) LIST_ITEM.find(raw) else null
        if (item != null) {
            val (indent, marker) = item.destructured
            val label = if (marker.length > 1) marker else "•"
            val offset = (indent.sumOf { char -> if (char == '\t') 4 else 1 } * 7).coerceAtMost(56)
            withStyle(ParagraphStyle(textIndent = TextIndent(offset.sp, (offset + label.length * 8 + 8).sp))) {
                append("$label  ")
                appendInline(raw.substring(item.range.last + 1), codeColor)
            }
            return@forEachIndexed
        }
        val line = if (heading != null) raw.removeRange(heading.range) else raw
        val start = length
        appendInline(line, codeColor)
        if (heading != null) addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 18.sp), start, length)
    }
}

private fun AnnotatedString.Builder.appendInline(line: String, codeColor: Color) {
    var last = 0
    INLINE_STYLE.findAll(line).forEach { m ->
        append(line.substring(last, m.range.first))
        if (m.groupValues[1].isNotEmpty()) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[1]) }
        else withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = codeColor)) { append(m.groupValues[2]) }
        last = m.range.last + 1
    }
    append(line.substring(last))
}

/** Texto plano para leer en voz alta: sin símbolos de Markdown. */
fun speakable(md: String) = md.replace(Regex("```[\\s\\S]*?```"), " ")
    .replace(Regex("[*`#|>]"), "").replace(Regex("-{3,}"), " ").replace(Regex("\\s+"), " ").trim()
