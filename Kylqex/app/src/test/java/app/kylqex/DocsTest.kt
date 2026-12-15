package app.kylqex

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Pruebas de importación de documentos: texto, Word y errores. */
@RunWith(RobolectricTestRunner::class)
class DocsTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private fun docx(body: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(body.toByteArray())
            zip.closeEntry()
        }
        return bytes.toByteArray()
    }

    @Test fun wordTextKeepsParagraphsAndDecodesEntities() {
        val xml = "<w:p><w:r><w:t>Hola &amp; adi&#xF3;s</w:t></w:r></w:p><w:p><w:r><w:t>Segunda</w:t></w:r></w:p>"
        val text = docxText(ByteArrayInputStream(docx(xml)))
        assertTrue(text.contains("Hola & adi"))
        assertTrue(text.contains("\nSegunda"))
    }

    @Test fun wordFileWithoutDocumentXmlIsAnError() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip -> zip.putNextEntry(ZipEntry("otro.xml")); zip.write("x".toByteArray()); zip.closeEntry() }
        val error = runCatching { docxText(ByteArrayInputStream(bytes.toByteArray())) }.exceptionOrNull()
        assertTrue(error is DocException)
    }

    @Test fun plainTextIsImportedToPrivateStorage() {
        val source = File(ctx.cacheDir, "nota.txt").apply { writeText("Una nota suficientemente larga para importarla.") }
        val (path, name) = importDoc(ctx, android.net.Uri.fromFile(source))
        assertEquals("documento", name)
        assertTrue(File(path).readText().startsWith("Una nota"))
        assertTrue(path.startsWith(File(ctx.filesDir, "docs").path))
        source.delete()
    }

    @Test fun tooShortTextIsRejectedAsEmpty() {
        val source = File(ctx.cacheDir, "corto.txt").apply { writeText("hola") }
        val error = runCatching { importDoc(ctx, android.net.Uri.fromFile(source)) }.exceptionOrNull()
        assertTrue(error is DocException)
        source.delete()
    }

    @Test fun retrieveKeepsTheMostRelevantChunksInDocumentOrder() {
        val chunks = listOf("gatos y perros " .repeat(60), "precio final: 45 euros " .repeat(60), "tiempo libre " .repeat(60))
        val picked = retrieve("cuál es el precio final", chunks, budget = chunks[1].length + 10)
        assertEquals(listOf(chunks[1]), picked)
    }
}
