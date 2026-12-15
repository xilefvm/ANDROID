package app.kylqex

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/** Decodificación de fotos con ImageDecoder del sistema (no disponible en Robolectric). */
@RunWith(AndroidJUnit4::class)
class MediaDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val photo = File(ctx.cacheDir, "foto-prueba.png")

    @Before
    fun setUp() {
        FileOutputStream(photo).use { Bitmap.createBitmap(2048, 1024, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @After
    fun tearDown() {
        photo.delete()
    }

    @Test
    fun importedPhotoIsReducedToAtMost1024PixelsAndStoredPrivately() {
        val saved = importImage(ctx, Uri.fromFile(photo))

        assertTrue(saved.startsWith(imagesDir(ctx).path))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(saved, bounds)
        assertEquals(1024, bounds.outWidth)
        assertEquals(512, bounds.outHeight)
    }
}
