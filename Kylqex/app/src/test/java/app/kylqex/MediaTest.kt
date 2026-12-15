package app.kylqex

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Utilidades de imágenes, modelos comprimidos y voz que no dependen del motor de generación. */
@RunWith(RobolectricTestRunner::class)
class MediaTest {
    private lateinit var app: Application
    private lateinit var workDir: File

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.filesDir.deleteRecursively()
        workDir = File(app.cacheDir, "media-test").apply { deleteRecursively(); mkdirs() }
    }

    @After fun tearDown() {
        app.filesDir.deleteRecursively()
        workDir.deleteRecursively()
    }

    private fun zip(target: File, vararg entries: Pair<String, String>) {
        ZipOutputStream(FileOutputStream(target)).use { out ->
            entries.forEach { (name, body) ->
                out.putNextEntry(ZipEntry(name))
                out.write(body.toByteArray())
                out.closeEntry()
            }
        }
    }

    @Test fun unzipExtractsNestedFilesIntoTheTargetFolder() {
        val archive = File(workDir, "modelo.zip")
        zip(archive, "carpeta/pesos.bin" to "datos", "carpeta/config.json" to "{}")
        val dest = File(workDir, "salida")

        unzip(archive, dest)

        assertEquals("datos", File(dest, "carpeta/pesos.bin").readText())
        assertTrue(File(dest, "carpeta/config.json").isFile)
    }

    @Test fun unzipRejectsEntriesThatEscapeTheFolder() {
        val archive = File(workDir, "malicioso.zip")
        zip(archive, "../fuera.txt" to "no debería salir")
        try {
            unzip(archive, File(workDir, "dentro"))
            fail("Un zip con rutas que salen de la carpeta debe rechazarse")
        } catch (expected: IllegalArgumentException) {
            assertFalse(File(workDir, "fuera.txt").exists())
        }
    }

    @Test fun findModelDirReturnsTheFolderWithTheWeights() {
        val dir = File(workDir, "modelo").apply { mkdirs() }
        File(dir, "sub").mkdirs()
        File(dir, "sub/unet.bin").writeText("x")

        assertEquals(File(dir, "sub").path, findModelDir(dir)?.path)
        assertEquals(null, findModelDir(File(workDir, "vacio").apply { mkdirs() }))
    }

    @Test fun installingAnImageModelMarksItAsReadyAndDeletingRemovesIt() {
        val generator = ImageGen(app)
        assertFalse(generator.installed)

        val archive = File(workDir, "sd15.zip")
        zip(archive, "sd15/unet.bin" to "pesos", "sd15/vocab.json" to "{}")
        kotlinx.coroutines.runBlocking { generator.install(archive) }

        assertTrue(generator.installed)
        assertFalse("El zip temporal debe borrarse tras instalar", archive.exists())

        kotlinx.coroutines.runBlocking { generator.delete() }
        assertFalse(generator.installed)
    }

    @Test fun installingAnArchiveWithoutWeightsFails() {
        val generator = ImageGen(app)
        val archive = File(workDir, "sin-pesos.zip")
        zip(archive, "readme.txt" to "nada")
        val error = runCatching { kotlinx.coroutines.runBlocking { generator.install(archive) } }.exceptionOrNull()
        assertTrue("Sin pesos .bin debe fallar", error is IllegalArgumentException || error is IllegalStateException)
        assertFalse(generator.installed)
    }

    @Test fun savedBitmapIsWrittenInsideTheImagesFolder() {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val path = saveBitmap(app, bitmap)
        assertTrue(path.startsWith(imagesDir(app).path))
        assertTrue(path.endsWith(".png"))
        assertTrue(File(path).length() > 0)
    }

    @Test fun jpegFormatIsUsedWhenRequested() {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        assertTrue(saveBitmap(app, bitmap, Bitmap.CompressFormat.JPEG).endsWith(".jpg"))
    }

    @Test fun lastSentenceEndFindsTheLatestBoundary() {
        assertEquals(0, lastSentenceEnd("sin final"))
        assertEquals(5, lastSentenceEnd("Hola. Qué tal"))
        assertEquals(20, lastSentenceEnd("Hola. Qué tal? Bien. Y tú"))
        assertEquals(5, lastSentenceEnd("Hola.\nsigue"))
    }

    @Test fun wavHeaderDescribesMonoPcm16() {
        val header = ByteBuffer.wrap(wavHeader(dataBytes = 320, rate = 16_000)).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(44, wavHeader(320, 16_000).size)
        assertEquals("RIFF", String(wavHeader(320, 16_000).copyOfRange(0, 4)))
        assertEquals(36 + 320, header.getInt(4))
        assertEquals(1, header.getShort(22).toInt())          // mono
        assertEquals(16_000, header.getInt(24))               // frecuencia
        assertEquals(16, header.getShort(34).toInt())         // 16 bits
        assertEquals(320, header.getInt(40))                  // bytes de datos
    }
}
