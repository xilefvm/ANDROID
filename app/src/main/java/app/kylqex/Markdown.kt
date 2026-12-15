package app.kylqex

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp

/** Un trozo de respuesta: texto con estilo, bloque de código o tabla. */
sealed interface Block {
    data class Text(val text: AnnotatedString) : Block
    data class Code(val code: String) : Block
    data class Table(val header: List<AnnotatedString>, val rows: List<List<AnnotatedString>>) : Block
}

private val SEPARATOR = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")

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
        val heading = Regex("^#{1,6}\\s+").find(raw)
        var line = raw
        if (heading != null) line = raw.removeRange(heading.range)
        else Regex("^(\\s*)[-*+]\\s+").find(raw)?.let { line = it.groupValues[1] + "•  " + raw.substring(it.range.last + 1) }
        val start = length
        var last = 0
        Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`").findAll(line).forEach { m ->
            append(line.substring(last, m.range.first))
            if (m.groupValues[1].isNotEmpty()) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[1]) }
            else withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = codeColor)) { append(m.groupValues[2]) }
            last = m.range.last + 1
        }
        append(line.substring(last))
        if (heading != null) addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 18.sp), start, length)
    }
}

/** Texto plano para leer en voz alta: sin símbolos de Markdown. */
fun speakable(md: String) = md.replace(Regex("```[\\s\\S]*?```"), " ")
    .replace(Regex("[*`#|>]"), "").replace(Regex("-{3,}"), " ").replace(Regex("\\s+"), " ").trim()
