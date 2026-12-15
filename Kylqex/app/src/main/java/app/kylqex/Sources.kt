package app.kylqex

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.net.HttpURLConnection
import java.net.URL

// ---------- catálogo vivo: Hugging Face (original) y ModelScope (espejo verificado) ----------

const val HF = "https://huggingface.co"
const val MS = "https://www.modelscope.cn"
const val MSAI = "https://www.modelscope.ai"
const val ORG = "litert-community"
private const val PUBLISHED_CATALOG_URL =
    "https://raw.githubusercontent.com/xilefvm/ANDROID/main/Kylqex/catalog/models.json"

/** Un archivo de un repositorio: ruta, tamaño y huella SHA-256. */
data class RemoteFile(val path: String, val size: Long, val sha256: String)

/** Un repositorio del listado: nombre, descargas y pistas (tarea y etiquetas en minúsculas). */
data class RepoHit(val name: String, val downloads: Int, val signals: String)

/** Listado de Hugging Face (api/models?author=...): descarta los privados y los que piden registro. */
fun parseHfModels(json: String): List<RepoHit> = runCatching {
    Json.parseToJsonElement(json).jsonArray.map { it.jsonObject }
        .filter { m -> m["private"]?.jsonPrimitive?.content != "true" && m["gated"]?.jsonPrimitive?.content.let { it == null || it == "false" } }
        .map { m ->
            val tags = (m["tags"] as? kotlinx.serialization.json.JsonArray).orEmpty().map { it.jsonPrimitive.content }
            RepoHit(m.s("id").substringAfter("/"), m["downloads"]?.jsonPrimitive?.intOrNull ?: 0,
                (listOf(m.s("pipeline_tag")) + tags).joinToString(" ").lowercase())
        }
}.getOrDefault(emptyList())

/** Archivos LFS de un repo de Hugging Face (la huella oficial está en lfs.oid). */
fun parseHfTree(json: String): List<RemoteFile> = runCatching {
    Json.parseToJsonElement(json).jsonArray.map { it.jsonObject }.mapNotNull { e ->
        val lfs = e["lfs"]?.jsonObject ?: return@mapNotNull null
        RemoteFile(e.s("path"), lfs["size"]!!.jsonPrimitive.long, lfs.s("oid"))
    }
}.getOrDefault(emptyList())

/** Archivos de un repo en ModelScope (campos Path, Size, Sha256). */
fun parseModelScopeFiles(json: String): List<RemoteFile> = runCatching {
    Json.parseToJsonElement(json).jsonObject["Data"]!!.jsonObject["Files"]!!.jsonArray.map { it.jsonObject }
        .filter { it["Type"]?.jsonPrimitive?.content != "tree" }
        .map { RemoteFile(it.s("Path"), it["Size"]!!.jsonPrimitive.long, it.s("Sha256")) }
}.getOrDefault(emptyList())

/** Resultados del buscador de ModelScope (sirve para .ai y .cn): organización/nombre, descargas y pistas. */
fun parseModelScopeSearch(json: String): List<Pair<String, RepoHit>> = runCatching {
    val data = Json.parseToJsonElement(json).jsonObject["Data"]!!.jsonObject
    (data["Model"]?.jsonObject ?: data)["Models"]!!.jsonArray.map { it.jsonObject }.map { m ->
        val tasks = (m["Tasks"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.s("Name") }
        val tags = (m["Tags"] as? kotlinx.serialization.json.JsonArray).orEmpty().map { it.jsonPrimitive.content }
        m.s("Path") to RepoHit(m.s("Name"), m["Downloads"]?.jsonPrimitive?.intOrNull ?: 0, (tasks + tags).joinToString(" ").lowercase())
    }
}.getOrDefault(emptyList())

/** ModelScope solo sirve de espejo si su copia es idéntica al original (misma ruta, tamaño y huella). */
fun mirrorMatches(original: RemoteFile, mirror: List<RemoteFile>) =
    mirror.any { it.path == original.path && it.size == original.size && it.sha256.equals(original.sha256, ignoreCase = true) }

private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.content.orEmpty()

/**
 * Repos que no conversan: generan voz o imágenes, solo calculan vectores o son visión artificial pura.
 * Los multimodales (ven u oyen y responden con texto) sí entran.
 */
private val NOT_CHAT = Regex(
    "functiongemma|base\\b|-base|embed|tts|kokoro|phonon|pocket-tts|proofread|encoder|resnet|efficientnet|inception|vit_|npu|nepali|demo|" +
        "weight-space|olmicro|klm|z-image|flux|esrgan|gfpgan|zero-dce|yunet|saliency|spoofing|nima|cardiac|bonsai-image|" +
        "silent-face|laya|1bit|poc", RegexOption.IGNORE_CASE)
private val NOT_CHAT_TASK = Regex("text-to-speech|feature-extraction|sentence-similarity|image-classification|text-to-image")

fun isChatModel(name: String) = !NOT_CHAT.containsMatchIn(name)

fun isModelPath(path: String): Boolean =
    path.endsWith(".litertlm") && '\\' !in path && path.split('/').none { it.isBlank() || it == "." || it == ".." }

/** Variantes de chip, GPU, web o experimentales: elegimos siempre el archivo genérico. */
private val SPECIAL_FILE = Regex(
    "npu|web|tensor_g|qualcomm|qcs|mediatek|mt\\d{4}|intel|coreai|exynos|snapdragon|_lnl|_ptl|gpu|composite|experimental|" +
        "v0190|v0200|fp32|f32|f16|fp16|channels_last|ekv512|ekv16384|ekv32768|_32k|fixb|-vl|multimodal|1loop|ctx|_c2048|mlp",
    RegexOption.IGNORE_CASE)

private val INT4 = Regex("int4|q4|wi4", RegexOption.IGNORE_CASE)

/** El archivo .litertlm a descargar de un repo: genérico, preferiblemente int4 (más rápido). */
fun pickFile(files: List<RemoteFile>): RemoteFile? {
    val ok = files.filter { isModelPath(it.path) && !SPECIAL_FILE.containsMatchIn(it.path) }
    return ok.filter { INT4.containsMatchIn(it.path) }.minByOrNull { it.size } ?: ok.minByOrNull { it.size }
}

/** Miles de millones de parámetros que indica el nombre (p. ej. "Qwen3.5-0.8B" → 0.8). */
fun paramsB(name: String): Double? =
    Regex("(\\d+(?:\\.\\d+)?)\\s*([bm])(?![a-z])", RegexOption.IGNORE_CASE).findAll(name)
        .map { it.groupValues[1].toDouble() / if (it.groupValues[2].equals("m", true)) 1000 else 1 }.lastOrNull()

/** Modelo descubierto en litert-community: capacidades, etiquetas y nivel deducidos del nombre y de sus pistas. */
fun discovered(repo: String, f: RemoteFile, downloads: Int, signals: String = ""): AiModel {
    val gb = f.size / 1e9
    val p = paramsB(repo) ?: (gb * 1.2)
    val n = repo.lowercase()
    val all = "$n $signals"
    val vision = Regex("image-text-to-text|any-to-any|multimodal|vision|-vl|vl-|ocr|smolvlm|llava|internvl|ovis|minicpm-v").containsMatchIn(all)
    val audio = Regex("any-to-any|speech|audio|asr|omni|whisper|parakeet").containsMatchIn(all)
    val transcribe = Regex("asr|speech-recognition|whisper|parakeet|transcribe").containsMatchIn(all)
    val thinking = Regex("think|reason|r1|vibethinker|polaris").containsMatchIn(n)
    val tags = buildList {
        if (vision) add(if ("ocr" in all) "📄 Lee documentos" else "📷 Ve fotos")
        if (audio) add(if (transcribe) "🎙️ Transcribe" else "🎙️ Oye audio")
        if (thinking) add("🧠 Razona")
        if ("coder" in n) add("💻 Programar")
        if (Regex("mt\\d|translat").containsMatchIn(n)) add("🌍 Traduce")
        if ("medgemma" in n) add("🩺 Salud")
        if (Regex("-jp|sarashina").containsMatchIn(n)) add("🇯🇵 Japonés")
        if (gb < 1) add("⚡ Rápido")
        if (isEmpty() || size == 1 && gb < 1) add("💬 Chat")
    }
    val caps = 1 + listOf(vision, audio, thinking).count { it }
    val model = AiModel(
        id = "lc-$repo", name = repo.removeSuffix("-LiteRT").removeSuffix("-litert-lm").replace('_', ' '),
        repo = "$ORG/$repo", file = f.path, bytes = f.size,
        minRamGb = gb * 1.6 + 1.2,
        tagline = when { vision && audio -> "Ve y oye: multimodal completo"; vision -> "Multimodal: entiende imágenes"; audio -> "Multimodal: entiende audio"; thinking -> "Piensa antes de responder"; else -> "Modelo de conversación" },
        vision = vision, audio = audio, thinking = thinking,
        tags = tags,
        downloads = downloads,
        tier = when { p < 1 -> 1; p < 2.5 -> 2; p < 5 -> 3; else -> 4 },
        sha256 = f.sha256,
    )
    return model.copy(about = model.useDescription())
}

private suspend fun http(url: String, method: String = "GET", body: String? = null): String? = withContext(Dispatchers.IO) {
    runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000; c.requestMethod = method
        if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
        try { if (c.responseCode in 200..299) c.inputStream.bufferedReader().readText() else null } finally { c.disconnect() }
    }.getOrNull()
}

suspend fun httpText(url: String) = http(url)

internal fun parsePublishedCatalog(body: String): List<AiModel>? {
    val models = runCatching { Json.decodeFromString<List<AiModel>>(body) }.getOrNull() ?: return null
    val filtered = models.filter { model ->
        if (model.id == IMAGE_MODEL.id) {
            model.copy(downloads = IMAGE_MODEL.downloads) == IMAGE_MODEL && (model.downloads ?: 0) > 0
        } else {
            val org = model.repo.substringBefore('/')
            val name = model.repo.substringAfter('/')
            val allowedOrigin = (model.host == HF && org == ORG && model.id == (MODELS.firstOrNull {
                it.repo == model.repo
            }?.id ?: "lc-$name")) ||
                (model.host == MSAI && org in TRUSTED_MS_ORGS && model.id == "ai-$org-$name")
            allowedOrigin && !model.local && model.repo.matches(Regex("[\\w.-]+/[\\w.-]+")) &&
                model.mirrors.all { it == MS || it == MSAI } &&
                model.canList(Double.POSITIVE_INFINITY, textRuntime = true, broken = false)
        }
    }.distinctBy { it.id }
    return filtered.takeIf { list -> list.any { it.id != IMAGE_MODEL.id } }
}

suspend fun refreshModelCatalog(): List<AiModel>? =
    httpText(PUBLISHED_CATALOG_URL)?.let(::parsePublishedCatalog) ?: discoverModels()

// ---------- seguridad: quién lo hizo y que el archivo sea el original ----------

/**
 * Familias de laboratorios conocidos. litert-community es abierta (cualquiera puede subir),
 * así que el nombre debe empezar por una de ellas y no ser un ajuste de terceros.
 */
private val TRUSTED_FAMILY = Regex(
    "^(gemma|gemma3|gemma-3|gemma-4|medgemma|translategemma|functiongemma|qwen|phi-|deepseek-r1-distill|granite|lfm|smollm|smolvlm|" +
        "ministral|mistral|nemotron|nvidia-nemotron|olmo|minicpm|internvl|llama|falcon)", RegexOption.IGNORE_CASE)
private val THIRD_PARTY = Regex("abliterat|uncensor|heretic|nsfw|merge|3d-coder|weight-space|cowork|demo|nepali|labs-dory|exp\\b|-exp", RegexOption.IGNORE_CASE)

fun trustedRepo(name: String) = TRUSTED_FAMILY.containsMatchIn(name) && !THIRD_PARTY.containsMatchIn(name)

suspend fun hfFiles(repo: String) = http("$HF/api/models/$repo/tree/main")?.let(::parseHfTree)
suspend fun msFiles(repo: String, host: String = MS) =
    http("$host/api/v1/models/$repo/repo/files?Revision=master&Recursive=true")?.let(::parseModelScopeFiles).orEmpty()

/** Espejos de ModelScope con copia idéntica: primero modelscope.ai y, si no la tiene, modelscope.cn. */
suspend fun verifiedMirrors(repo: String, f: RemoteFile) = listOf(MSAI, MS).filter { mirrorMatches(f, msFiles(repo, it)) }

/** Cuentas oficiales de fabricantes en modelscope.ai (nada de resubidas o ajustes de terceros). */
private val TRUSTED_MS_ORGS = setOf("OpenBMB", "Qwen", "google", "LiquidAI", "microsoft", "deepseek-ai", "ibm-granite",
    "HuggingFaceTB", "mistralai", "nvidia", "allenai", "OpenGVLab", "LLM-Research")

/** Busca en modelscope.ai modelos LiteRT-LM de fabricantes oficiales. */
suspend fun discoverModelScopeAi(): List<AiModel> = coroutineScope {
    val hits = listOf("litert", "litert-lm", "litertlm").flatMap { q ->
        val body = """{"PageSize":100,"PageNumber":1,"SortBy":"Default","Target":"","SingleCriterion":[],"Name":"$q"}"""
        http("$MSAI/api/v1/dolphin/models", "PUT", body)?.let(::parseModelScopeSearch).orEmpty()
    }.distinctBy { it.first + "/" + it.second.name }
        .filter { (org, r) -> r.downloads > 0 && org in TRUSTED_MS_ORGS &&
            !THIRD_PARTY.containsMatchIn(r.name) && !NOT_CHAT.containsMatchIn(r.name) && !NOT_CHAT_TASK.containsMatchIn(r.signals) }
    hits.map { (org, r) ->
        async {
            val repo = "$org/${r.name}"
            pickFile(msFiles(repo, MSAI))?.let { f ->
                discovered(r.name, f, r.downloads, r.signals).copy(id = "ai-$org-${r.name}", repo = repo, host = MSAI)
            }
        }
    }.awaitAll().filterNotNull()
}

/**
 * Recorre litert-community en Hugging Face y devuelve un modelo de chat por repo, de fabricantes de confianza.
 * Los curados de [MODELS] conservan su ficha con el tamaño y la huella actuales. null si no hay conexión.
 */
suspend fun discoverModels(): List<AiModel>? = coroutineScope {
    val repos = http("$HF/api/models?author=$ORG&limit=1000&full=true")?.let(::parseHfModels)?.takeIf { it.isNotEmpty() }
        ?: return@coroutineScope null
    val curated = MODELS.associateBy { it.repo }
    val gate = Semaphore(8)
    val images = async {
        val metadata = http("$HF/api/models/${IMAGE_MODEL.repo}")
        val count = runCatching {
            metadata?.let { Json.parseToJsonElement(it).jsonObject["downloads"]?.jsonPrimitive?.intOrNull }
        }.getOrNull()
        IMAGE_MODEL.copy(downloads = count ?: 0)
    }
    repos.distinctBy { it.name }
        .filter { r -> "$ORG/${r.name}" in curated || (r.downloads > 0 && trustedRepo(r.name) &&
            !NOT_CHAT.containsMatchIn(r.name) && !NOT_CHAT_TASK.containsMatchIn(r.signals)) }
        .map { r ->
            async {
                gate.withPermit {
                    val repo = "$ORG/${r.name}"
                    val c = curated[repo]?.copy(downloads = r.downloads)
                    val files = hfFiles(repo) ?: return@withPermit c
                    val f = (if (c != null) files.find { it.path == c.file } else pickFile(files)) ?: return@withPermit null
                    (c ?: discovered(r.name, f, r.downloads, r.signals)).copy(bytes = f.size, sha256 = f.sha256, mirrors = verifiedMirrors(repo, f))
                }
            }
        }.awaitAll().filterNotNull() + discoverModelScopeAi() + images.await()
}

/** Lo que el propio archivo dice que sabe hacer (se lee tras descargarlo). */
@kotlinx.serialization.Serializable
data class Caps(
    val chat: Boolean, val vision: Boolean, val audio: Boolean, val tools: Boolean, val thinking: Boolean,
    val minRuntime: String, val speculativeDecoding: Boolean = false,
)

fun probeCaps(path: String): Caps? = runCatching {
    com.google.ai.edge.litertlm.ModelInfo.from(path).use { info ->
        val inputs = info.inputModalities()
        val llm = info as? com.google.ai.edge.litertlm.LlmCapability
        Caps(info.modelType == com.google.ai.edge.litertlm.ModelType.LLM, inputs.vision, inputs.audio,
            llm?.supportsFunctionCalling() == true, llm?.supportsThinking() == true, info.minRuntimeVersion().orEmpty(),
            runCatching { llm?.hasSpeculativeDecodingSupport() == true }.getOrDefault(false))
    }
}.getOrNull()

/** Versión del motor incluida en la app. */
const val RUNTIME_VERSION = "0.20.1"

/** true si [needed] (p. ej. "0.21.0") no es mayor que [have]. Vacío o ilegible cuenta como compatible. */
fun runtimeOk(needed: String, have: String = RUNTIME_VERSION): Boolean {
    fun v(x: String) = x.trim().removePrefix("v").split(".", "-").map { it.toIntOrNull() ?: 0 }
    if (needed.isBlank()) return true
    val a = v(needed); val b = v(have)
    for (i in 0 until maxOf(a.size, b.size)) { val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }; if (d != 0) return d < 0 }
    return true
}
