package app.kylqex

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.google.ai.edge.litertlm.ToolSet
import com.google.ai.edge.litertlm.tool
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import android.content.SharedPreferences
import java.io.File
import java.util.concurrent.Executors

/** Motor local. Todas las llamadas nativas van por un único hilo, como pide LiteRT-LM. */
class Llm(private val cacheDir: String, private val phoneTools: ToolSet, private val prefs: SharedPreferences) {
    private val thread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    var loadedPath: String? = null; private set
    var backend: String = ""; private set

    suspend fun load(path: String, vision: Boolean, audio: Boolean, preferGpu: Boolean) = withContext(thread) {
        if (path == loadedPath) return@withContext
        release()
        // GPU primero (mucho más rápido). Algunos drivers abortan el proceso en vez de lanzar error:
        // dejamos una marca antes de intentarlo; si sigue ahí al volver, esa GPU tumbó la app y vamos directos a CPU.
        val guard = "gpu_failed_" + File(path).name
        engine = if (!preferGpu || prefs.getBoolean(guard, false)) start(path, Backend.CPU(), vision, audio).also { backend = "CPU" }
        else {
            prefs.edit().putBoolean(guard, true).commit()
            runCatching { start(path, Backend.GPU(), vision, audio).also { backend = "GPU"; prefs.edit().remove(guard).commit() } }
                .getOrElse { start(path, Backend.CPU(), vision, audio).also { backend = "CPU" } }
        }
        loadedPath = path
    }

    // El codificador de audio va en CPU: es pequeño y así no compite con la GPU del modelo.
    private fun start(path: String, b: Backend, vision: Boolean, audio: Boolean) = Engine(EngineConfig(
        modelPath = path, backend = b, visionBackend = if (vision) b else null, audioBackend = if (audio) Backend.CPU() else null,
        maxNumTokens = 4096, cacheDir = cacheDir,
    )).apply { initialize() }

    /** Libera la RAM del modelo (p. ej. antes de generar una imagen). */
    suspend fun unload() = withContext(thread) { release() }

    private fun release() {
        conversation?.close(); conversation = null
        engine?.close(); engine = null; loadedPath = null
    }

    suspend fun newConversation(system: String, history: List<Msg>, useTools: Boolean) = withContext(thread) {
        conversation?.close()
        conversation = engine!!.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(system),
                // shortcut: solo los últimos 20 mensajes caben con seguridad en 4096 tokens; resumir si hace falta más memoria
                initialMessages = history.takeLast(20).map { if (it.user) Message.user(contents(it.text, it.image, it.audio)) else Message.model(it.text) },
                samplerConfig = SamplerConfig(40, 0.95, 0.8, 0),
                thinkingConfig = ThinkingConfig(false),
                tools = if (useTools) listOf(tool(phoneTools)) else emptyList(),
            )
        )
    }

    /** Fragmentos de texto según se generan. */
    fun send(text: String, image: String? = null, audio: String? = null): Flow<String> = conversation!!.sendMessageAsync(contents(text, image, audio))
        .map { m -> m.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text } }
        .flowOn(thread)

    private fun contents(text: String, image: String?, audio: String? = null) =
        Contents.of(*listOfNotNull(image?.let(Content::ImageFile), audio?.let(Content::AudioFile), Content.Text(text)).toTypedArray())

    suspend fun stop() = withContext(thread) { conversation?.cancelProcess() }
}

/** Oculta bloques de razonamiento <think> si algún modelo los emite igualmente. */
fun stripThinking(text: String) = text.replace(Regex("(?s)<think>.*?(</think>|$)"), "").trimStart()
