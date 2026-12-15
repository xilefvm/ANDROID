package app.kylqex

private val protectedText = Regex("```[\\s\\S]*?(?:```|$)|`[^`\\n]*(?:`|$)|(?is:<think>.*?(?:</think>|$))")
private val controlToken = Regex("<\\|im_start\\|>(?:assistant(?:\\n|$))?|<\\|(?:im_end|eot_id|endoftext|assistant)\\|>")
private val wrappedText = Regex("""\{\{(?:\\|/)+(?:text|texttt|textrm|mathrm|mathbf|operatorname)\{([^{}\n]*)\}\}\}""")
private val incompleteWrappedText = Regex("""\{\{(?:\\|/)+(?:text|texttt|textrm|mathrm|mathbf|operatorname)\{([^{}\n]*)\}?\}?$""")
private val textCommand = Regex("""(?:\\|/)+(?:text|texttt|textrm|mathrm|mathbf|operatorname)\{([^{}\n]*)\}""")
private val fraction = Regex("""\\(?:dfrac|tfrac|frac)\{([^{}\n]+)\}\{([^{}\n]+)\}""")
private val mathDelimiters = Regex("""\\[()\[\]]|\$\$([^$\n]+)\$\$|(?<!\w)\$([^$\n]*[=+^_\\][^$\n]*)\$(?!\w)""")
private val partialMath = Regex("""\{*(?:\\|/)+([A-Za-z]+)(?:\{[^\n]*)?$""")
private val mathCommands = listOf("text", "texttt", "textrm", "mathrm", "mathbf", "operatorname", "frac", "dfrac", "tfrac")
private val partialMarkers = listOf("<think>", "</think>", "<|im_start|>", "<|im_end|>", "<|eot_id|>", "<|endoftext|>", "<|assistant|>")
private val mathSymbols = mapOf("times" to "×", "cdot" to "·", "div" to "÷", "leq" to "≤", "geq" to "≥", "neq" to "≠")
private val symbol = Regex("""\\(times|cdot|div|leq|geq|neq)\b""")

/** Limpia marcas del modelo en prosa y conserva el código literalmente. */
internal fun cleanGeneratedText(text: String, streaming: Boolean = false): String = buildString {
    var cursor = 0
    for (match in protectedText.findAll(text)) {
        append(cleanProse(text.substring(cursor, match.range.first), streaming = false))
        if (match.value.startsWith('`')) append(match.value)
        cursor = match.range.last + 1
    }
    append(cleanProse(text.substring(cursor), streaming))
}.trimStart()

private fun cleanProse(prose: String, streaming: Boolean): String {
    var text = controlToken.replace(prose, "")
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
    if (streaming) {
        val marker = text.lastIndexOf('<')
        if (marker >= 0 && partialMarkers.any { it.startsWith(text.substring(marker)) }) text = text.substring(0, marker)
    }
    return text
}
