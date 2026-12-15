package app.kylqex

import androidx.core.content.edit
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingMode
import com.google.ai.edge.litertlm.ThinkingConfig
import com.google.ai.edge.litertlm.ToolSet
import com.google.ai.edge.litertlm.tool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import android.content.SharedPreferences
import java.io.File
import java.util.concurrent.Executors

/**
 * Motor local. Todas las llamadas nativas van por un único hilo, como pide LiteRT-LM.
 * Las marcas de GPU usan commit() a propósito: deben estar escritas antes de que un driver aborte el proceso.
 */
class Llm(private val cacheDir: String, private val phoneTools: ToolSet, private val prefs: SharedPreferences) {
    private val thread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var gpuGuard: String? = null
    private val testedInputs = mutableSetOf<Int>()
    var loadedPath: String? = null; private set
    var backend: String = ""; private set

    suspend fun load(path: String, vision: Boolean, audio: Boolean, preferGpu: Boolean, canSpeculate: Boolean) = withContext(thread) {
        if (path == loadedPath) return@withContext
        release()
        // GPU primero (mucho más rápido). Algunos drivers abortan el proceso en vez de lanzar error:
        // dejamos una marca antes de intentarlo; si sigue ahí al volver, esa GPU tumbó la app y vamos directos a CPU.
        val guard = "gpu_failed_at_" + File(path).name
        val speculativeGuard = "${guard}_mtp"
        val gpu = preferGpu && !recentlyFailed(guard)
        engine = (if (gpu && canSpeculate && !recentlyFailed(speculativeGuard))
            tryGpu(path, vision, audio, speculativeGuard, adaptive = true) else null)
            ?: (if (gpu) tryGpu(path, vision, audio, guard) else null)
            ?: start(path, Backend.CPU(), vision, audio).also { backend = "CPU" }
        loadedPath = path
    }

    /** true si esta GPU falló hace menos de [GPU_RETRY_MS]: entonces se usa CPU sin volver a intentarla. */
    private fun recentlyFailed(key: String) = System.currentTimeMillis() - prefs.getLong(key, 0L) < GPU_RETRY_MS

    private fun tryGpu(path: String, vision: Boolean, audio: Boolean, guard: String, adaptive: Boolean = false): Engine? {
        // La marca queda puesta mientras se intenta: si el driver aborta el proceso, la siguiente carga evita esta GPU.
        prefs.edit(commit = true) { putLong(guard, System.currentTimeMillis()) }
        return try {
            start(path, Backend.GPU(), vision, audio, adaptive).also {
                gpuGuard = guard
                backend = if (adaptive) "GPU+MTP" else "GPU"
                prefs.edit(commit = true) { remove(guard) }
            }
        } catch (_: Exception) {
            // Un error normal no es un crash: se quita la marca para reintentarlo más tarde.
            prefs.edit(commit = true) { remove(guard) }
            null
        } catch (_: LinkageError) {
            prefs.edit(commit = true) { remove(guard) }
            null // El dispositivo puede carecer de una biblioteca del driver.
        }
    }

    // El codificador de audio va en CPU: es pequeño y así no compite con la GPU del modelo.
    private fun start(path: String, b: Backend, vision: Boolean, audio: Boolean, adaptive: Boolean = false): Engine {
        val candidate = Engine(EngineConfig(
            modelPath = path, backend = b, visionBackend = if (vision) b else null,
            audioBackend = if (audio) Backend.CPU() else null, maxNumTokens = 4096, cacheDir = cacheDir,
            speculativeDecodingConfig = if (adaptive) SpeculativeDecodingConfig(SpeculativeDecodingMode.ADAPTIVE) else null,
        ))
        try {
            candidate.initialize()
            return candidate
        } catch (e: Exception) {
            try {
                candidate.close()
            } catch (closeError: Exception) {
                e.addSuppressed(closeError)
            }
            throw e
        }
    }

    /** Libera la RAM del modelo (p. ej. antes de generar una imagen). */
    suspend fun unload() = withContext(thread) { release() }

    private fun release() {
        val oldConversation = conversation
        val oldEngine = engine
        conversation = null
        engine = null
        loadedPath = null
        gpuGuard = null
        testedInputs.clear()
        try {
            oldConversation?.close()
        } finally {
            oldEngine?.close()
        }
    }

    suspend fun newConversation(
        system: String, history: List<Msg>, useTools: Boolean, prefill: Boolean = false, translation: Boolean = false,
    ) = withContext(thread) {
        guardedGpu {
            conversation?.close(); conversation = null
            conversation = checkNotNull(engine).createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(system),
                initialMessages = history.map { if (it.user) Message.user(contents(it.text, it.image, it.audio)) else Message.model(it.text) },
                samplerConfig = if (translation) SamplerConfig(1, 1.0, 0.2, 0) else SamplerConfig(30, 0.9, 0.65, 0),
                prefillPrefaceOnInit = prefill,
                thinkingConfig = ThinkingConfig(false),
                tools = if (useTools) listOf(tool(phoneTools)) else emptyList(),
            )
            )
        }
    }

    /** Fragmentos de texto según se generan. */
    fun send(text: String, image: String? = null, audio: String? = null): Flow<String> = flow {
        val inputType = (if (image != null) 1 else 0) + (if (audio != null) 2 else 0)
        guardedGpu(inputType !in testedInputs) {
            emitAll(checkNotNull(conversation).sendMessageAsync(contents(text, image, audio))
                .map { m -> m.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text } })
        }
        testedInputs.add(inputType)
    }.flowOn(thread)

    // Un driver puede abortar al compilar el contexto o al procesar el primer archivo de un tipo.
    private suspend inline fun <T> guardedGpu(watchForNativeCrash: Boolean = true, operation: () -> T): T {
        val guard = gpuGuard ?: return operation()
        if (watchForNativeCrash) prefs.edit(commit = true) { putLong(guard, System.currentTimeMillis()) }
        try {
            val result = operation()
            if (watchForNativeCrash) prefs.edit(commit = true) { remove(guard) }
            return result
        } catch (e: CancellationException) {
            if (watchForNativeCrash) prefs.edit(commit = true) { remove(guard) }
            throw e
        } catch (e: Exception) {
            // Una excepción normal no la reintenta el driver: la GPU queda descartada un tiempo, no para siempre.
            if (!watchForNativeCrash) prefs.edit(commit = true) { putLong(guard, System.currentTimeMillis()) }
            try {
                release()
            } catch (closeError: Exception) {
                e.addSuppressed(closeError)
            }
            throw e
        }
    }

    private fun contents(text: String, image: String?, audio: String? = null) =
        Contents.of(*listOfNotNull(image?.let(Content::ImageFile), audio?.let(Content::AudioFile), Content.Text(text)).toTypedArray())

    suspend fun stop() = withContext(thread) { conversation?.cancelProcess() }

    suspend fun classifyAssistant(question: String): String? = withContext(thread) {
        withTimeoutOrNull(2_500) {
            guardedGpu {
                val classifier = checkNotNull(engine).createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(ROUTING_INSTRUCTIONS),
                        samplerConfig = SamplerConfig(1, 1.0, 0.2, 0),
                        maxOutputToken = 4,
                        thinkingConfig = ThinkingConfig(false),
                    ),
                )
                try {
                    val result = StringBuilder()
                    classifier.sendMessageAsync(Contents.of(JsonPrimitive(question.take(500)).toString())).collect { message ->
                        message.contents.contents.filterIsInstance<Content.Text>().forEach { result.append(it.text) }
                    }
                    assistantFromClassification(result.toString())
                } catch (e: CancellationException) {
                    runCatching { classifier.cancelProcess() }.onFailure { e.addSuppressed(it) }
                    throw e
                } finally {
                    classifier.close()
                }
            }
        }
    }
}

/** Tiempo que la GPU se evita tras una fallada; después se vuelve a probar. */
internal const val GPU_RETRY_MS = 7L * 24 * 60 * 60 * 1000

internal fun hasModelMemory(available: Long, reserve: Long, modelBytes: Long, extraBytes: Long = 0): Boolean =
    available - reserve - extraBytes >= modelBytes

/** Acota el historial que se vuelve a procesar cuando se reabre una conversación. */
internal fun recentModelHistory(history: List<Msg>, charBudget: Int = 6_000): List<Msg> {
    var remaining = charBudget
    val recent = history.takeLast(20)
    val selected = recent.asReversed().takeWhile { message ->
        // Deja espacio adicional para los adjuntos, el prompt actual y la respuesta.
        remaining -= message.text.length + 80 + if (message.image != null || message.audio != null) 800 else 0
        remaining >= 0
    }
    // Un historial inicial debe comenzar con un turno del usuario.
    return selected.asReversed().dropWhile { !it.user }
}
