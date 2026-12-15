package app.kylqex

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

@Serializable
enum class ReplyStage {
    PREPARE, INSTALLING, ANSWERING, DOWNLOAD_FAILED, MODEL_FAILED, RESPONSE_FAILED, ATTACHMENT_MISSING, INTERRUPTED
}

@Serializable
data class ReplyRequest(val stage: ReplyStage, val modelId: String? = null)

internal fun ReplyRequest.afterModelCheck(present: Boolean, usable: Boolean, compatible: Boolean, busy: Boolean): ReplyStage =
    when {
        stage != ReplyStage.INSTALLING -> stage
        !present -> ReplyStage.DOWNLOAD_FAILED
        !compatible -> ReplyStage.MODEL_FAILED
        usable -> ReplyStage.ANSWERING
        busy -> ReplyStage.INSTALLING
        else -> ReplyStage.DOWNLOAD_FAILED
    }

@Serializable
data class Msg(
    val user: Boolean,
    val text: String,
    /** Ruta de una foto adjunta (usuario) o de una imagen generada (Kylqex). */
    val image: String? = null,
    /** Petición o resultado de "crear imagen": no forma parte del contexto del modelo de texto. */
    val art: Boolean = false,
    /** Texto extraído de un documento adjunto (ruta privada); [text] es su nombre. */
    val doc: String? = null,
    /** Nota de voz o audio adjunto (WAV privado). */
    val audio: String? = null,
    /** Tarjetas de acción preparadas por el asistente (llamar, WhatsApp, calendario…). */
    val actions: List<PhoneAction> = emptyList(),
    val request: ReplyRequest? = null,
    val translationTarget: String? = null,
    val replyAssistantId: String? = null,
)

internal fun List<Msg>.lastQuestionIndex(): Int = indexOfLast { it.user && !it.art && it.doc == null }

@Serializable
data class Chat(val id: String, val assistantId: String, val title: String, val updated: Long, val messages: List<Msg>)

/** Todo se guarda en el almacenamiento privado de la app (cifrado en reposo por Android). */
class Store(ctx: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val chatDir = File(ctx.filesDir, "chats").apply { mkdirs() }
    private val assistantsFile = File(ctx.filesDir, "assistants.json")
    val prefs = ctx.getSharedPreferences("kylqex", Context.MODE_PRIVATE)

    fun chats(): List<Chat> = chatDir.listFiles { f -> f.extension == "json" }.orEmpty()
        .mapNotNull { runCatching { json.decodeFromString<Chat>(it.readText()) }.getOrNull() }
        .sortedByDescending { it.updated }

    fun save(chat: Chat) = writeAtomic(File(chatDir, "${chat.id}.json"), json.encodeToString(chat))

    fun delete(id: String): Boolean {
        val file = File(chatDir, "$id.json")
        return !file.exists() || file.delete()
    }

    fun customAssistants(): List<Assistant> =
        runCatching { json.decodeFromString<List<Assistant>>(assistantsFile.readText()) }.getOrDefault(emptyList())

    fun saveAssistants(list: List<Assistant>) = writeAtomic(assistantsFile, json.encodeToString(list))

    private val profilesFile = File(ctx.filesDir, "profiles.json")
    fun profiles(): List<Profile>? = runCatching { json.decodeFromString<List<Profile>>(profilesFile.readText()) }.getOrNull()
    fun saveProfiles(list: List<Profile>) = writeAtomic(profilesFile, json.encodeToString(list))

    fun workshop(): WorkshopState = runCatching {
        prefs.getString("workshop", null)?.let { json.decodeFromString<WorkshopState>(it) }
    }.getOrNull() ?: WorkshopState()

    fun saveWorkshop(state: WorkshopState) = prefs.edit().putString("workshop", json.encodeToString(state)).apply()

    private val catalogFile = File(ctx.filesDir, "catalog.json")
    /** Último catálogo descubierto en ModelScope (null si nunca se ha descargado). */
    fun catalog(): List<AiModel>? = runCatching { json.decodeFromString<List<AiModel>>(catalogFile.readText()) }.getOrNull()
    fun catalogAge() = System.currentTimeMillis() - catalogFile.lastModified()
    fun saveCatalog(list: List<AiModel>) = writeAtomic(catalogFile, json.encodeToString(list))

    // Los procesos de mantenimiento y la interfaz pueden guardar el catálogo al mismo tiempo.
    private fun writeAtomic(target: File, text: String) {
        val temp = File.createTempFile(target.name, ".tmp", target.parentFile)
        try {
            temp.writeText(text)
            if (!temp.renameTo(target)) throw IOException("Could not replace ${target.name}")
        } finally {
            temp.delete()
        }
    }
}

/** Descargas con el DownloadManager del sistema: reanuda, sigue con la app cerrada y muestra notificación. */
class Downloads(private val ctx: Context, private val prefs: android.content.SharedPreferences) {
    private val dm = ctx.getSystemService(DownloadManager::class.java)

    fun file(m: AiModel) = File(ctx.getExternalFilesDir("models"), m.file)

    fun registerLocal(m: AiModel, hash: String) {
        check(prefs.edit().putBoolean("ok_${m.id}", true).putBoolean("verified_${m.id}", true)
            .putLong("size_${m.id}", m.bytes).putString("sha_${m.id}", hash).commit())
    }
    /** Tamaño y huella de lo descargado: el catálogo puede cambiar cuando sale una versión nueva. */
    // Descargas de la 1.0 no guardaban el tamaño: si DownloadManager la dio por buena, vale el del archivo.
    fun installedSize(m: AiModel) = prefs.getLong("size_${m.id}", -1).takeIf { it > 0 }
        ?: if (prefs.getBoolean("ok_${m.id}", false)) file(m).length() else m.bytes
    fun installedSha(m: AiModel) = prefs.getString("sha_${m.id}", null)
    /** Hay una versión distinta en el servidor de la que tenemos descargada. */
    fun hasUpdate(m: AiModel) = isReady(m) && m.sha256.isNotEmpty() &&
        installedSha(m).let { if (it.isNullOrEmpty()) installedSize(m) != m.bytes else it != m.sha256 }
    // El sistema reserva el tamaño final al empezar: solo vale si DownloadManager confirmó el final.
    fun isReady(m: AiModel) = downloaded(m) && prefs.getBoolean("verified_${m.id}", false)
    /** DownloadManager terminó, pero aún no se ha comprobado la huella. */
    fun downloaded(m: AiModel) = prefs.getBoolean("ok_${m.id}", false) && file(m).length() == installedSize(m)

    /**
     * Calcula el SHA-256 del archivo y lo compara con el esperado: si no coincide, lo borra.
     * Las descargas de la 1.0 (sin huella guardada) venían del original y adoptan la suya.
     */
    fun verify(m: AiModel): Boolean {
        val got = runCatching { sha256(file(m)) }.getOrNull()
        val expected = installedSha(m)?.takeIf { it.isNotEmpty() }
        val ok = got != null && (expected == null || got.equals(expected, ignoreCase = true))
        if (ok) prefs.edit().putBoolean("verified_${m.id}", true).putString("sha_${m.id}", got).apply()
        else { file(m).delete(); prefs.edit().remove("ok_${m.id}").remove("verified_${m.id}").apply() }
        return ok
    }
    fun activeId(m: AiModel) = prefs.getLong("dl_${m.id}", -1L).takeIf { it >= 0 }

    /** Empieza por el original ([source] 0) y, si falla, sigue con los espejos verificados. */
    fun start(m: AiModel, source: Int = 0) {
        file(m).delete()
        prefs.edit().remove("ok_${m.id}").remove("verified_${m.id}").putLong("size_${m.id}", m.bytes)
            .putString("sha_${m.id}", m.sha256).putInt("src_${m.id}", source).apply()
        val req = DownloadManager.Request(Uri.parse((listOf(m.url) + m.mirrorUrls)[source]))
            .setTitle("Kylqex · ${m.name}")
            .setDescription(AppLanguage.localizedContext(ctx).getString(R.string.local_model_notification))
            .setDestinationInExternalFilesDir(ctx, "models", m.file)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        prefs.edit().putLong("dl_${m.id}", dm.enqueue(req)).apply()
    }

    // ---------- versión nueva de un modelo ya descargado ----------
    private fun updateFile(m: AiModel) = File(file(m).path + ".update")
    fun updating(m: AiModel) = prefs.contains("upd_${m.id}")

    /** Descarga la versión nueva al lado (solo con Wi-Fi): el modelo actual sigue funcionando mientras tanto. */
    fun startUpdate(m: AiModel) {
        updateFile(m).delete()
        val req = DownloadManager.Request(Uri.parse(m.url))
            .setTitle(AppLanguage.localizedContext(ctx).getString(R.string.model_update_notification, m.name))
            .setDestinationInExternalFilesDir(ctx, "models", updateFile(m).name).setAllowedOverMetered(false)
        prefs.edit().putLong("upd_${m.id}", dm.enqueue(req)).putString("updsha_${m.id}", m.sha256).putLong("updsize_${m.id}", m.bytes).apply()
    }

    /**
     * Si la descarga de la actualización terminó y su huella es la esperada, sustituye al archivo actual
     * (un renombrado atómico: quien tenga el viejo abierto sigue leyéndolo). true si se aplicó.
     */
    fun applyUpdate(m: AiModel): Boolean {
        val id = prefs.getLong("upd_${m.id}", -1).takeIf { it >= 0 } ?: return false
        val status = dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (c.moveToFirst()) c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else DownloadManager.STATUS_FAILED
        }
        if (status != DownloadManager.STATUS_SUCCESSFUL && status != DownloadManager.STATUS_FAILED) return false
        val f = updateFile(m)
        val sha = prefs.getString("updsha_${m.id}", "").orEmpty()
        val size = prefs.getLong("updsize_${m.id}", -1)
        val ok = status == DownloadManager.STATUS_SUCCESSFUL && f.length() == size && sha.isNotEmpty() &&
            runCatching { sha256(f) }.getOrNull().equals(sha, ignoreCase = true)
        val applied = ok && f.renameTo(file(m))
        if (applied)
            prefs.edit().putLong("size_${m.id}", size).putString("sha_${m.id}", sha).putBoolean("ok_${m.id}", true).putBoolean("verified_${m.id}", true).apply()
        else f.delete()
        prefs.edit().remove("upd_${m.id}").remove("updsha_${m.id}").remove("updsize_${m.id}").apply()
        return applied
    }

    fun cancel(m: AiModel) {
        val id = activeId(m) ?: return
        dm.remove(id)
        prefs.edit().remove("dl_${m.id}").remove("ok_${m.id}").remove("verified_${m.id}").apply()
        file(m).delete()
    }

    /** Progreso 0..1 de una descarga en curso, o null si ya no hay ninguna (terminada o fallida). */
    fun progress(m: AiModel): Float? {
        val id = activeId(m) ?: return null
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (!c.moveToFirst()) return null.also { prefs.edit().remove("dl_${m.id}").apply() }
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val next = prefs.getInt("src_${m.id}", 0) + 1
            if (status == DownloadManager.STATUS_SUCCESSFUL || status == DownloadManager.STATUS_FAILED) {
                val complete = status == DownloadManager.STATUS_SUCCESSFUL &&
                    validDownloadSize(file(m).length(), installedSize(m))
                prefs.edit().remove("dl_${m.id}").putBoolean("ok_${m.id}", complete).apply()
                if (!complete) {
                    dm.remove(id)
                    file(m).delete()
                    if (next <= m.mirrors.size && runCatching { start(m, next) }.isSuccess) return 0f
                }
                return null
            }
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            return (done.toFloat() / installedSize(m).coerceAtLeast(1)).coerceIn(0f, 1f)
        }
    }
}

internal fun validDownloadSize(actual: Long, expected: Long): Boolean = expected > 0 && actual == expected

fun sha256(f: File): String {
    val md = java.security.MessageDigest.getInstance("SHA-256")
    f.inputStream().buffered(1 shl 20).use { s -> val buf = ByteArray(1 shl 20); while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
    return md.digest().joinToString("") { "%02x".format(it) }
}
