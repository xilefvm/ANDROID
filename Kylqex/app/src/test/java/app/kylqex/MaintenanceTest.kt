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

/** Pruebas de mantenimiento: limpieza de caché y lectura de versiones nuevas. */
@RunWith(RobolectricTestRunner::class)
class MaintenanceTest {
    private lateinit var ctx: Context
    private val day = 86_400_000L

    @Before fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        ctx.cacheDir.deleteRecursively(); ctx.cacheDir.mkdirs()
        ctx.filesDir.deleteRecursively()
    }

    @After fun tearDown() {
        ctx.cacheDir.deleteRecursively()
        ctx.filesDir.deleteRecursively()
    }

    @Test fun orphanFilesAreOnlyOldUnreferencedFiles() {
        val now = 10 * day
        val old = File(ctx.cacheDir, "viejo").apply { writeText("x"); setLastModified(now - 2 * day) }
        val reciente = File(ctx.cacheDir, "reciente").apply { writeText("x"); setLastModified(now - 10) }
        val usado = File(ctx.cacheDir, "usado").apply { writeText("x"); setLastModified(now - 2 * day) }
        val carpeta = File(ctx.cacheDir, "carpeta").apply { mkdirs() }

        val result = orphanFiles(listOf(old, reciente, usado, carpeta), setOf(usado.path), now)

        assertEquals(listOf(old), result)
    }

    @Test fun cleanupRemovesOldCachesAndKeepsRecentOnes() {
        val old = File(ctx.cacheDir, "modelo-viejo").apply { writeText("abcd"); setLastModified(System.currentTimeMillis() - 10 * day) }
        val recent = File(ctx.cacheDir, "modelo-reciente").apply { writeText("abcd"); setLastModified(System.currentTimeMillis()) }

        val freed = cleanup(ctx)

        assertFalse(old.exists())
        assertTrue(recent.exists())
        assertTrue(freed >= 4)
        assertEquals(freed, Store(ctx).prefs.getLong("cleaned_bytes", -1))
    }

    @Test fun newerReleaseNeedsTheExpectedAssetUrl() {
        val url = "https://github.com/xilefvm/ANDROID/releases/download/v9/Kylqex.apk"
        val json = """{"tag_name":"v9","assets":[{"name":"Kylqex.apk","browser_download_url":"$url"}]}"""
        assertEquals(9 to url, newerRelease(json, current = 3))
        assertNull(newerRelease(json, current = 9))
    }

    @Test fun newerReleaseRejectsUnexpectedUrlsAndBadJson() {
        val evil = """{"tag_name":"v9","assets":[{"name":"Kylqex.apk","browser_download_url":"https://evil.example/a.apk"}]}"""
        assertNull(newerRelease(evil, current = 3))
        assertNull(newerRelease("no es json", current = 3))
        assertNull(newerRelease("""{"tag_name":"latest"}""", current = 3))
    }
}
