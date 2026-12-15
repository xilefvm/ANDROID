package app.kylqex

private val protectedText = Regex("```[\\s\\S]*?(?:```|$)|`[^`\\n]*(?:`|$)|(?is:<think>.*?(?:</think>|$))")
private val controlToken = Regex(
    "<\\|im_start\\|>(?:assistant(?:\\n|$))?|<\\|start_header_id\\|>assistant<\\|end_header_id\\|>|" +
        "<\\|(?:im_end|eot_id|endoftext|end_of_text|assistant)\\|>|<start_of_turn>(?:model|assistant)?|<end_of_turn>",
)
private val terminalEscape = Regex("""\x1B\[[0-?]*[ -/]*[@-~]""")
private val invalidCharacters = Regex("""[\x00-\x08\x0B\x0C\x0E-\x1F\x7F\uFEFF\uFFFD]""")
private val strayCaretLine = Regex("""(?m)^[ \t]*\^+[ \t]*(?:\r?\n|$)""")
private val quotePrefix = Regex("""(?m)^([ \t]*)>(?:[ \t]*>)*(?:[ \t]+|(?=\p{L}|$))""")
private val numericExponent = Regex("""([\p{L}\p{N})\]])\^((?:\{[+-]?[0-9]+\})|[+-]?[0-9]+)""")
private const val exponentDigits = "⁰¹²³⁴⁵⁶⁷⁸⁹"
private val wrappedText = Regex("""\{\{(?:\\|/)+(?:text|texttt|textrm|mathrm|mathbf|operatorname)\{([^{}\n]*)\}\}\}""")
private val incompleteWrappedText = Regex("""\{\{(?:\\|/)+(?:text|texttt|textrm|mathrm|mathbf|operatorname)\{([^{}\n]*)\}?\}?$""")
private val textCommand = Regex("""(?:\\|/)+(?:text|texttt|textrm|mathrm|mathbf|operatorname)\{([^{}\n]*)\}""")
private val fraction = Regex("""\\(?:dfrac|tfrac|frac)\{([^{}\n]+)\}\{([^{}\n]+)\}""")
private val mathDelimiters = Regex("""\\[()\[\]]|\$\$([^$\n]+)\$\$|(?<!\w)\$([^$\n]*[=+^_\\][^$\n]*)\$(?!\w)""")
private val partialMath = Regex("""\{*(?:\\|/)+([A-Za-z]+)(?:\{[^\n]*)?$""")
private val mathCommands = listOf("text", "texttt", "textrm", "mathrm", "mathbf", "operatorname", "frac", "dfrac", "tfrac")
private val partialMarkers = listOf("<think>", "</think>", "<|im_start|>", "<|im_end|>", "<|eot_id|>",
    "<|endoftext|>", "<|end_of_text|>", "<|assistant|>", "<|start_header_id|>", "<start_of_turn>", "<end_of_turn>")
private val mathSymbols = mapOf("times" to "×", "cdot" to "·", "div" to "÷", "leq" to "≤", "geq" to "≥", "neq" to "≠")
private val symbol = Regex("""\\(times|cdot|div|leq|geq|neq)\b""")

/** Limpia marcas del modelo en prosa y conserva el código literalmente. */
internal fun cleanGeneratedText(text: String, streaming: Boolean = false): String = buildString {
    var cursor = 0
    for (match in protectedText.findAll(text)) {
        append(cleanProse(text.substring(cursor, match.range.first), streaming = false,
            startsLine = cursor == 0 || text[cursor - 1] == '\n'))
        if (match.value.startsWith('`')) append(match.value)
        cursor = match.range.last + 1
    }
    append(cleanProse(text.substring(cursor), streaming, startsLine = cursor == 0 || text[cursor - 1] == '\n'))
}.trimStart()

private fun cleanProse(prose: String, streaming: Boolean, startsLine: Boolean): String {
    var text = invalidCharacters.replace(terminalEscape.replace(prose, ""), "")
    text = strayCaretLine.replace(controlToken.replace(text, ""), "")
    text = quotePrefix.replace(text) { match ->
        if (match.range.first == 0 && !startsLine) match.value else match.groupValues[1]
    }
    text = wrappedText.replace(text, "$1")
    if (streaming) {
        partialMath.find(text)?.let { pending ->
            val command = pending.groupValues[1]
            if (mathCommands.any { it.startsWith(command) } &&
                (pending.value.startsWith("{{") || '{' !in pending.value ||
                    pending.value.count { it == '{' } > pending.value.count { it == '}' } ||
                    command.endsWith("frac") && fraction.find(pending.value) == null)
            ) text = text.substring(0, pending.range.first)
        }
    } else text = incompleteWrappedText.replace(text, "$1")
    text = textCommand.replace(text, "$1")
    text = fraction.replace(text) { match ->
        val (numerator, denominator) = match.destructured
        "($numerator) / ($denominator)"
    }
    text = mathDelimiters.replace(text) { it.groupValues[1].ifEmpty { it.groupValues[2] } }
    text = symbol.replace(text) { mathSymbols.getValue(it.groupValues[1]) }
    text = numericExponent.replace(text) { match ->
        val (base, exponent) = match.destructured
        base + exponent.removeSurrounding("{", "}").map { char ->
            when (char) {
                '-' -> '⁻'
                '+' -> '⁺'
                else -> exponentDigits[char - '0']
            }
        }.joinToString("")
    }
    if (streaming) {
        val marker = text.lastIndexOf('<')
        if (marker >= 0 && partialMarkers.any { it.startsWith(text.substring(marker)) }) text = text.substring(0, marker)
    }
    return text
}

/**
 * Hasta dónde mostrar el texto recibido ([received]) partiendo de [shown]: avanza una fracción de lo pendiente
 * (al menos 3 caracteres) y no corta un emoji por la mitad.
 */
internal fun revealEnd(shown: Int, received: CharSequence): Int {
    if (shown >= received.length) return received.length
    var end = minOf(received.length, shown + maxOf(3, (received.length - shown) / 4))
    if (end < received.length && Character.isHighSurrogate(received[end - 1])) end--
    return end
}
