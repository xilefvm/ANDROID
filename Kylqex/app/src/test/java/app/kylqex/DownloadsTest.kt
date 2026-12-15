package app.kylqex

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Pruebas de [Downloads] sobre archivos reales; no usa el DownloadManager del sistema. */
@RunWith(RobolectricTestRunner::class)
class DownloadsTest {
    private lateinit var ctx: Context
    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var downloads: Downloads

    // Modelo de prueba pequeño: 5 bytes, así que el archivo cabe en cualquier disco de test.
    private val model = AiModel(
        id = "prueba", name = "Prueba", repo = "org/prueba", file = "prueba.litertlm", bytes = 5,
        minRamGb = 1.0, tagline = "test", sha256 = HELLO_SHA,
    )

    @Before fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        prefs = ctx.getSharedPreferences("test", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        downloads = Downloads(ctx, prefs)
        downloads.file(model).parentFile?.mkdirs()
    }

    @After fun tearDown() {
        downloads.file(model).delete()
        prefs.edit().clear().commit()
    }

    private fun writeModel(content: String) = downloads.file(model).writeText(content)

    @Test fun registeredDownloadIsReadyAndKeepsItsHash() {
        writeModel("hello")
        downloads.registerLocal(model, HELLO_SHA)

        assertTrue(downloads.isReady(model))
        assertTrue(downloads.downloaded(model))
        assertEquals(HELLO_SHA, downloads.installedSha(model))
        assertEquals(5L, downloads.installedSize(model))
        assertFalse(downloads.hasUpdate(model))
    }

    @Test fun nothingIsReadyBeforeAnyDownloadFinishes() {
        assertFalse(downloads.isReady(model))
        assertFalse(downloads.downloaded(model))
        assertNull(downloads.activeId(model))
        assertNull(downloads.progress(model))
    }

    @Test fun verifyAcceptsTheExpectedHashAndAdoptsIt() {
        writeModel("hello")
        downloads.registerLocal(model, HELLO_SHA)
        assertTrue(downloads.verify(model))
        assertTrue(downloads.file(model).isFile)
    }

    @Test fun verifyDeletesAFileWhoseHashDoesNotMatch() {
        writeModel("bytes distintos")
        downloads.registerLocal(model, HELLO_SHA)
        assertFalse(downloads.verify(model))
        assertFalse(downloads.file(model).exists())
        assertFalse(downloads.isReady(model))
    }

    @Test fun sizeMismatchMeansNotDownloaded() {
        writeModel("hi")
        downloads.registerLocal(model, HELLO_SHA)
        assertFalse(downloads.downloaded(model))
        assertFalse(downloads.isReady(model))
    }

    @Test fun newerServerHashCountsAsAnUpdate() {
        writeModel("hello")
        downloads.registerLocal(model, HELLO_SHA)
        assertTrue(downloads.hasUpdate(model.copy(sha256 = "otra-huella")))
    }

    @Test fun cancelStopsAnActiveDownloadAndRemovesItsFileAndRecords() {
        writeModel("parc")
        prefs.edit().putLong("dl_prueba", 42L).putBoolean("ok_prueba", true).commit()
        downloads.cancel(model)
        assertFalse(downloads.file(model).exists())
        assertNull(downloads.activeId(model))
        assertFalse(prefs.getBoolean("ok_prueba", false))
    }

    @Test fun cancelWithoutAnActiveDownloadLeavesTheFileAlone() {
        writeModel("hello")
        downloads.registerLocal(model, HELLO_SHA)
        downloads.cancel(model)
        assertTrue(downloads.file(model).isFile)
        assertTrue(downloads.isReady(model))
    }

    @Test fun sha256MatchesKnownVector() {
        val f = File(ctx.cacheDir, "hash.txt").apply { writeText("hello") }
        assertEquals(HELLO_SHA, sha256(f))
        f.delete()
    }

    private companion object {
        const val HELLO_SHA = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"
    }
}
