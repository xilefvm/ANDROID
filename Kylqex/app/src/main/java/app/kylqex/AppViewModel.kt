package app.kylqex

import androidx.compose.foundation.text.input.TextFieldState
import androidx.core.content.edit
import android.app.ActivityManager
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.os.storage.StorageManager
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.random.Random

/** La app pinta Markdown sencillo, no LaTeX. */
const val STYLE_HINT = "\n\nEmpieza por la respuesta y amplía según lo que se pida. Usa párrafos, listas con números o letras y viñetas cuando ayuden. Evita anteponer > al texto. En tus explicaciones, escribe las fórmulas en texto normal (H₂O, 313 / 7 ≈ 44,71)."

const val TOOLS_HINT = "\n\nEres también el asistente del móvil. Usa las herramientas cuando el usuario pida: llamar a alguien, " +
    "enviar un WhatsApp, crear un evento o recordatorio, poner una alarma o un temporizador. Consulta la fecha actual antes de " +
    "crear eventos con fechas relativas (mañana, el lunes…) y usa la calculadora para cualquier cuenta. Las acciones no se " +
    "ejecutan solas: aparecen como tarjetas que el usuario toca para confirmar."

enum class Screen { CHAT, HISTORY, MORE, MODELS, ASSISTANTS, SKILLS, PROMPTS, SETTINGS }

private data class ConversationKey(
    val session: Long, val modelId: String, val hash: String?, val assistant: Assistant,
    val profile: Profile, val document: String?,
)

/** Tiempo máximo hasta la primera palabra antes de cambiar automáticamente a otro modelo instalado. */
private const val FIRST_TOKEN_LIMIT_MS = 45_000L

/** Cada cuánto se enseña más texto de la respuesta (ritmo de escritura). */
private const val REVEAL_TICK_MS = 40L

class AppViewModel(private val app: Application) : AndroidViewModel(app) {
    fun text(id: Int, vararg args: Any): String {
        val context = AppLanguage.localizedContext(app)
        return if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
    }
    private val store = Store(app)
    var themeMode by mutableStateOf(
        AppThemeMode.entries.firstOrNull { it.name == store.prefs.getString("theme_mode", null) } ?: AppThemeMode.SYSTEM
    ); private set

    fun selectTheme(mode: AppThemeMode) {
        themeMode = mode
        store.prefs.edit { putString("theme_mode", mode.name) }
    }

    private val downloads = Downloads(app, store.prefs)
    private val phoneTools = PhoneTools()
    private val llm = Llm(app.cacheDir.path, phoneTools, store.prefs)
    private val imageGen = ImageGen(app)
    val speech = Speech(app) { error = it }

    private val activityManager = app.getSystemService(ActivityManager::class.java)
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private fun internetAvailable(): Boolean = connectivity?.let { manager ->
        manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } == true
    var internet by mutableStateOf(internetAvailable()); private set
    val ramGb = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo).totalMem / 1e9
    val chip: String = if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL != Build.UNKNOWN) Build.SOC_MODEL else Build.HARDWARE
    private val primaryAbi = Build.SUPPORTED_ABIS.firstOrNull()
    private val arm64 = primaryAbi == "arm64-v8a"
    private val textRuntime = arm64 || primaryAbi == "x86_64"
    val freeGb get() = (app.getExternalFilesDir(null)?.usableSpace ?: 0L) / 1e9
    /** Stable Diffusion de MediaPipe solo trae binarios ARM64 + GPU y necesita RAM de gama media. */
    // ABI principal: los emuladores x86 listan arm64 como secundaria (traducción) pero sin GPU real para MediaPipe.
    private val artHardware = arm64 && activityManager.deviceConfigurationInfo.reqGlEsVersion >= 0x30001 &&
        fit(IMAGE_MODEL, ramGb) == Fit.SMOOTH
    val artSupported get() = artHardware && !broken(IMAGE_MODEL) &&
        (catalog.firstOrNull { it.id == IMAGE_MODEL.id }?.downloads ?: 0) > 0 &&
        (artInstalled || IMAGE_MODEL.id in progress || artInstalling || IMAGE_MODEL.id in verifying ||
            freeGb * 1e9 >= downloadSpace(IMAGE_MODEL))

    var screen by mutableStateOf(Screen.CHAT)
    var activeModelId by mutableStateOf(store.prefs.getString("model", null))
        private set
    val progress = mutableStateMapOf<String, Float>()
    val ready = mutableStateMapOf<String, Boolean>()
    var artInstalled by mutableStateOf(imageGen.installed); private set
    var artInstalling by mutableStateOf(false); private set

    var assistants by mutableStateOf(PRESETS + store.customAssistants()); private set
    private var workshop by mutableStateOf(store.workshop())
    var workshopPage by mutableStateOf(WorkshopPage.EDITOR)
    var skillEditorId by mutableStateOf<String?>(null)
        private set
    var skillEditorSeed by mutableStateOf("")
        private set
    var workshopRefinement by mutableStateOf<WorkshopRefinement?>(null)
        private set

    // ---------- perfiles ----------
    var profiles by mutableStateOf(store.profiles() ?: DEFAULT_PROFILES); private set
    var profile by mutableStateOf(profiles.find { it.id == store.prefs.getString("profile", "personal") } ?: profiles.first()); private set
    fun switchProfile(p: Profile) {
        val changed = p.id != profile.id
        profile = p; store.prefs.edit { putString("profile", p.id) }
        conversationFor = null // el nuevo perfil se aplica desde el siguiente mensaje
        if (changed) clearUnavailableSkill()
    }
    fun saveProfile(p: Profile) {
        profiles = profiles.map { if (it.id == p.id) p else it }; store.saveProfiles(profiles)
        if (profile.id == p.id) switchProfile(p)
    }
    var chats by mutableStateOf(store.chats()); private set

    var chat by mutableStateOf<Chat?>(null); private set
    var chatSaveFailed by mutableStateOf(false); private set
    private val unsavedChatIds = mutableSetOf<String>()
    val messages = mutableStateListOf<Msg>()
    val pendingQuestion get() = messages.getOrNull(messages.lastQuestionIndex())?.takeIf { it.request != null }
    val replyRequest get() = pendingQuestion?.request
    val showReplyControls get() = replyRequest?.stage?.let { it != ReplyStage.ANSWERING } == true
    var streaming by mutableStateOf<String?>(null); private set
    var respondingAssistantId by mutableStateOf<String?>(null); private set
    var status by mutableStateOf<String?>(null); private set
    var error by mutableStateOf<String?>(
        if (store.quarantined > 0) AppLanguage.localizedContext(app).resources.getQuantityString(R.plurals.chats_damaged, store.quarantined, store.quarantined) else null,
    )
    var generating by mutableStateOf(false); private set

    /** Estado del campo de texto de entrada: el chat lo edita directamente. */
    val draftField = TextFieldState()

    /** Texto de la caja de entrada (las skills y el taller lo rellenan). */
    var draft: String
        get() = draftField.text.toString()
        set(value) = draftField.edit { replace(0, length, value) }
    var translationTarget by mutableStateOf(store.prefs.getString("translation_target", "").orEmpty())
        private set
    val translatorMode get() = currentAssistant.id == "translator" || currentAssistant.id == "skill-translate"

    fun changeTranslationTarget(value: String) {
        translationTarget = value.filterNot(Char::isISOControl).take(80)
        store.prefs.edit { putString("translation_target", translationTarget) }
    }
    /** Una skill de foto pide abrir el selector. */
    var pendingPhotoPick by mutableStateOf(false)
    /** Una skill de documento pide abrir el selector de archivos. */
    var pendingDocPick by mutableStateOf(false)
    /** Una skill de audio pide empezar a grabar (la UI pide antes el permiso de micrófono). */
    var pendingRecord by mutableStateOf(false)

    /** Foto adjunta pendiente de enviar. */
    var attachment by mutableStateOf<String?>(null); private set
    var readingAttachment by mutableStateOf(false); private set
    /** Nota de voz o audio pendiente de enviar (WAV). */
    var audioAttachment by mutableStateOf<String?>(null); private set
    /** Si está activo, enviar crea una imagen en lugar de responder con texto. */
    var artMode by mutableStateOf(false)

    private var assistant = PRESETS.first()
    private var loadedModelHash: String? = null
    private val enginePreparation = Mutex()
    private var preload: Job? = null
    private var preloadKey: ConversationKey? = null
    val currentAssistant get() = assistant
    val chatSessionId get() = chatSession
    private var conversationFor: ConversationKey? = null
    private var generation: Job? = null
    private var chatSession = 0L
    private var painting = false

    /** Catálogo vivo de ModelScope (o el integrado hasta la primera descarga). */
    var catalog by mutableStateOf(store.catalog() ?: MODELS); private set
    private val textModels get() = catalog.filter { it.id != IMAGE_MODEL.id }
    val recommended get() = recommend(ramGb, eligibleModels)
    var refreshingCatalog by mutableStateOf(false); private set
    private var catalogUnavailable by mutableStateOf(false)

    // ---------- mantenimiento ----------
    private val updater = AppUpdater(app)
    /** Hay una versión nueva de Kylqex descargada: se ofrece instalarla. */
    var appUpdateReady by mutableStateOf(false); private set
    fun installAppUpdate() = runCatching { updater.install() }.onFailure { error = text(R.string.update_install_failed) }
    fun updateModel(m: AiModel) {
        if (downloads.updating(m)) return
        error = if (runCatching { downloads.startUpdate(m) }.isSuccess) text(R.string.model_updating, m.name)
            else text(R.string.download_failed, m.name)
    }
    fun cleanNow() = viewModelScope.launch {
        val freed = withContext(Dispatchers.IO) { cleanup(app) }
        conversationFor = null
        error = text(R.string.cleanup_freed, freed / 1e6)
    }
    val lastCleanup get() = store.prefs.getLong("cleaned_at", 0)
    fun checkAppUpdate() = viewModelScope.launch { updater.check(); appUpdateReady = updater.ready; if (!appUpdateReady) error = text(R.string.up_to_date) }
    val updates = mutableStateMapOf<String, Boolean>()

    val activeModel get() = textModels.find { it.id == activeModelId && usable(it) }

    private val probing = androidx.compose.runtime.mutableStateSetOf<String>()
    private val probedHashes = mutableMapOf<String, String>()
    private val speculativeHashes = mutableMapOf<String, String>()

    fun checkingModel(id: String) = id in verifying || id in probing

    /** Usa las capacidades de la versión instalada para decidir qué tareas puede ejecutar. */
    private fun probe(m: AiModel, hash: String) = viewModelScope.launch {
        try {
            val c = withContext(Dispatchers.IO) { probeCaps(downloads.file(m).path) }
            if (downloads.installedSha(m) != hash || !downloads.isReady(m)) return@launch
            probedHashes[m.id] = hash
            if (c?.speculativeDecoding == true) speculativeHashes[m.id] = hash
            else speculativeHashes.remove(m.id)
            val current = textModels.find { it.id == m.id } ?: return@launch
            if (c == null || !c.chat || !runtimeOk(c.minRuntime)) {
                markBroken(current)
                error = text(when {
                    c == null -> R.string.model_broken
                    !c.chat -> R.string.not_chat_model
                    else -> R.string.runtime_too_old
                }, current.name)
            } else {
                val testedTools = MODELS.any { it.id == m.id && it.tools && it.sha256 == hash }
                val fixed = current.copy(vision = c.vision, audio = c.audio, tools = testedTools || c.tools,
                    thinking = current.thinking || c.thinking)
                if (fixed != current) { catalog = catalog.map { if (it.id == fixed.id) fixed else it }; store.saveCatalog(catalog) }
            }
        } finally {
            probing.remove(m.id)
            if (isActive) {
                refreshModels()
                if (activeModelId == m.id && m.id !in probing) clearUnavailableSkill()
            }
        }
    }

    /** Modelos cuya huella se está comprobando tras la descarga. */
    val verifying = androidx.compose.runtime.mutableStateSetOf<String>()

    private fun verify(m: AiModel) = viewModelScope.launch {
        val ok = withContext(Dispatchers.IO) { downloads.verify(m) }
        verifying.remove(m.id)
        if (!ok) error = text(R.string.verify_failed, m.name)
        refreshModels()
    }

    /** Modelos que no cargan, por huella del archivo: una versión nueva vuelve a intentarse. */
    private val failed = mutableStateMapOf<String, String>()

    private fun broken(m: AiModel): Boolean {
        val hash = downloads.installedSha(m) ?: return false
        return failed[m.id] == hash || store.prefs.getString("broken_sha_${m.id}", null) == hash
    }

    private fun markBroken(m: AiModel) {
        val hash = downloads.installedSha(m) ?: return
        failed[m.id] = hash
        store.prefs.edit { putString("broken_sha_${m.id}", hash) }
    }

    private fun clearBroken(m: AiModel) {
        failed.remove(m.id)
        store.prefs.edit { remove("broken_sha_${m.id}") }
    }

    private fun usable(m: AiModel): Boolean {
        val hash = downloads.installedSha(m)
        return ready[m.id] == true && m.id !in probing && hash != null && probedHashes[m.id] == hash &&
            m.fitsHardware(ramGb, textRuntime) && !broken(m)
    }

    val visibleSkills get() = skillsFor(activeModel, profile.id == "work", artInstalled && artSupported, workshop.skills)

    fun assistantFor(id: String) = assistants.find { it.id == id }
        ?: workshop.skills.find { "skill-" + it.id == id }?.asAssistant()
        ?: SKILLS.find { "skill-" + it.id == id }?.asAssistant()

    private val compatibleModels get() = textModels.filter { it.canList(ramGb, textRuntime, broken(it)) }

    private val eligibleModels get(): List<AiModel> {
        val availableBytes = freeGb * 1e9
        return compatibleModels.filter { m ->
            ready[m.id] == true || m.id in progress || m.id in verifying || availableBytes >= downloadSpace(m)
        }
    }

    fun modelAvailability(question: Msg? = null): String? {
        val candidates = compatibleModels.filter { question == null || it.supports(question) }
        val space = freeGb * 1e9
        return when {
            refreshingCatalog -> text(R.string.loading_catalog)
            candidates.isNotEmpty() && candidates.none { it.id in progress || space >= downloadSpace(it) } ->
                text(R.string.chat_need_space, candidates.minOf(::downloadSpace).let(::downloadSize))
            !internet -> text(R.string.chat_no_connection)
            catalogUnavailable && candidates.isEmpty() -> text(R.string.chat_catalog_unavailable)
            candidates.isEmpty() -> text(when {
                question?.image != null -> R.string.chat_no_photo_model
                question?.audio != null -> R.string.chat_no_audio_model
                else -> R.string.chat_no_model
            })
            else -> null
        }
    }

    val visibleModels get() = (installedModels + eligibleModels).distinctBy { it.id }.sortedWith(
        compareByDescending<AiModel> { it.id == activeModelId }
            .thenByDescending { ready[it.id] == true || progress.containsKey(it.id) || it.id in verifying }
            .thenByDescending { it.curated }.thenByDescending { it.downloads }.thenBy { it.bytes }
    )

    val installedModels get() = textModels.filter(::usable).sortedByDescending { it.id == activeModelId }

    val hiddenDownloads get(): List<AiModel> {
        val visibleIds = (visibleModels + installedModels).mapTo(mutableSetOf()) { it.id }
        return textModels.filter { it.id !in visibleIds && (ready[it.id] == true || progress.containsKey(it.id)) }
    }

    /** Descarga el catálogo de ModelScope si tiene más de una semana (o si se pide). */
    fun refreshCatalog(force: Boolean = false) {
        internet = internetAvailable()
        if (!internet) return
        if (refreshingCatalog || (!force && catalog.any { it.downloads != null } && store.catalogAge() < 7 * 86_400_000L)) return
        refreshingCatalog = true
        viewModelScope.launch {
            try {
                val found = refreshModelCatalog()
                catalogUnavailable = found.isNullOrEmpty()
                if (found.isNullOrEmpty()) {
                    if (force) error = text(R.string.catalog_failed)
                } else {
                    val kept = textModels.filter { m ->
                        (downloads.downloaded(m) || downloads.activeId(m) != null) && found.none { it.id == m.id }
                    }
                    val existing = textModels.associateBy { it.id }
                    catalog = found.map { model ->
                        val installed = existing[model.id]
                        val hash = downloads.installedSha(model)
                        if (installed != null && hash != null && probedHashes[model.id] == hash) {
                            model.copy(vision = installed.vision, audio = installed.audio, tools = installed.tools, thinking = installed.thinking)
                        } else model
                    } + kept.map { it.copy(downloads = 0) }
                    store.saveCatalog(catalog)
                    refreshModels()
                }
            } finally { refreshingCatalog = false }
        }
    }

    init {
        refreshModels()
        refreshCatalog()
        scheduleMaintenance(app)
        viewModelScope.launch {
            while (isActive) {
                val wasOnline = internet
                internet = internetAvailable()
                if (!wasOnline && internet) refreshCatalog()
                val pending = textModels.filter(downloads::updating)
                val applied = withContext(Dispatchers.IO) { pending.filter(downloads::applyUpdate) }
                if (applied.isNotEmpty()) {
                    refreshModels()
                    error = text(R.string.updated_models, applied.joinToString { it.name })
                }
                delay(2_000)
            }
        }
        viewModelScope.launch {
            while (isActive) {
                (textModels + IMAGE_MODEL).forEach { m ->
                    val p = downloads.progress(m)
                    if (p != null) progress[m.id] = p
                    else if (progress.remove(m.id) != null && !downloads.downloaded(m))
                        error = text(R.string.download_failed, m.name)
                }
                (textModels + IMAGE_MODEL).forEach { m -> if (downloads.downloaded(m) && !downloads.isReady(m) && verifying.add(m.id)) verify(m) }
                refreshModels()
                appUpdateReady = updater.ready
                if (artHardware && !artInstalled && !artInstalling && downloads.isReady(IMAGE_MODEL)) installArt()
                delay(700)
            }
        }
    }

    private fun refreshModels() {
        textModels.forEach {
            ready[it.id] = downloads.isReady(it) && !progress.containsKey(it.id); updates[it.id] = downloads.hasUpdate(it)
            val hash = downloads.installedSha(it)
            if (ready[it.id] == true && hash != null && probedHashes[it.id] != hash &&
                it.fitsHardware(ramGb, textRuntime) && !broken(it) && probing.add(it.id)) probe(it, hash)
        }
        if (activeModel == null && activeModelId !in probing) recommend(ramGb, textModels.filter(::usable))?.let(::selectModel)
        continueQueuedReply()
    }

    // ---------- modelos ----------
    val galleryInstalled: Boolean
        get() = try {
            app.packageManager.getApplicationInfo("com.google.ai.edge.gallery", 0).enabled
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

    internal var localModelFiles by mutableStateOf<List<LocalModelFile>>(emptyList()); private set
    var workingWithLocalModels by mutableStateOf(false); private set

    fun clearLocalModelFiles() { localModelFiles = emptyList() }

    fun findSharedLocalModelFiles() = withLocalModels {
        if (Build.VERSION.SDK_INT < 30 || !Environment.isExternalStorageManager()) return@withLocalModels
        localModelFiles = withContext(Dispatchers.IO) {
            app.getSystemService(StorageManager::class.java).findSharedLocalModels()
        }
        if (localModelFiles.isEmpty()) error = text(R.string.local_models_empty)
    }

    fun findLocalModelFiles(uri: Uri, folder: Boolean) = withLocalModels {
        localModelFiles = withContext(Dispatchers.IO) {
            val resolver = app.contentResolver
            if (folder) resolver.findLocalModels(uri) else listOfNotNull(resolver.localModelFile(uri))
        }
        if (localModelFiles.isEmpty()) error = text(R.string.local_models_empty)
    }

    internal fun importLocalModel(source: LocalModelFile) = withLocalModels {
        clearLocalModelFiles()
        val directory = checkNotNull(app.getExternalFilesDir("models"))
        val staging = File(directory, "import-${UUID.randomUUID()}.litertlm")
        try {
            if (!textRuntime) {
                error = text(R.string.local_model_incompatible, source.name)
                return@withLocalModels
            }
            val (caps, hash) = withContext(Dispatchers.IO) {
                check(source.size == null || source.size <= directory.usableSpace)
                checkNotNull(app.contentResolver.openInputStream(source.uri)).use { input ->
                    staging.outputStream().buffered().use { output ->
                        val buffer = ByteArray(1024 * 1024)
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                        }
                    }
                }
                check(staging.length() > 0 && (source.size == null || source.size <= 0 || source.size == staging.length()))
                val info = probeCaps(staging.path)
                info to if (info?.chat == true && runtimeOk(info.minRuntime)) sha256(staging) else null
            }
            if (caps == null || hash == null) {
                error = text(R.string.local_model_incompatible, source.name)
                return@withLocalModels
            }
            val existing = textModels.firstOrNull { downloads.isReady(it) && downloads.installedSha(it) == hash }
            if (existing != null) {
                error = text(R.string.local_model_exists, existing.name)
                return@withLocalModels
            }
            val known = (MODELS + textModels).firstOrNull { it.sha256.equals(hash, ignoreCase = true) }
            val id = "local-${UUID.randomUUID()}"
            val model = AiModel(id, known?.name ?: source.name.dropLast(".litertlm".length), "", "$id.litertlm",
                staging.length(), known?.minRamGb ?: 0.0, "",
                vision = caps.vision, audio = caps.audio, tools = caps.tools, thinking = caps.thinking,
                tier = known?.tier ?: 1)
            if (!model.fitsHardware(ramGb, textRuntime)) {
                error = text(R.string.local_model_incompatible, source.name)
                return@withLocalModels
            }
            val updated = catalog + model
            check(staging.renameTo(downloads.file(model)))
            try {
                downloads.registerLocal(model, hash)
                store.saveCatalog(updated)
            } catch (e: Exception) {
                downloads.file(model).delete()
                throw e
            }
            catalog = updated
            probedHashes[id] = hash
            if (caps.speculativeDecoding) speculativeHashes[id] = hash
            refreshModels()
            error = text(R.string.local_model_imported, model.name)
        } finally {
            staging.delete()
        }
    }

    private fun withLocalModels(action: suspend () -> Unit) {
        if (workingWithLocalModels) return
        workingWithLocalModels = true
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = text(R.string.local_model_failed)
            } finally {
                workingWithLocalModels = false
            }
        }
    }

    private fun downloadSpace(m: AiModel) = m.bytes * (if (m.id == IMAGE_MODEL.id) 2 else 1) + 300_000_000

    fun download(m: AiModel): Boolean {
        if (downloads.activeId(m) != null || downloads.downloaded(m) || m.id in verifying || m.id in probing) return true
        if (m.local || downloads.isReady(m) ||
            (m.id == IMAGE_MODEL.id && !artSupported || m.id != IMAGE_MODEL.id && m !in compatibleModels)) return false
        val need = downloadSpace(m)
        val free = app.getExternalFilesDir(null)?.usableSpace ?: 0
        if (free < need) {
            error = text(R.string.space_needed, need / 1e9, m.name, free / 1e9)
            return false
        }
        return try {
            downloads.start(m)
            progress[m.id] = 0f
            true
        } catch (_: Exception) {
            error = text(R.string.download_failed, m.name)
            false
        }
    }
    fun cancelDownload(m: AiModel) {
        if (downloads.activeId(m) != null) downloads.cancel(m)
        progress.remove(m.id)
        if (replyRequest == ReplyRequest(ReplyStage.INSTALLING, m.id)) updateRequest(ReplyStage.INTERRUPTED)
    }
    fun deleteModel(m: AiModel) {
        if (llm.loadedPath == downloads.file(m).path) return run { error = text(R.string.delete_active) }
        downloads.file(m).delete(); ready[m.id] = false
        probedHashes.remove(m.id)
        speculativeHashes.remove(m.id)
        if (m.local) {
            catalog = catalog.filterNot { it.id == m.id }
            store.saveCatalog(catalog)
        }
        store.prefs.edit { remove("ok_${m.id}"); remove("verified_${m.id}"); remove("size_${m.id}"); remove("sha_${m.id}") }
        if (activeModelId == m.id) { activeModelId = null; refreshModels() }
    }
    fun selectModel(m: AiModel) {
        if (!usable(m)) return
        val changed = m.id != activeModelId
        activeModelId = m.id
        store.prefs.edit { putString("model", m.id) }
        conversationFor = null
        if (changed) clearUnavailableSkill()
    }

    private fun installArt() {
        artInstalling = true
        viewModelScope.launch {
            try { imageGen.install(downloads.file(IMAGE_MODEL)); artInstalled = true }
            catch (e: Throwable) { error = text(R.string.art_install_failed, e.message.orEmpty()); downloads.file(IMAGE_MODEL).delete() }
            finally { artInstalling = false }
        }
    }

    fun deleteArt() {
        if (painting) return
        viewModelScope.launch { imageGen.delete(); artInstalled = false; artMode = false }
    }

    // ---------- asistentes ----------
    fun addAssistant(emoji: String, name: String, prompt: String) {
        val a = Assistant(UUID.randomUUID().toString(), emoji.ifBlank { "🤖" }, name.trim(), prompt.trim(), custom = true)
        assistants = assistants + a
        store.saveAssistants(assistants.filter { it.custom })
    }
    fun deleteAssistant(a: Assistant) {
        assistants = assistants - a
        store.saveAssistants(assistants.filter { it.custom })
    }

    // ---------- adjuntos y voz ----------
    fun attach(uri: Uri) = viewModelScope.launch {
        val session = chatSession
        readingAttachment = true
        try {
            val path = withContext(Dispatchers.IO) { importImage(app, uri) }
            if (session == chatSession) {
                removeAttachment()
                attachment = path
                artMode = false
            } else File(path).delete()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (session == chatSession) error = text(R.string.image_open_failed)
        } finally {
            if (session == chatSession) readingAttachment = false
        }
    }
    fun removeAttachment() { attachment?.let { File(it).delete() }; attachment = null }
    fun removeAudio() { audioAttachment?.let { File(it).delete() }; audioAttachment = null }

    // ---------- notas de voz para modelos que oyen ----------
    val recorder = VoiceRecorder()
    fun toggleRecording() {
        if (recorder.recording) audioAttachment = recorder.stop()
        else { removeAudio(); artMode = false; recorder.start(File(app.filesDir, "audio").apply { mkdirs() }) }
    }

    // ---------- tarjetas de acción ----------
    fun runCard(a: PhoneAction) { runAction(AppLanguage.localizedContext(app), a)?.let { error = it } }

    fun dictate(onText: (String) -> Unit) = speech.toggleListen(onText, onError = { error = it })

    fun saveImage(path: String) {
        error = text(if (saveToGallery(app, path)) R.string.image_saved else R.string.save_failed)
    }

    // ---------- chats ----------
    private fun leaveChat() {
        if (replyRequest?.stage == ReplyStage.ANSWERING) updateRequest(ReplyStage.INTERRUPTED)
        chatSession++
        stopVoice()
        status = null; streaming = null
        attachment = null; audioAttachment = null
        readingAttachment = false
        pendingPhotoPick = false; pendingDocPick = false; pendingRecord = false
        store.prefs.edit { remove("pending_chat") }
    }

    fun newChat(a: Assistant = assistant) {
        leaveChat()
        assistant = a; chat = null; messages.clear(); conversationFor = null; draft = ""; artMode = false
        chatSaveFailed = false
        screen = Screen.CHAT
    }

    fun openChat(c: Chat) {
        leaveChat()
        chatSaveFailed = c.id in unsavedChatIds
        assistant = assistantFor(c.assistantId) ?: PRESETS.first()
        clearUnavailableSkill()
        chat = c; messages.clear()
        messages.addAll(c.messages.map { m -> if (m.user || m.art) m else m.copy(text = cleanGeneratedText(m.text)) })
        conversationFor = null; draft = ""; artMode = false
        screen = Screen.CHAT
        if (replyRequest?.stage == ReplyStage.ANSWERING) updateRequest(ReplyStage.INTERRUPTED)
        else rememberPendingChat()
    }

    fun deleteChat(c: Chat) {
        val files = (chat?.takeIf { it.id == c.id } ?: c).messages
            .flatMap { listOfNotNull(it.image, it.doc, it.audio) }.distinct()
        if (chat?.id == c.id) newChat()
        if (runCatching { store.delete(c.id) }.getOrDefault(false)) {
            unsavedChatIds.remove(c.id)
            files.forEach { File(it).delete() }
            chats = chats.filterNot { it.id == c.id }
        } else error = text(R.string.chat_delete_failed)
    }

    fun send(text: String) {
        if (text.isBlank() || generating || pendingQuestion != null || readingAttachment) return
        speech.stopSpeaking()
        if (artMode) return paint(text.trim())
        val target = translationTarget.trim().takeIf { translatorMode && it.isNotBlank() }
        if (translatorMode && target == null) return
        val question = Msg(true, text.trim(), attachment, audio = audioAttachment, translationTarget = target)
        val model = installedFor(question) ?: return
        messages += question.copy(request = ReplyRequest(ReplyStage.PREPARE))
        attachment = null; audioAttachment = null
        persist(chat?.id ?: UUID.randomUUID().toString())
        answerPending(model)
    }

    val canCompose get() = activeModel != null || artMode && artInstalled
    val draftCanSend get() = if (artMode) artInstalled else installedFor(Msg(true, "", attachment, audio = audioAttachment)) != null
    val draftSetupModel get() = setupModel(Msg(true, "", attachment, audio = audioAttachment))

    fun draftModelAvailability() = modelAvailability(Msg(true, "", attachment, audio = audioAttachment))

    fun downloadSize(bytes: Long): String {
        val useGb = bytes >= 1_000_000_000
        val locale = AppLanguage.current(app).locale
        val size = if (useGb) "%.1f".format(locale, bytes / 1e9) else "%.0f".format(locale, bytes / 1e6)
        return text(if (useGb) R.string.download_size_gb else R.string.download_size_mb, size)
    }

    private fun installedFor(question: Msg): AiModel? =
        selectReadyChatModel(question, activeModel, ramGb) { installedModels }

    val queuedModel get() = textModels.find { it.id == replyRequest?.modelId }
    val canAnswerPending get() = pendingQuestion?.let { installedFor(it) != null } == true
    val chatSetupModel get() = pendingQuestion?.let(::setupModel)

    private fun setupModel(question: Msg): AiModel? =
        eligibleModels.filter { it.supports(question) }.let { models ->
            recommend(ramGb, models.filter { it.id in progress || checkingModel(it.id) }) ?: recommend(ramGb, models)
        }

    private fun updateRequest(stage: ReplyStage, modelId: String? = replyRequest?.modelId) {
        val i = messages.lastQuestionIndex()
        if (i < 0 || messages[i].request == null) return
        messages[i] = messages[i].copy(request = ReplyRequest(stage, modelId))
        chat?.id?.let(::persist)
    }

    fun preparePendingReply(model: AiModel) {
        val question = pendingQuestion ?: return
        if (!showReplyControls || replyRequest?.stage == ReplyStage.INSTALLING || generating) return
        installedFor(question)?.let { answerPending(it); return }
        if (!model.supports(question)) return
        val alreadyPreparing = downloads.activeId(model) != null || checkingModel(model.id) || downloads.downloaded(model)
        if (alreadyPreparing || internetAvailable() && download(model)) {
            updateRequest(ReplyStage.INSTALLING, model.id)
            continueQueuedReply()
        } else {
            internet = internetAvailable()
            updateRequest(ReplyStage.DOWNLOAD_FAILED, model.id)
        }
    }

    fun stopPreparingReply() {
        if (replyRequest?.stage != ReplyStage.INSTALLING) return
        queuedModel?.let(::cancelDownload)
        if (replyRequest?.stage == ReplyStage.INSTALLING) updateRequest(ReplyStage.INTERRUPTED)
    }

    private fun continueQueuedReply() {
        val request = replyRequest ?: return
        if (generating || request.stage != ReplyStage.INSTALLING) return
        val question = pendingQuestion ?: return
        val model = queuedModel
        val usable = model?.let(::usable) == true
        val next = request.afterModelCheck(
            present = model != null,
            usable = usable,
            compatible = model != null && !broken(model) && model.fitsHardware(ramGb, textRuntime) &&
                (!usable || model.supports(question)),
            busy = model != null && (model.id in progress || checkingModel(model.id) ||
                downloads.activeId(model) != null || downloads.downloaded(model)),
        )
        when (next) {
            ReplyStage.INSTALLING -> Unit
            ReplyStage.ANSWERING -> model?.let(::answerPending)
            else -> updateRequest(next)
        }
    }

    fun editPendingReply() {
        if (!showReplyControls || generating) return
        val question = pendingQuestion ?: return
        val i = messages.lastQuestionIndex()
        removeAttachment()
        removeAudio()
        attachment = question.image?.takeIf { File(it).isFile }
        audioAttachment = question.audio?.takeIf { File(it).isFile }
        draft = question.text
        removeAnswerAfter(i)
        messages.removeAt(i)
        conversationFor = null
        chat?.id?.let(::persist)
    }

    /**
     * Responde a la pregunta pendiente con [model]. Si falla o tarda demasiado en empezar, prueba con otro modelo
     * instalado ([fallbackModel]); [tried] son los ya probados y [switchedFrom] el que se ha sustituido.
     */
    private fun answerPending(model: AiModel, tried: Set<String> = emptySet(), switchedFrom: AiModel? = null) {
        if (generating) return
        val question = pendingQuestion ?: return
        if (!usable(model) || !model.supports(question)) return
        val id = chat?.id ?: return
        val index = messages.lastQuestionIndex()
        // Un cambio automático no cambia el modelo por defecto del usuario.
        if (switchedFrom == null && activeModelId != model.id) selectModel(model)
        val modelHash = downloads.installedSha(model)
        val image = question.image?.takeIf { File(it).isFile }
        val audio = question.audio?.takeIf { File(it).isFile }
        if (image != question.image || audio != question.audio) {
            updateRequest(ReplyStage.ATTACHMENT_MISSING)
            return
        }
        val translation = if (image == null && audio == null) {
            question.translationTarget?.let { translationTo(it, question.text) } ?: parseTranslationRequest(question.text)
        } else null
        val selected = assistant
        val directRoute = if (selected.id == "general") {
            if (translation != null) "translator" else routeFromGeneral(question.text)
        } else null
        var responder = PRESETS.firstOrNull { it.id == directRoute } ?: selected
        val doc = if (translation == null) messages.subList(0, index).lastOrNull { it.doc != null } else null
        phoneTools.drain()
        val session = chatSession
        generating = true
        respondingAssistantId = responder.id
        updateRequest(ReplyStage.ANSWERING, model.id)
        status = switchedFrom?.let { text(R.string.switching_model, model.name, it.name) } ?: text(R.string.chat_opening)
        generation = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val out = StringBuilder()
            val began = SystemClock.elapsedRealtime()
            val warm = llm.loadedPath == downloads.file(model).path && loadedModelHash == modelHash
            var failure: ReplyStage? = null
            var engineReady = false
            var firstChunkAt: Long? = null
            var slow = false
            var watchdog: Job? = null
            var reveal: Job? = null
            val documentPrompt = doc?.let { document ->
                async(Dispatchers.IO) {
                    runCatching { docPrompt(document.text, retrieve(question.text, docChunks(document.doc!!)), question.text) }
                }
            }
            try {
                // Clasificar cuesta una carga extra del modelo: solo se hace en la primera respuesta del chat.
                val earlierReplier = messages.subList(0, index).lastOrNull { !it.user && it.replyAssistantId != null }?.replyAssistantId
                val general = selected.id == "general" && directRoute == null
                if (general && earlierReplier != null) {
                    responder = PRESETS.firstOrNull { it.id == earlierReplier } ?: selected
                    respondingAssistantId = responder.id
                } else if (general && image == null && audio == null && doc == null &&
                    (question.text.length >= 16 || question.text.any { it.isLetter() && Character.UnicodeScript.of(it.code) != Character.UnicodeScript.LATIN })) {
                    val inferred = inferAssistant(model, modelHash, question.text)
                    responder = PRESETS.firstOrNull { it.id == inferred } ?: selected
                    respondingAssistantId = responder.id
                }
                val key = conversationKey(model, modelHash, doc?.doc).copy(assistant = responder)
                val loadedAt = if (translation == null) prepareConversation(model, key, index)
                    else prepareTranslation(model, modelHash)
                engineReady = true
                status = when {
                    image != null -> text(R.string.looking_at_photo)
                    audio != null -> text(R.string.listening_audio)
                    doc != null -> text(R.string.searching_doc, doc.text)
                    else -> text(R.string.chat_writing)
                }
                val prompt = translation?.modelPrompt() ?: documentPrompt?.await()?.getOrThrow() ?: question.text
                val requestAt = SystemClock.elapsedRealtime()
                streaming = ""
                var firstVisible = true
                // Si el modelo no empieza a escribir a tiempo, se corta y el router prueba otro.
                watchdog = launch {
                    delay(FIRST_TOKEN_LIMIT_MS)
                    if (firstChunkAt == null) {
                        slow = true
                        try { llm.stop() } catch (_: Exception) { /* el flujo termina igualmente */ }
                    }
                }
                val response = if (translation == null) llm.send(prompt, image, audio) else translateParts(translation)
                // El texto se muestra a ritmo constante: en cada tick se enseña una parte de lo recibido.
                // Así no llega en bloques ni se limpia todo el texto a cada fragmento.
                var shown = 0
                reveal = launch {
                    while (true) {
                        delay(REVEAL_TICK_MS)
                        val end = revealEnd(shown, out)
                        if (end == shown) continue
                        shown = end
                        val now = SystemClock.elapsedRealtime()
                        val cleaned = cleanGeneratedText(out.substring(0, shown), streaming = true)
                        val reply = translation?.normalizeOutput(cleaned) ?: cleaned
                        if (reply.isNotBlank()) {
                            if (firstVisible) {
                                firstVisible = false
                                Log.i("KylqexTiming", "backend=${llm.backend} model_bytes=${model.bytes} warm=$warm " +
                                    "load_ms=${loadedAt - began} prepare_ms=${requestAt - loadedAt} " +
                                    "first_chunk_ms=${(firstChunkAt ?: now) - requestAt} first_text_ms=${now - began}")
                                status = text(R.string.chat_writing)
                            }
                            streaming = reply
                            if (voiceMode) speech.speakStream(reply, final = false)
                        }
                    }
                }
                response.collect {
                    if (it.isNotEmpty()) out.append(it)
                    if (it.isNotEmpty() && firstChunkAt == null) firstChunkAt = SystemClock.elapsedRealtime()
                }
            } catch (e: CancellationException) {
                failure = ReplyStage.INTERRUPTED
                conversationFor = null
                withContext(NonCancellable) { runCatching { llm.stop() } }
                throw e
            } catch (e: Throwable) {
                failure = if (engineReady) ReplyStage.RESPONSE_FAILED else ReplyStage.MODEL_FAILED
                conversationFor = null
            } finally {
                documentPrompt?.cancel()
                status = null
                generating = false
                val cleaned = cleanGeneratedText(out.toString()).trim()
                val reply = translation?.normalizeOutput(cleaned) ?: cleaned
                streaming = null
                val actions = phoneTools.drain()
                watchdog?.cancel()
                reveal?.cancel()
                if (slow && reply.isEmpty() && failure == null) failure = ReplyStage.RESPONSE_FAILED
                // Solo se cambia de modelo si aún no se ha mostrado nada de la respuesta.
                val next = if (session == chatSession && reply.isEmpty() && actions.isEmpty() &&
                    (failure == ReplyStage.RESPONSE_FAILED || failure == ReplyStage.MODEL_FAILED)) {
                    fallbackModel(model, installedModels.filter { it.supports(question) }, tried + model.id)
                } else null
                if (next != null) {
                    conversationFor = null
                    respondingAssistantId = null
                    answerPending(next, tried + model.id, switchedFrom = model)
                    return@launch
                }
                if (session == chatSession) {
                    if (failure == null && (reply.isNotEmpty() || actions.isNotEmpty())) {
                        messages[index] = question.copy(request = null)
                        messages += Msg(false, reply, actions = actions, replyAssistantId = responder.id)
                        persist(id)
                        if (voiceMode) speech.speakStream(reply, final = true) { listenVoice() }
                    } else {
                        conversationFor = null
                        speech.stopSpeaking()
                        if (reply.isNotEmpty()) messages += Msg(false, reply, replyAssistantId = responder.id)
                        updateRequest(failure ?: ReplyStage.RESPONSE_FAILED)
                        if (voiceMode) voiceMode = false
                    }
                }
                respondingAssistantId = null
            }
        }
    }

    fun prepareChatModel() {
        val model = activeModel ?: return
        if (generating) return
        val key = conversationKey(model, downloads.installedSha(model), activeDoc?.doc)
        if (conversationFor == key || preloadKey == key && preload?.isActive == true) return
        preloadKey = key
        preload = viewModelScope.launch {
            val memory = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo)
            if (!activityManager.isLowRamDevice && !memory.lowMemory &&
                hasModelMemory(memory.availMem, memory.threshold, model.bytes)) {
                try {
                    val end = messages.lastQuestionIndex().takeIf { pendingQuestion != null } ?: messages.size
                    prepareConversation(model, key, end, background = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Si la carga anticipada falla, el envío normal decide cómo mostrar el error.
                }
            }
        }
    }

    private fun conversationKey(model: AiModel, hash: String?, doc: String?) =
        ConversationKey(chatSession, model.id, hash, assistant, profile, doc)

    private suspend fun prepareTranslation(model: AiModel, hash: String?): Long = enginePreparation.withLock {
        loadModel(model, hash)
        val loadedAt = SystemClock.elapsedRealtime()
        conversationFor = null
        llm.newConversation(TRANSLATION_INSTRUCTIONS, emptyList(), useTools = false, translation = true)
        loadedAt
    }

    private fun translateParts(request: TranslationRequest) = flow {
        request.parts().forEachIndexed { index, part ->
            if (index > 0) llm.newConversation(TRANSLATION_INSTRUCTIONS, emptyList(), useTools = false, translation = true)
            emitAll(llm.send(part.text.modelPrompt()))
            if (part.separator.isNotEmpty()) emit(part.separator)
        }
    }

    private suspend fun inferAssistant(model: AiModel, hash: String?, question: String): String? = enginePreparation.withLock {
        val memory = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo)
        if (activityManager.isLowRamDevice || memory.lowMemory || memory.availMem - memory.threshold < 512L * 1024 * 1024) {
            return@withLock null
        }
        loadModel(model, hash)
        try {
            llm.classifyAssistant(question)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            conversationFor = null
            null
        }
    }

    private suspend fun prepareConversation(model: AiModel, key: ConversationKey, end: Int, background: Boolean = false): Long =
        enginePreparation.withLock {
            fun stillCurrent() = screen == Screen.CHAT && !painting && activeModel?.id == model.id &&
                key == conversationKey(model, downloads.installedSha(model), activeDoc?.doc)
            if (background && (generating || !stillCurrent())) return@withLock SystemClock.elapsedRealtime()
            loadModel(model, key.hash, background)
            val loadedAt = SystemClock.elapsedRealtime()
            if (conversationFor == key || background && (!stillCurrent() || translatorMode)) return@withLock loadedAt
            val withDocument = key.document != null
            val history = recentModelHistory(messages.take(end).filter { !it.art && it.doc == null }
                .map { it.copy(image = it.image.takeIf { model.vision }, audio = it.audio.takeIf { model.audio }) }
                .let { if (withDocument) it.takeLast(6) else it }, charBudget = if (withDocument) 2_500 else 6_000)
            // Evita procesar fotos o audios por anticipado si aún no se ha enviado ninguna pregunta.
            if (background && history.any { it.image != null || it.audio != null }) return@withLock loadedAt
            val instructions = systemPrompt(key.assistant.prompt, key.profile, model.tools) + "\n\n" + text(R.string.default_reply_language)
            conversationFor = null
            llm.newConversation(instructions, history, model.tools, prefill = background)
            // El perfil o el chat pueden cambiar mientras LiteRT procesa el contexto.
            conversationFor = key.takeIf { !background || stillCurrent() }
            loadedAt
        }

    private suspend fun loadModel(model: AiModel, hash: String?, background: Boolean = false) {
        val path = downloads.file(model).path
        if (llm.loadedPath == path && loadedModelHash == hash) return
        if (!background) status = text(R.string.chat_opening)
        imageGen.release()
        try {
            if (llm.loadedPath == path) llm.unload()
            val memory = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo)
            val useSpeculation = !activityManager.isLowRamDevice && !memory.lowMemory &&
                hasModelMemory(memory.availMem, memory.threshold, model.bytes, extraBytes = 512L * 1024 * 1024)
            llm.load(path, model.vision, model.audio, preferGpu = arm64,
                canSpeculate = useSpeculation && hash != null && speculativeHashes[model.id] == hash)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Quedarse sin memoria no significa que el archivo esté roto: no se marca.
            val lowMemory = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo).lowMemory
            if (!background && e !is OutOfMemoryError && !lowMemory) markBroken(model)
            throw IllegalStateException(text(R.string.model_broken, model.name), e)
        }
        clearBroken(model)
        loadedModelHash = hash
        conversationFor = null
    }

    // ---------- documentos ----------
    /** El último documento adjuntado en este chat: las preguntas se responden con sus fragmentos. */
    val activeDoc get() = messages.lastOrNull { it.doc != null }

    private var chunkCache: Pair<String, List<String>>? = null
    private fun docChunks(path: String) = chunkCache?.takeIf { it.first == path }?.second
        ?: chunk(File(path).readText()).also { chunkCache = path to it }

    fun attachDoc(uri: Uri) = viewModelScope.launch {
        val session = chatSession
        readingAttachment = true
            status = text(R.string.reading_doc)
        try {
            val (path, name) = withContext(Dispatchers.IO) { importDoc(app, uri) }
            if (session != chatSession) {
                File(path).delete()
                return@launch
            }
            messages += Msg(true, name, doc = path)
            persist(chat?.id ?: UUID.randomUUID().toString())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (session == chatSession) error = if (e is DocException) text(e.label, *e.args) else text(R.string.doc_read_failed)
        } finally {
            if (session == chatSession) {
                status = null
                readingAttachment = false
            }
        }
    }

    // ---------- modo voz: escuchar → pensar → hablar → escuchar ----------
    var voiceMode by mutableStateOf(false); private set
    /** Lo que el usuario está diciendo ahora mismo. */
    var heard by mutableStateOf(""); private set

    fun startVoice() {
        if (pendingQuestion != null || generating) return
        if (activeModel == null) return
        artMode = false; voiceMode = true; listenVoice()
    }

    fun stopVoice() { voiceMode = false; speech.stopListening(); speech.stopSpeaking(); stop() }

    /** Toque en el núcleo: interrumpe la voz y escucha, o deja de escuchar. */
    fun tapVoice() = when {
        speech.listening -> speech.toggleListen({}, {})
        else -> { speech.stopSpeaking(); listenVoice() }
    }

    private fun listenVoice() {
        if (!voiceMode || generating) return
        heard = ""
        speech.toggleListen(
            onText = { heard = it },
            onError = { error = it },
            // Si no se oyó nada, se queda esperando a que toque el núcleo (sin bucles infinitos).
            onFinal = { t -> if (voiceMode && t.isNotBlank()) send(t) },
        )
    }

    // ---------- skills y taller de prompts ----------
    private fun clearUnavailableSkill() {
        val skillId = assistant.id.takeIf { it.startsWith("skill-") }?.removePrefix("skill-") ?: return
        if (visibleSkills.any { it.id == skillId }) return
        assistant = PRESETS.first()
        draft = ""
        pendingPhotoPick = false; pendingDocPick = false; pendingRecord = false
    }

    fun startSkill(s: Skill) {
        if (visibleSkills.none { it.id == s.id }) return
        if (s.input == SkillInput.ART) { newChat(PRESETS.first()); artMode = true; return }
        newChat(s.asAssistant())
        draft = if (s.id == "translate") "" else s.starter
        pendingPhotoPick = s.input == SkillInput.PHOTO
        pendingDocPick = s.input == SkillInput.DOC
        pendingRecord = s.input == SkillInput.AUDIO
    }

    /** Vuelve a pedir la última respuesta (con la misma foto o audio, si los había). */
    fun retry() {
        if (generating || readingAttachment || replyRequest?.stage == ReplyStage.INSTALLING) return
        val i = messages.lastQuestionIndex()
        if (i < 0) return
        val question = messages[i]
        if (question.request?.stage == ReplyStage.ATTACHMENT_MISSING) return
        removeAnswerAfter(i)
        if (question.request == null) {
            messages[i] = question.copy(request = ReplyRequest(ReplyStage.PREPARE))
        }
        conversationFor = null
        val installed = installedFor(question)
        if (installed != null) answerPending(installed)
        else updateRequest(ReplyStage.PREPARE, null)
    }

    private fun removeAnswerAfter(index: Int) {
        for (position in messages.lastIndex downTo (index + 1)) {
            if (!messages[position].user && !messages[position].art) messages.removeAt(position)
        }
    }


    fun usePrompt(prompt: String) { newChat(PRESETS.first()); draft = prompt }

    val workshopDraft get() = workshop.drafts[profile.id] ?: WorkshopDraft()
    val savedPrompts get() = workshop.prompts.filter { it.profileId == profile.id }
    val customSkills get() = workshop.skills.filter { it.work == (profile.id == "work") }

    private fun saveWorkshop(state: WorkshopState) {
        store.saveWorkshop(state)
        workshop = state
    }

    fun editWorkshop(draft: WorkshopDraft) = saveWorkshop(workshop.copy(drafts = workshop.drafts + (profile.id to draft)))

    fun savePrompt(name: String) {
        val draft = workshopDraft
        if (name.isBlank() || !draft.canPreview) return
        val id = savedPrompts.find { it.id == draft.savedId }?.id ?: UUID.randomUUID().toString()
        val saved = SavedPrompt(id, profile.id, name.trim(), draft.copy(savedId = id))
        saveWorkshop(workshop.copy(prompts = listOf(saved) + workshop.prompts.filterNot { it.id == id },
            drafts = workshop.drafts + (profile.id to saved.draft)))
        error = text(R.string.workshop_saved)
    }

    fun openPrompt(prompt: SavedPrompt) {
        if (prompt.profileId != profile.id) return
        editWorkshop(prompt.draft)
        workshopPage = WorkshopPage.EDITOR
    }

    fun deletePrompt(prompt: SavedPrompt) {
        if (prompt.profileId == profile.id) saveWorkshop(workshop.copy(prompts = workshop.prompts.filterNot { it.id == prompt.id }))
    }

    fun openSkillEditor(id: String = "", seed: String = "") {
        if (id.isNotEmpty() && customSkills.none { it.id == id }) return
        workshopPage = WorkshopPage.LIBRARY
        skillEditorSeed = seed
        skillEditorId = id
        screen = Screen.PROMPTS
    }

    fun closeSkillEditor() { skillEditorId = null; skillEditorSeed = "" }

    fun saveSkill(skill: Skill) {
        if (!skill.custom || skill.name.isBlank() || skill.prompt.isBlank() || skill.input == SkillInput.ART) return
        if (workshop.skills.any { it.id == skill.id } && customSkills.none { it.id == skill.id }) return
        val saved = skill.copy(category = if (profile.id == "work") WORK else CUSTOM_SKILLS)
        saveWorkshop(workshop.copy(skills = listOf(saved) + workshop.skills.filterNot { it.id == saved.id }))
        closeSkillEditor()
        error = text(R.string.workshop_saved)
    }

    fun deleteSkill(skill: Skill) {
        if (customSkills.none { it.id == skill.id }) return
        saveWorkshop(workshop.copy(skills = workshop.skills.filterNot { it.id == skill.id }))
        clearUnavailableSkill()
    }

    fun refineWorkshop(editorId: String, source: String) {
        val model = activeModel ?: return
        if (generating || source.isBlank()) return
        val hash = downloads.installedSha(model)
        workshopRefinement = WorkshopRefinement(editorId, source)
        generation = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            generating = true
            try {
                enginePreparation.withLock {
                    loadModel(model, hash)
                    conversationFor = null
                    llm.newConversation(text(R.string.workshop_refine_system), emptyList(), false)
                }
                val response = StringBuilder()
                llm.send(source).collect { response.append(it) }
                val cleaned = cleanGeneratedText(response.toString()).trim()
                if (cleaned.isEmpty()) {
                    workshopRefinement = WorkshopRefinement(editorId, source, error = text(R.string.workshop_refine_empty))
                } else workshopRefinement = WorkshopRefinement(editorId, source, cleaned)
            } catch (e: CancellationException) {
                withContext(NonCancellable) { runCatching { llm.stop() } }
                throw e
            } catch (e: Throwable) {
                workshopRefinement = WorkshopRefinement(editorId, source,
                    error = text(R.string.generation_failed, e.message ?: e.javaClass.simpleName))
            } finally {
                status = null
                conversationFor = null
                generating = false
            }
        }
    }

    fun closeWorkshopRefinement(editorId: String) {
        val refinement = workshopRefinement?.takeIf { it.editorId == editorId } ?: return
        workshopRefinement = null
        if (refinement.pending) generation?.cancel()
    }

    private fun paint(prompt: String) {
        if (!artInstalled) return run { error = text(R.string.download_art_first); screen = Screen.MODELS }
        messages += Msg(true, prompt, art = true)
        val id = chat?.id ?: UUID.randomUUID().toString()
        val session = chatSession
        persist(id)
        generating = true; painting = true
        generation = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                status = text(R.string.prepare_art)
                enginePreparation.withLock { llm.unload() }
                conversationFor = null
                val bmp = imageGen.generate(prompt, Random.nextInt()) { step -> status = text(R.string.painting, step, ART_STEPS) }
                val path = withContext(Dispatchers.IO) { saveBitmap(app, bmp) }
                if (session != chatSession) { File(path).delete(); return@launch }
                messages += Msg(false, "", path, art = true)
                persist(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (e is UnsatisfiedLinkError || e.cause is UnsatisfiedLinkError) markBroken(IMAGE_MODEL)
                error = if (e is UnsatisfiedLinkError || e.cause is UnsatisfiedLinkError)
                    text(R.string.art_hardware_required)
                else text(R.string.art_generate_failed, e.message ?: e.javaClass.simpleName)
            } finally {
                status = null; generating = false; painting = false
            }
        }
    }

    fun stop() {
        if (!generating) return
        workshopRefinement?.takeIf { it.pending }?.let {
            closeWorkshopRefinement(it.editorId)
            return
        }
        generation?.cancel()
    }

    private fun persist(id: String) {
        val title = chat?.title ?: messages.firstOrNull()?.text.orEmpty().ifBlank { text(R.string.image) }.take(48)
        val saved = Chat(id, assistant.id, title, System.currentTimeMillis(), messages.toList())
        chatSaveFailed = try {
            store.save(saved)
            false
        } catch (_: IOException) {
            true
        } catch (_: SecurityException) {
            true
        }
        chat = saved
        chats = listOf(saved) + chats.filterNot { it.id == id }
        if (chatSaveFailed) unsavedChatIds.add(id)
        else {
            unsavedChatIds.remove(id)
            rememberPendingChat()
        }
    }

    fun saveChatAgain() { chat?.id?.let(::persist) }

    private fun rememberPendingChat() {
        store.prefs.edit { putString("pending_chat", chat?.id?.takeIf { pendingQuestion != null }) }
    }

    init {
        val resume = store.prefs.getString("pending_chat", null)
        if (resume != null) chats.find { it.id == resume }?.let(::openChat)
    }

    override fun onCleared() = speech.shutdown()
}
