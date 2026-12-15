package app.kylqex

import android.app.ActivityManager
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.random.Random

/** La app pinta Markdown sencillo, no LaTeX. */
const val STYLE_HINT = "\n\nEscribe fórmulas y operaciones en texto normal (por ejemplo 313 / 7 ≈ 44,71), nunca en LaTeX ni con símbolos $."

const val TOOLS_HINT = "\n\nEres también el asistente del móvil. Usa las herramientas cuando el usuario pida: llamar a alguien, " +
    "enviar un WhatsApp, crear un evento o recordatorio, poner una alarma o un temporizador. Consulta la fecha actual antes de " +
    "crear eventos con fechas relativas (mañana, el lunes…) y usa la calculadora para cualquier cuenta. Las acciones no se " +
    "ejecutan solas: aparecen como tarjetas que el usuario toca para confirmar."

enum class Screen { CHAT, MODELS, ASSISTANTS, SKILLS, PROMPTS, SETTINGS }

class AppViewModel(private val app: Application) : AndroidViewModel(app) {
    fun text(id: Int, vararg args: Any): String {
        val context = AppLanguage.localizedContext(app)
        return if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
    }
    private val store = Store(app)
    private val downloads = Downloads(app, store.prefs)
    private val phoneTools = PhoneTools()
    private val llm = Llm(app.cacheDir.path, phoneTools, store.prefs)
    private val imageGen = ImageGen(app)
    val speech = Speech(app) { error = it }

    private val activityManager = app.getSystemService(ActivityManager::class.java)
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
        profile = p; store.prefs.edit().putString("profile", p.id).apply()
        conversationFor = null // el nuevo perfil se aplica desde el siguiente mensaje
        if (changed) clearUnavailableSkill()
    }
    fun saveProfile(p: Profile) {
        profiles = profiles.map { if (it.id == p.id) p else it }; store.saveProfiles(profiles)
        if (profile.id == p.id) switchProfile(p)
    }
    var chats by mutableStateOf(store.chats()); private set

    var chat by mutableStateOf<Chat?>(null); private set
    val messages = mutableStateListOf<Msg>()
    var streaming by mutableStateOf<String?>(null); private set
    var status by mutableStateOf<String?>(null); private set
    var error by mutableStateOf<String?>(null)
    var generating by mutableStateOf(false); private set

    /** Texto de la caja de entrada (las skills y el taller lo rellenan). */
    var draft by mutableStateOf("")
    /** Una skill de foto pide abrir el selector. */
    var pendingPhotoPick by mutableStateOf(false)
    /** Una skill de documento pide abrir el selector de archivos. */
    var pendingDocPick by mutableStateOf(false)
    /** Una skill de audio pide empezar a grabar (la UI pide antes el permiso de micrófono). */
    var pendingRecord by mutableStateOf(false)

    /** Primer arranque ya visto. */
    var onboarded by mutableStateOf(store.prefs.getBoolean("onboarded", false)); private set
    fun finishOnboarding() { onboarded = true; store.prefs.edit().putBoolean("onboarded", true).apply() }

    /** Foto adjunta pendiente de enviar. */
    var attachment by mutableStateOf<String?>(null); private set
    /** Nota de voz o audio pendiente de enviar (WAV). */
    var audioAttachment by mutableStateOf<String?>(null); private set
    /** Si está activo, enviar crea una imagen en lugar de responder con texto. */
    var artMode by mutableStateOf(false)

    private var assistant = PRESETS.first()
    private var loadedModelHash: String? = null
    val currentAssistant get() = assistant
    private var conversationFor: String? = null
    private var generation: Job? = null
    private var chatSession = 0L
    private var painting = false

    /** Catálogo vivo de ModelScope (o el integrado hasta la primera descarga). */
    var catalog by mutableStateOf(store.catalog() ?: MODELS); private set
    private val textModels get() = catalog.filter { it.id != IMAGE_MODEL.id }
    val recommended get() = recommend(ramGb, visibleModels)
    var refreshingCatalog by mutableStateOf(false); private set

    // ---------- mantenimiento ----------
    private val updater = AppUpdater(app)
    /** Hay una versión nueva de Kylqex descargada: se ofrece instalarla. */
    var appUpdateReady by mutableStateOf(false); private set
    fun installAppUpdate() = runCatching { updater.install() }.onFailure { error = text(R.string.update_install_failed) }
    fun updateModel(m: AiModel) { if (!downloads.updating(m)) { downloads.startUpdate(m); error = text(R.string.model_updating, m.name) } }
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

    fun checkingModel(id: String) = id in verifying || id in probing

    /** Usa las capacidades de la versión instalada para decidir qué tareas puede ejecutar. */
    private fun probe(m: AiModel, hash: String) = viewModelScope.launch {
        try {
            val c = withContext(Dispatchers.IO) { probeCaps(downloads.file(m).path) }
            if (downloads.installedSha(m) != hash || !downloads.isReady(m)) return@launch
            probedHashes[m.id] = hash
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

    private val failed = mutableStateMapOf<String, Boolean>()

    private fun broken(m: AiModel) = failed[m.id] ?: store.prefs.getBoolean("broken_${m.id}", false)

    private fun markBroken(m: AiModel) {
        failed[m.id] = true
        store.prefs.edit().putBoolean("broken_${m.id}", true).apply()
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

    private val eligibleModels get() = textModels.filter { m ->
        m.canList(ramGb, textRuntime, broken(m)) && (ready[m.id] == true || m.id in progress ||
            m.id in verifying || freeGb * 1e9 >= downloadSpace(m))
    }

    val visibleModels get() = textModels.filter { it.local && usable(it) } + diversifyModels(eligibleModels.sortedWith(
        compareByDescending<AiModel> { it.id == activeModelId }
            .thenByDescending { ready[it.id] == true || progress.containsKey(it.id) || it.id in verifying }
            .thenByDescending { it.curated }.thenByDescending { it.downloads }.thenBy { it.bytes }
    ))

    val installedModels get() = (eligibleModels + textModels.filter { it.local })
        .filter(::usable).sortedByDescending { it.id == activeModelId }

    val hiddenDownloads get(): List<AiModel> {
        val visibleIds = (visibleModels + installedModels).mapTo(mutableSetOf()) { it.id }
        return textModels.filter { it.id !in visibleIds && (ready[it.id] == true || progress.containsKey(it.id)) }
    }

    /** Descarga el catálogo de ModelScope si tiene más de una semana (o si se pide). */
    fun refreshCatalog(force: Boolean = false) {
        if (refreshingCatalog || (!force && catalog.any { it.downloads != null } && store.catalogAge() < 7 * 86_400_000L)) return
        refreshingCatalog = true
        viewModelScope.launch {
            try {
                val found = refreshModelCatalog()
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
        if (activeModel == null && activeModelId !in probing) textModels.filter(::usable).maxByOrNull { it.tier }?.let { selectModel(it) }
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

    fun download(m: AiModel) {
        if (m.local) return
        if (m.id == IMAGE_MODEL.id && !artSupported || m.id != IMAGE_MODEL.id && m !in eligibleModels) return
        // El zip de imágenes se descomprime al lado: necesita el doble mientras se instala.
        val need = downloadSpace(m)
        val free = app.getExternalFilesDir(null)?.usableSpace ?: 0
        if (free < need) return run { error = text(R.string.space_needed, need / 1e9, m.name, free / 1e9) }
        downloads.start(m); progress[m.id] = 0f
    }
    fun cancelDownload(m: AiModel) { downloads.cancel(m); progress.remove(m.id) }
    fun deleteModel(m: AiModel) {
        if (llm.loadedPath == downloads.file(m).path) return run { error = text(R.string.delete_active) }
        downloads.file(m).delete(); ready[m.id] = false
        probedHashes.remove(m.id)
        if (m.local) {
            catalog = catalog.filterNot { it.id == m.id }
            store.saveCatalog(catalog)
        }
        store.prefs.edit().remove("ok_${m.id}").remove("verified_${m.id}").remove("size_${m.id}").remove("sha_${m.id}").apply()
        if (activeModelId == m.id) { activeModelId = null; refreshModels() }
    }
    fun selectModel(m: AiModel) {
        if (!usable(m)) return
        val changed = m.id != activeModelId
        activeModelId = m.id
        store.prefs.edit().putString("model", m.id).apply()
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
        val path = runCatching { withContext(Dispatchers.IO) { importImage(app, uri) } }
            .getOrElse { error = text(R.string.image_open_failed); null }
        if (session == chatSession) attachment = path else path?.let { File(it).delete() }
        artMode = false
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
        chatSession++
        stopVoice()
        status = null; streaming = null
        attachment = null; audioAttachment = null
        pendingPhotoPick = false; pendingDocPick = false; pendingRecord = false
    }

    fun newChat(a: Assistant = assistant) {
        leaveChat()
        assistant = a; chat = null; messages.clear(); conversationFor = null; draft = ""; artMode = false
        screen = Screen.CHAT
    }

    fun openChat(c: Chat) {
        leaveChat()
        assistant = assistantFor(c.assistantId) ?: PRESETS.first()
        clearUnavailableSkill()
        chat = c; messages.clear(); messages.addAll(c.messages); conversationFor = null; draft = ""; artMode = false
        screen = Screen.CHAT
    }

    fun deleteChat(c: Chat) {
        if (chat?.id == c.id) newChat()
        c.messages.flatMap { listOfNotNull(it.image, it.doc, it.audio) }.forEach { File(it).delete() }
        store.delete(c.id); chats = store.chats()
    }

    fun send(text: String) {
        if (text.isBlank() || generating) return
        speech.stopSpeaking()
        if (artMode) return paint(text.trim())
        val model = activeModel ?: return run { screen = Screen.MODELS }
        val modelHash = downloads.installedSha(model)
        val image = attachment
        val audio = audioAttachment
        if (image != null && !model.vision) return run { error = text(R.string.no_model_vision, model.name) }
        if (audio != null && !model.audio) return run { error = text(R.string.no_model_audio, model.name) }
        // El modelo de texto no ve las peticiones de imágenes, ni fotos si no tiene visión.
        val doc = activeDoc
        // Con documento, menos historial: los fragmentos ocupan buena parte de los 4096 tokens.
        val history = messages.filter { !it.art && it.doc == null }
            .map { it.copy(image = it.image.takeIf { model.vision }, audio = it.audio.takeIf { model.audio }) }
            .let { if (doc != null) it.takeLast(6) else it }
        messages += Msg(true, text.trim(), image, audio = audio)
        attachment = null; audioAttachment = null
        phoneTools.drain()
        val id = chat?.id ?: UUID.randomUUID().toString()
        val session = chatSession
        persist(id)
        generating = true
        generation = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val out = StringBuilder()
            try {
                loadModel(model, modelHash)
                if (conversationFor != id) {
                    status = text(R.string.preparing)
                    val instructions = systemPrompt(assistant.prompt, profile, model.tools) + "\n\n" + text(R.string.default_reply_language)
                    llm.newConversation(instructions, history, model.tools)
                    conversationFor = id
                }
                status = when {
                    image != null -> text(R.string.looking_at_photo)
                    audio != null -> text(R.string.listening_audio)
                    doc != null -> text(R.string.searching_doc, doc.text)
                    else -> null
                }
                val prompt = if (doc == null) text.trim()
                    else withContext(Dispatchers.IO) { docPrompt(doc.text, retrieve(text, docChunks(doc.doc!!)), text.trim()) }
                streaming = ""
                llm.send(prompt, image, audio).collect {
                    out.append(it); status = null; streaming = stripThinking(out.toString())
                    if (voiceMode) speech.speakStream(streaming!!, final = false)
                }
            } catch (e: CancellationException) {
                conversationFor = null
                withContext(NonCancellable) { runCatching { llm.stop() } }
                throw e
            } catch (e: Throwable) {
                error = if (e is IllegalStateException && e.cause != null) e.message
                    else text(R.string.generation_failed, e.message ?: e.javaClass.simpleName)
                conversationFor = null // la conversación nativa puede haber quedado inválida
            } finally {
                status = null
                generating = false
                val reply = stripThinking(out.toString()).trim()
                streaming = null
                val actions = phoneTools.drain()
                if (session == chatSession) {
                    if (reply.isNotEmpty() || actions.isNotEmpty()) { messages += Msg(false, reply, actions = actions); persist(id) }
                    if (voiceMode) speech.speakStream(reply, final = true) { listenVoice() }
                }
            }
        }
    }

    private suspend fun loadModel(model: AiModel, hash: String?) {
        val path = downloads.file(model).path
        if (llm.loadedPath == path && loadedModelHash == hash) return
        status = text(R.string.loading_model, model.name)
        imageGen.release()
        try {
            if (llm.loadedPath == path) llm.unload()
            llm.load(path, model.vision, model.audio, preferGpu = arm64)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            markBroken(model)
            throw IllegalStateException(text(R.string.model_broken, model.name), e)
        }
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
        } finally { if (session == chatSession) status = null }
    }

    // ---------- modo voz: escuchar → pensar → hablar → escuchar ----------
    var voiceMode by mutableStateOf(false); private set
    /** Lo que el usuario está diciendo ahora mismo. */
    var heard by mutableStateOf(""); private set

    fun startVoice() {
        if (activeModel == null) return run { screen = Screen.MODELS; error = text(R.string.download_first) }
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
        draft = s.starter
        pendingPhotoPick = s.input == SkillInput.PHOTO
        pendingDocPick = s.input == SkillInput.DOC
        pendingRecord = s.input == SkillInput.AUDIO
    }

    /** Vuelve a pedir la última respuesta (con la misma foto o audio, si los había). */
    fun retry() {
        if (generating) return
        val model = activeModel ?: return run { screen = Screen.MODELS }
        val i = messages.indexOfLast { it.user && it.doc == null && !it.art }.takeIf { it >= 0 } ?: return
        val u = messages[i]
        if (u.image != null && !model.vision) return run { error = text(R.string.no_model_vision, model.name) }
        if (u.audio != null && !model.audio) return run { error = text(R.string.no_model_audio, model.name) }
        while (messages.size > i) messages.removeAt(messages.lastIndex)
        attachment = u.image; audioAttachment = u.audio; conversationFor = null
        send(u.text)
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
                loadModel(model, hash)
                conversationFor = null
                llm.newConversation(text(R.string.workshop_refine_system), emptyList(), false)
                val response = StringBuilder()
                llm.send(source).collect { response.append(it) }
                val cleaned = stripThinking(response.toString()).trim()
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
                llm.unload() // Stable Diffusion necesita la RAM que ocupa el modelo de texto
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
        val title = chat?.title ?: messages.first().text.ifBlank { text(R.string.image) }.take(48)
        chat = Chat(id, assistant.id, title, System.currentTimeMillis(), messages.toList())
        store.save(chat!!)
        chats = store.chats()
    }

    override fun onCleared() = speech.shutdown()
}
