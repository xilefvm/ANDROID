package app.kylqex

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Motor LiteRT-LM real. Necesita un dispositivo con el modelo Qwen3-0.6B ya descargado en la app;
 * si falta, los tests se saltan en lugar de fallar.
 */
@RunWith(AndroidJUnit4::class)
class LlmDeviceTest {
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = ctx.getSharedPreferences("llm-device-test", Context.MODE_PRIVATE)
    private val model = File(ctx.getExternalFilesDir("models"), "Qwen3-0.6B.litertlm")
    private lateinit var llm: Llm

    @Before
    fun setUp() {
        Assume.assumeTrue("Falta el modelo de prueba ${model.name}", model.isFile)
        prefs.edit().clear().commit()
        llm = Llm(ctx.cacheDir.path, PhoneTools(), prefs)
    }

    @After
    fun tearDown() {
        if (::llm.isInitialized) runBlocking { llm.unload() }
        prefs.edit().clear().commit()
    }

    private fun loadCpu() = runBlocking {
        llm.load(model.path, vision = false, audio = false, preferGpu = false, canSpeculate = false)
    }

    @Test
    fun loadsOnCpuAndAnswersAPrompt() {
        loadCpu()
        assertEquals(model.path, llm.loadedPath)
        assertEquals("CPU", llm.backend)

        val answer = runBlocking {
            llm.newConversation("Responde con una sola palabra.", emptyList(), useTools = false)
            llm.send("Di hola.").toList().joinToString("")
        }
        assertTrue("La respuesta llegó vacía", answer.isNotBlank())
    }

    @Test
    fun gpuRequestEitherWorksOrFallsBackWithoutLeavingCrashMarkers() {
        runBlocking {
            llm.load(model.path, vision = false, audio = false, preferGpu = true, canSpeculate = false)
        }
        assertTrue("Backend inesperado: ${llm.backend}", llm.backend == "GPU" || llm.backend == "CPU")
        val stuckMarkers = prefs.all.filterKeys { it.startsWith("gpu_failed_at_") }
        assertTrue("Quedaron marcas de fallo tras una carga correcta: $stuckMarkers", stuckMarkers.isEmpty())
    }

    @Test
    fun unloadReleasesTheModel() {
        loadCpu()
        runBlocking { llm.unload() }
        assertNull(llm.loadedPath)
    }

    @Test
    fun reloadingTheSameModelIsANoOp() {
        loadCpu()
        loadCpu()
        assertEquals(model.path, llm.loadedPath)
    }

    @Test
    fun missingModelFailsAndLeavesNothingLoaded() {
        val result = runBlocking {
            runCatching {
                llm.load("${ctx.cacheDir}/no-existe.litertlm", vision = false, audio = false, preferGpu = false, canSpeculate = false)
            }
        }
        assertTrue("Cargar un archivo inexistente debería fallar", result.isFailure)
        assertNull(llm.loadedPath)
    }

    @Test
    fun classifierAnswersWithAKnownAssistantOrNothing() {
        loadCpu()
        val id = runBlocking { llm.classifyAssistant("Escribe una función en Kotlin que ordene una lista") }
        assertTrue("Respuesta fuera de los asistentes: $id", id == null || PRESETS.any { it.id == id })
    }

    @Test
    fun stopDuringGenerationKeepsTheModelLoaded() {
        loadCpu()
        runBlocking {
            llm.newConversation("Eres útil.", emptyList(), useTools = false)
            llm.stop()
        }
        assertFalse(llm.loadedPath.isNullOrEmpty())
    }
}
