package app.kylqex

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import com.google.mediapipe.framework.image.BitmapExtractor
import com.google.mediapipe.tasks.vision.imagegenerator.ImageGenerator
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.zip.ZipFile

// ---------- imágenes del chat ----------

fun imagesDir(ctx: Context) = File(ctx.filesDir, "images").apply { mkdirs() }

/** Copia la foto elegida al almacenamiento privado, reducida a 1024 px (menos RAM y menos tokens). */
fun importImage(ctx: Context, uri: Uri): String {
    val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
        val scale = 1024f / maxOf(info.size.width, info.size.height)
        if (scale < 1f) d.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    return saveBitmap(ctx, bmp, Bitmap.CompressFormat.JPEG)
}

fun saveBitmap(ctx: Context, bmp: Bitmap, format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG): String {
    val f = File(imagesDir(ctx), UUID.randomUUID().toString() + if (format == Bitmap.CompressFormat.PNG) ".png" else ".jpg")
    f.outputStream().use { bmp.compress(format, 92, it) }
    return f.path
}

/** Copia una imagen generada a la galería (Imágenes/Kylqex). Es la única forma en que algo sale de la app. */
fun saveToGallery(ctx: Context, path: String): Boolean {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "kylqex_${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Kylqex")
    }
    val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    ctx.contentResolver.openOutputStream(uri)?.use { out -> File(path).inputStream().use { it.copyTo(out) } } ?: return false
    return true
}

// ---------- generación de imágenes (Stable Diffusion 1.5 vía MediaPipe) ----------

const val ART_STEPS = 20

/** Descomprime [zip] en [dir] rechazando rutas que se salgan de la carpeta (zip-slip). */
fun unzip(zip: File, dir: File) {
    dir.deleteRecursively(); dir.mkdirs()
    val root = dir.canonicalPath + File.separator
    ZipFile(zip).use { z ->
        z.entries().asSequence().filter { !it.isDirectory }.forEach { e ->
            val out = File(dir, e.name)
            require(out.canonicalPath.startsWith(root)) { "Archivo del modelo no válido: ${e.name}" }
            out.parentFile!!.mkdirs()
            z.getInputStream(e).use { i -> out.outputStream().use { i.copyTo(it) } }
        }
    }
}

/** El zip puede traer una carpeta raíz: el modelo es la carpeta que contiene los pesos .bin. */
fun findModelDir(dir: File): File? = dir.walk().firstOrNull { it.isFile && it.extension == "bin" }?.parentFile

class ImageGen(private val ctx: Context) {
    private val dir = File(ctx.filesDir, "sd15")
    private val io = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var generator: ImageGenerator? = null

    val installed get() = File(dir, ".ok").exists()

    suspend fun install(zip: File) = withContext(io) {
        unzip(zip, dir)
        zip.delete()
        requireNotNull(findModelDir(dir)) { "El paquete no contiene pesos .bin" }
        File(dir, ".ok").createNewFile()
    }

    /** Genera paso a paso para poder mostrar progreso y cancelar entre pasos. */
    suspend fun generate(prompt: String, seed: Int, onStep: (Int) -> Unit): Bitmap = withContext(io) {
        val g = generator ?: ImageGenerator.createFromOptions(
            ctx, ImageGenerator.ImageGeneratorOptions.builder().setImageGeneratorModelDirectory(findModelDir(dir)!!.path).build(),
        ).also { generator = it }
        g.setInputs(prompt, ART_STEPS, seed)
        var last: com.google.mediapipe.tasks.vision.imagegenerator.ImageGeneratorResult? = null
        for (i in 0 until ART_STEPS) {
            ensureActive()
            last = g.execute(i == ART_STEPS - 1) // solo el último paso decodifica la imagen
            onStep(i + 1)
        }
        BitmapExtractor.extract(last!!.generatedImage())
    }

    suspend fun release() = withContext(io) { generator?.close(); generator = null }

    suspend fun delete() = withContext(io) { generator?.close(); generator = null; dir.deleteRecursively() }
}

// ---------- voz: dictado y lectura en voz alta, del propio sistema ----------

class Speech(ctx: Context, private val onVoiceError: (String) -> Unit) {
    private val app = ctx.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val pending = mutableListOf<Pair<String, String>>()
    private var recognizer: SpeechRecognizer? = null
    private var recognitionSession = 0L

    /** Texto del mensaje que se está leyendo (para el botón de cada burbuja). */
    var speaking by mutableStateOf<String?>(null); private set
    var listening by mutableStateOf(false); private set
    /** Nivel del micrófono 0..1 para animar el núcleo. */
    var level by mutableFloatStateOf(0f); private set
    /** Hay voz sonando (lectura de un mensaje o del modo conversación). */
    var talking by mutableStateOf(false); private set

    private var streamed = 0
    private var synthesisLocale: Locale? = null
    private var localVoice = false
    private var onStreamDone: (() -> Unit)? = null

    private fun engine(): TextToSpeech = tts ?: TextToSpeech(app) { status ->
        main.post {
            ttsReady = status == TextToSpeech.SUCCESS
            val waiting = pending.toList()
            pending.clear()
            if (ttsReady) waiting.forEach { (t, id) -> queue(t, id) }
            else {
                voiceUnavailable()
                finished(STREAM_END)
            }
        }
    }.apply {
        tts = this
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = main.post { finished(id) }.let {}
            @Deprecated("API antigua") override fun onError(id: String?) = main.post { finished(id) }.let {}
        })
    }

    private fun finished(id: String?) {
        if (id == STREAM_END) { talking = false; onStreamDone?.invoke().also { onStreamDone = null } }
        else if (id != null && id == speaking) { speaking = null; talking = false }
    }

    private fun voiceUnavailable() {
        speaking = null; talking = false
        onVoiceError(AppLanguage.localizedContext(app).getString(R.string.tts_download))
    }

    private fun queue(text: String, id: String): Boolean {
        val t = engine()
        if (!ttsReady) { pending += text to id; return true }
        val locale = AppLanguage.current(app).locale
        if (synthesisLocale != locale) {
            val voice = t.voices.orEmpty().filter {
                it.locale.language == locale.language && !it.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
            }.maxWithOrNull(compareBy<android.speech.tts.Voice> { it.locale == locale }.thenBy { it.quality })
            localVoice = voice != null && t.setVoice(voice) == TextToSpeech.SUCCESS
            synthesisLocale = locale
            if (!localVoice) voiceUnavailable()
        }
        if (!localVoice) {
            if (id == STREAM_END) finished(id)
            else { speaking = null; talking = false }
            return false
        }
        // shortcut: TextToSpeech corta a ~4000 caracteres por frase; las respuestas en streaming van por frases y no llegan
        val queued = t.speak(text.take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_ADD, null, id) == TextToSpeech.SUCCESS
        if (!queued) finished(id)
        return queued
    }

    /** Lee (o deja de leer) un mensaje completo. */
    fun toggleSpeak(text: String) {
        if (speaking == text) return stopSpeaking()
        stopSpeaking()
        speaking = text; talking = true
        queue(speakable(text), text)
    }

    /** Modo conversación: lee las frases completas según llegan; [final] lee el resto y llama a [onDone] al acabar. */
    fun speakStream(text: String, final: Boolean, onDone: () -> Unit = {}) {
        val end = if (final) text.length else lastSentenceEnd(text)
        if (end > streamed) {
            talking = queue(speakable(text.substring(streamed, end)), "part") || talking
            streamed = end
        }
        if (final) {
            streamed = 0
            onStreamDone = onDone
            if (talking) queue(" ", STREAM_END) else finished(STREAM_END)
        }
    }

    fun stopSpeaking() {
        tts?.stop(); pending.clear()
        speaking = null; talking = false; streamed = 0; onStreamDone = null
    }

    /**
     * Usa solo el reconocedor local de Android. [onFinal] recibe la frase completa o una cadena vacía.
     */
    fun toggleListen(onText: (String) -> Unit, onError: (String) -> Unit, onFinal: (String) -> Unit = {}) {
        if (listening) { recognizer?.stopListening(); return }
        val context = AppLanguage.localizedContext(app)
        if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(app)) {
            return onError(context.getString(R.string.speech_unavailable))
        }
        val session = ++recognitionSession
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(app).apply {
            setRecognitionListener(object : RecognitionListener {
                fun first(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                override fun onPartialResults(b: Bundle?) {
                    if (session == recognitionSession) first(b)?.takeIf { it.isNotBlank() }?.let(onText)
                }
                override fun onResults(b: Bundle?) {
                    if (session != recognitionSession) return
                    listening = false; level = 0f
                    val t = first(b).orEmpty()
                    if (t.isNotBlank()) onText(t)
                    onFinal(t)
                }
                override fun onError(error: Int) {
                    if (session != recognitionSession) return
                    listening = false; level = 0f
                    when {
                        error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                            onError(context.getString(R.string.speech_download))
                        error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> onFinal("")
                        error != SpeechRecognizer.ERROR_CLIENT -> onError(context.getString(R.string.speech_error, error))
                    }
                }
                override fun onRmsChanged(rms: Float) {
                    if (session == recognitionSession) level = ((rms + 2f) / 12f).coerceIn(0f, 1f)
                }
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, AppLanguage.current(app).locale.toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true))
        }
        listening = true
    }

    fun stopListening() { recognitionSession++; recognizer?.cancel(); listening = false; level = 0f }

    fun shutdown() { tts?.shutdown(); recognizer?.destroy() }

    private companion object { const val STREAM_END = "kylqex-stream-end" }
}

/** Índice justo después de la última frase terminada (. ! ? : o salto de línea), o 0 si no hay ninguna. */
fun lastSentenceEnd(text: String): Int =
    Regex("[.!?…:](\\s|$)|\\n").findAll(text).lastOrNull()?.let { it.range.first + 1 } ?: 0

// ---------- notas de voz (WAV 16 kHz mono, lo que entienden los modelos con oído) ----------

class VoiceRecorder {
    var recording by androidx.compose.runtime.mutableStateOf(false); private set
    private var thread: Thread? = null
    private var file: File? = null

    @android.annotation.SuppressLint("MissingPermission") // el permiso de micrófono se pide antes en la UI
    fun start(dir: File) {
        val rate = 16_000
        val min = android.media.AudioRecord.getMinBufferSize(rate, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT)
        val rec = android.media.AudioRecord(android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION, rate,
            android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, min * 4)
        val out = File(dir, "voz-${System.currentTimeMillis()}.wav").also { file = it }
        recording = true
        rec.startRecording()
        thread = Thread {
            java.io.RandomAccessFile(out, "rw").use { f ->
                f.setLength(0); f.write(ByteArray(44)) // la cabecera se rellena al terminar
                val buf = ByteArray(min)
                // shortcut: máximo 60 s; los modelos móviles no procesan audios más largos de una vez
                while (recording && f.length() < 44 + rate * 2 * 60) { val n = rec.read(buf, 0, buf.size); if (n > 0) f.write(buf, 0, n) }
                rec.stop(); rec.release()
                f.seek(0); f.write(wavHeader((f.length() - 44).toInt(), rate))
            }
        }.apply { start() }
    }

    /** Termina y devuelve la ruta del WAV (o null si no se grabó nada útil). */
    fun stop(): String? {
        recording = false
        thread?.join(2000); thread = null
        return file?.takeIf { it.length() > 44 + 16_000 }?.path ?: file?.delete().let { null }
    }
}

fun wavHeader(dataBytes: Int, rate: Int): ByteArray = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
    put("RIFF".toByteArray()); putInt(36 + dataBytes); put("WAVE".toByteArray())
    put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(rate); putInt(rate * 2); putShort(2); putShort(16)
    put("data".toByteArray()); putInt(dataBytes)
}.array()
