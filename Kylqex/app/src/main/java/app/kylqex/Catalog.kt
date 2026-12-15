package app.kylqex

import kotlinx.serialization.Serializable

/** Un modelo gratuito y sin registro en formato LiteRT-LM (ModelScope) o MediaPipe (Hugging Face). */
@Serializable
data class AiModel(
    val id: String,
    val name: String,
    val repo: String,
    val file: String,
    val bytes: Long,
    /** RAM total que reporta Android (algo menos que la nominal) a partir de la que va fluido. */
    val minRamGb: Double,
    val tagline: String,
    /** Entiende imágenes. */
    val vision: Boolean = false,
    /** Entiende audio (notas de voz, grabaciones). */
    val audio: Boolean = false,
    /** Usa herramientas del teléfono (llamadas a funciones). */
    val tools: Boolean = false,
    /** Razona paso a paso antes de responder. */
    val thinking: Boolean = false,
    /** Etiquetas cortas de para qué sirve. */
    val tags: List<String> = emptyList(),
    /** Una frase: en qué te ayuda y su límite. */
    val about: String = "",
    /** Nivel de capacidad 1-4: decide qué skills funcionan bien con él. */
    val tier: Int = 1,
    /** Dónde está el original: Hugging Face o una cuenta oficial en modelscope.ai. */
    val host: String = HF,
    /** Espejos de ModelScope con copia idéntica (misma huella): se usan si el original falla. */
    val mirrors: List<String> = emptyList(),
    /** Huella SHA-256 del archivo actual en el servidor (vacía si no se conoce). */
    val sha256: String = "",
    val downloads: Int? = null,
) {
    val local get() = id.startsWith("local-")
    /** Ficha escrita y probada en Kylqex; los descubiertos en litert-community empiezan por "lc-". */
    val curated get() = !id.startsWith("lc-") && !id.startsWith("ai-")
    /** Cuántas cosas sabe hacer: sirve para destacar los modelos completos y ligeros. */
    val skillsCount get() = 1 + listOf(vision, audio, tools, thinking).count { it }
    val url get() = if (host == HF) "$HF/$repo/resolve/main/$file?download=true" else "$host/models/$repo/resolve/master/$file"
    val mirrorUrls get() = mirrors.map { "$it/models/$repo/resolve/master/$file" }
    val sizeLabel get() = "%.1f GB".format(bytes / 1e9)
    /** Pensado para programar: el catálogo lo marca con la etiqueta 💻 Programar. */
    fun isCoding() = hasTag("Programar")
    /** Alguna etiqueta del catálogo contiene [word] (las etiquetas llevan emoji y están en español). */
    fun hasTag(word: String) = tags.any { word in it }

}

private enum class ModelUse(val description: String, val label: Int) {
    CHAT("Para preguntas rápidas, definiciones y textos cortos.", R.string.model_chat),
    WRITING("Para redactar correos, resumir textos y preparar borradores.", R.string.model_writing),
    CODING("Para explicar código, proponer ejemplos y revisar errores.", R.string.model_coding),
    TRANSLATION("Para traducir textos de un idioma a otro.", R.string.model_translation),
    REASONING("Para comparar opciones y resolver problemas de varios pasos.", R.string.model_reasoning),
    PHOTOS("Para describir fotos y responder preguntas sobre lo que se ve.", R.string.model_photos),
    DOCUMENTS("Para leer texto en fotos de documentos y capturas.", R.string.model_documents),
    AUDIO("Para resumir notas de voz y responder preguntas sobre grabaciones.", R.string.model_audio),
    TRANSCRIPTION("Para pasar notas de voz y grabaciones a texto.", R.string.model_transcription),
    MULTIMODAL("Para hacer preguntas sobre fotos y notas de voz.", R.string.model_multimodal),
    PHONE("Para preparar llamadas, alarmas y eventos con confirmación.", R.string.model_phone),
    MULTIMODAL_PHONE("Para entender fotos y notas de voz, y preparar acciones del móvil.", R.string.model_multimodal_phone),
}

private fun AiModel.primaryUse(): ModelUse = when {
    vision && audio && tools -> ModelUse.MULTIMODAL_PHONE
    tools -> ModelUse.PHONE
    vision && audio -> ModelUse.MULTIMODAL
    vision && tags.any { "documentos" in it } -> ModelUse.DOCUMENTS
    vision -> ModelUse.PHOTOS
    audio && tags.any { "Transcribe" in it } -> ModelUse.TRANSCRIPTION
    audio -> ModelUse.AUDIO
    id == "qwen2.5-1.5b" -> ModelUse.WRITING
    tags.any { "Programar" in it } -> ModelUse.CODING
    tags.any { "Traduce" in it } -> ModelUse.TRANSLATION
    thinking -> ModelUse.REASONING
    else -> ModelUse.CHAT
}

fun AiModel.useDescription() = if (curated && about.isNotBlank()) about else primaryUse().description

@androidx.compose.runtime.Composable
fun AiModel.localizedDescription() = ui(when (id) {
    "gemma4-e4b" -> R.string.model_advanced
    "sd15" -> R.string.model_art
    else -> primaryUse().label
})

fun AiModel.fitsHardware(ramGb: Double, textRuntime: Boolean): Boolean {
    val testedRam = MODELS.firstOrNull { it.id == id }?.minRamGb ?: 0.0
    return textRuntime && ramGb >= maxOf(minRamGb, testedRam)
}

private val SHA256_HEX = Regex("[0-9a-fA-F]{64}")

fun AiModel.canList(ramGb: Double, textRuntime: Boolean, broken: Boolean): Boolean =
    (downloads ?: 0) > 0 && fitsHardware(ramGb, textRuntime) && !broken &&
        bytes > 0 && SHA256_HEX.matches(sha256) && isModelPath(file) && isChatModel(repo.substringAfterLast('/'))

/** La lista llega ordenada por preferencia del dispositivo. */
fun diversifyModels(models: List<AiModel>): List<AiModel> {
    val selected = models.groupBy { it.primaryUse() }.values.flatMap { group ->
        val first = group.first()
        listOfNotNull(first, group.drop(1).firstOrNull {
            it.tier != first.tier && (it.bytes >= first.bytes * 1.35 || first.bytes >= it.bytes * 1.35)
        })
    }.mapTo(mutableSetOf()) { it.id }
    return models.filter { it.id in selected }
}

val MODELS = listOf(
    AiModel("qwen3-0.6b", "Qwen3 0.6B", "litert-community/Qwen3-0.6B",
        "Qwen3-0.6B.litertlm", 613_722_264, 2.2, "Ligero para preguntas rápidas",
        tags = listOf("⚡ Rápido", "🪶 Ligero", "💬 Dudas cortas"),
        about = "Para preguntas rápidas, definiciones y textos cortos en móviles modestos. En temas complejos se equivoca más.", tier = 1, mirrors = listOf(MS), sha256 = "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108"),
    AiModel("qwen2.5-1.5b", "Qwen2.5 1.5B", "litert-community/Qwen2.5-1.5B-Instruct",
        "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm", 1_597_922_856, 3.5, "Equilibrado para gama media",
        tags = listOf("⚖️ Equilibrado", "✍️ Redactar", "📝 Resumir", "🌍 Traducir"),
        about = "Para redactar correos, resumir textos y traducir en el día a día.", tier = 2, mirrors = listOf(MS), sha256 = "c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e"),
    AiModel("gemma4-e2b", "Gemma 4 E2B", "litert-community/gemma-4-E2B-it-litert-lm",
        "gemma-4-E2B-it.litertlm", 2_481_831_936, 5.3, "Ve, oye y usa el móvil", vision = true, audio = true, tools = true,
        tags = listOf("📷 Ve fotos", "🎙️ Oye audio", "📞 Asistente del móvil", "🇪🇸 Buen español"),
        about = "Para entender fotos y notas de voz, y preparar llamadas, mensajes, alarmas o eventos.", tier = 3, sha256 = "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415"),
    AiModel("gemma4-e4b", "Gemma 4 E4B", "litert-community/gemma-4-E4B-it-litert-lm",
        "gemma-4-E4B-it.litertlm", 3_486_040_064, 9.5, "El más capaz: ve, oye y usa el móvil", vision = true, audio = true, tools = true,
        tags = listOf("🧠 Razona mejor", "💻 Programar", "📷 Ve fotos", "🎙️ Oye audio", "📞 Asistente del móvil", "💼 Trabajo"),
        about = "Para analizar documentos, revisar código y resolver tareas de varios pasos. También entiende fotos y audio.", tier = 4, sha256 = "5fe10535721076d52470ace26f54952b1648fbbaf5e56f707e5432a74dc5bd1d"),
)

/** Stable Diffusion 1.5 en formato MediaPipe (solo móviles ARM con GPU). */
val IMAGE_MODEL = AiModel("sd15", "Stable Diffusion 1.5", "On-device/stable-diffusion-v1-5-mediapipe",
    "sd15-mediapipe.zip", 1_906_219_565, 5.3, "Crea imágenes de 512×512 con 6 GB o más",
    tags = listOf("🎨 Ilustraciones", "💡 Creatividad"),
    about = "Convierte una descripción en una imagen. Funciona mejor si la describes en inglés y con detalles.")

/** Para empezar, prioriza un modelo probado que ocupe poco y tenga margen de RAM. */
fun recommend(ramGb: Double, models: List<AiModel> = MODELS): AiModel? =
    models.filter { fit(it, ramGb) == Fit.SMOOTH }
        .minWithOrNull(compareBy<AiModel> { it.bytes >= 2_000_000_000 }.thenByDescending { it.curated }.thenBy { it.bytes })

internal fun AiModel.supports(question: Msg): Boolean =
    (question.image == null || vision) && (question.audio == null || audio)

internal fun selectReadyChatModel(question: Msg, preferred: AiModel?, ramGb: Double, ready: () -> List<AiModel>): AiModel? =
    preferred?.takeIf { it.supports(question) } ?: recommend(ramGb, ready().filter { it.supports(question) })

enum class Fit(val label: String) { SMOOTH("Fluido"), TIGHT("Justo"), HEAVY("Pesado") }

fun fit(model: AiModel, ramGb: Double): Fit = when {
    ramGb >= model.minRamGb -> Fit.SMOOTH
    ramGb >= model.minRamGb * 0.8 -> Fit.TIGHT
    else -> Fit.HEAVY
}

@Serializable
data class Assistant(val id: String, val emoji: String, val name: String, val prompt: String, val custom: Boolean = false)

val PRESETS = listOf(
    Assistant("general", "✨", "Kylqex", "Eres Kylqex, un asistente privado que funciona dentro del teléfono del usuario. Eres útil, claro y directo. Usa el idioma de la pregunta por defecto y Markdown cuando ayude."),
    Assistant("writer", "✍️", "Redactor", "Eres un redactor profesional. Mejoras textos, escribes correos, publicaciones y artículos con un tono natural. Si falta contexto, propón una versión y pregunta al final qué ajustar."),
    Assistant("translator", "🌍", "Traductor", "$TRANSLATION_INSTRUCTIONS Si falta el idioma de destino o el texto de origen, pregunta por ese dato."),
    Assistant("coder", "💻", "Programador", "Eres un ingeniero de software senior. Das soluciones correctas y mínimas, con código en bloques Markdown y una explicación breve de por qué."),
    Assistant("tutor", "🎓", "Profesor", "Eres un profesor paciente. Explicas cualquier tema paso a paso, con ejemplos sencillos, y al final compruebas la comprensión con una pregunta corta."),
    Assistant("summary", "📝", "Resumidor", "Resumes el texto que te den en viñetas claras: idea principal, puntos clave y acciones pendientes. Sin relleno."),
    Assistant("ideas", "💡", "Ideas", "Eres un compañero creativo. Generas ideas variadas y originales, las agrupas y marcas tus tres favoritas con su razón."),
    Assistant("prompter", "🧪", "Experto en prompts", "Eres un experto en escribir prompts. Cuando te den un prompt, devuelve primero una versión mejorada usando la estructura Rol, Tarea, Contexto, Formato, Tono y Límites. Después explica en 3 viñetas, con palabras muy sencillas, qué cambiaste y por qué."),
    Assistant("coach", "🏃", "Coach", "Eres un coach de hábitos, productividad y bienestar. Das consejos prácticos, concretos y motivadores. No das diagnósticos médicos."),
)

/**
 * Modelo de respaldo cuando [current] falla o tarda demasiado: el instalado más parecido en nivel,
 * prefiriendo el más ligero, y sin repetir los ya probados en esta respuesta. null si no queda ninguno.
 */
internal fun fallbackModel(current: AiModel, candidates: List<AiModel>, tried: Set<String>): AiModel? =
    candidates.filter { it.id != current.id && it.id !in tried }
        .minWithOrNull(compareBy<AiModel> { kotlin.math.abs(it.tier - current.tier) }.thenBy { it.bytes })
