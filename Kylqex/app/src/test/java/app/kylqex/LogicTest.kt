package app.kylqex

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test fun incompleteAndEmptyDownloadsAreRejectedBeforeVerification() {
        assertTrue(validDownloadSize(614_000_000, 614_000_000))
        assertEquals(false, validDownloadSize(613_999_999, 614_000_000))
        assertEquals(false, validDownloadSize(0, 0))
    }

    @Test fun optionalAccelerationNeedsFreeMemoryBeyondTheModel() {
        val mib = 1024L * 1024
        val model = 600 * mib
        assertTrue(hasModelMemory(1_100 * mib, 256 * mib, model))
        assertEquals(false, hasModelMemory(1_100 * mib, 256 * mib, model, 512 * mib))
        assertEquals(false, hasModelMemory(800 * mib, 256 * mib, model))
        assertTrue(hasModelMemory(4_000 * mib, 384 * mib, 2_400 * mib, 512 * mib))
    }

    @Test fun recommendsByRam() {
        assertEquals(null, recommend(2.0))
        assertEquals("qwen3-0.6b", recommend(2.8)?.id)   // móvil de 3 GB
        assertEquals("qwen3-0.6b", recommend(3.7)?.id)
        assertEquals("qwen3-0.6b", recommend(11.3)?.id)
        assertEquals("gemma4-e2b", recommend(11.3, MODELS.filter { it.vision })?.id)
        assertEquals(Fit.HEAVY, fit(MODELS.last(), 5.0))
    }

    @Test fun stripsThinking() {
        assertEquals("Hola", cleanGeneratedText("<think>razono</think>Hola"))
        assertEquals("", cleanGeneratedText("<think>a medias"))
        assertEquals("Hola ", cleanGeneratedText("Hola <thi", streaming = true))
    }

    @Test fun cleansModelFormattingWithoutChangingCode() {
        assertEquals("H₂O, (1) / (2), 3 × 4", cleanGeneratedText(
            """{{/text{H}}}₂O, \(\frac{1}{2}\), 3 \times 4<|im_end|>"""
        ))
        assertEquals("Agua: ", cleanGeneratedText("Agua: {{/text{H}", streaming = true))
        assertEquals("Agua: H", cleanGeneratedText("Agua: {{/text{H}"))
        val source = "```xml\n<think>literal</think>{{/text{H}}}\n```"
        assertEquals(source, cleanGeneratedText(source))
        assertEquals("Cuesta $20.", cleanGeneratedText("Cuesta $20."))
    }

    @Test fun rebuildsOnlyRecentHistoryStartingWithUser() {
        val history = listOf(Msg(true, "a".repeat(900)), Msg(false, "b"),
            Msg(true, "c"), Msg(false, "d"))
        assertEquals(history.takeLast(2), recentModelHistory(history, charBudget = 300))
    }

    @Test fun parsesMarkdown() {
        val blocks = parseMarkdown("# Título\n- uno **dos**\n```kotlin\nval x = 1\n```\nfin", Color.White)
        assertEquals(3, blocks.size)
        val first = (blocks[0] as Block.Text).text.text
        assertTrue(first.startsWith("Título\n•  uno dos"))
        assertEquals("val x = 1", (blocks[1] as Block.Code).code)
    }

    @Test fun laysOutNumberedAndNestedBullets() {
        val text = (parseMarkdown("1. **Primer**\n   a) Detall\n   b. Exemple\n   - Nota\n2) Segon\n3.14 continua", Color.White).single() as Block.Text).text
        assertEquals("1.  Primer\na)  Detall\nb.  Exemple\n•  Nota\n2)  Segon\n3.14 continua", text.text)
        assertEquals(5, text.paragraphStyles.size)
        assertTrue(text.paragraphStyles[1].item.textIndent!!.firstLine.value > text.paragraphStyles[0].item.textIndent!!.firstLine.value)
        assertEquals("1. Primer\n2. ", appendListMarker("1. Primer", ordered = true))
        assertEquals("Resum\n- ", appendListMarker("Resum\n", ordered = false))
        assertEquals("•  Nota", formatDraftLists("- Nota", Color.White).text)
    }

    @Test fun removesModelArtifactsWithoutLosingExponentsOrCode() {
        assertEquals("Hola\nx² + y⁻³ \"sí\"\n`x^2`", cleanGeneratedText(
            "<start_of_turn>model\n^\n\u001B[31mHola\u001B[0m\nx^2 + y^{-3} \"sí\"\uFFFD\n`x^2`<end_of_turn>"
        ))
    }

    @Test fun stripsQuoteMarkersOnlyFromTheStartOfProseLines() {
        assertEquals("Hola\n1. Primer\n   a) Detall\n`x` > 0\n>= 2\n```\n> literal\n```", cleanGeneratedText(
            "> Hola\n>> 1. Primer\n   > a) Detall\n`x` > 0\n>= 2\n```\n> literal\n```"
        ))
    }

    @Test fun parsesTables() {
        val md = "Comparativa:\n| Modelo | RAM |\n|:---|---:|\n| **Qwen** | 4 GB |\n| Gemma |\nFin"
        val blocks = parseMarkdown(md, Color.White)
        assertEquals(3, blocks.size)
        val t = blocks[1] as Block.Table
        assertEquals(listOf("Modelo", "RAM"), t.header.map { it.text })
        assertEquals(listOf("Qwen", "4 GB"), t.rows[0].map { it.text })
        assertEquals(listOf("Gemma", ""), t.rows[1].map { it.text }) // filas cortas se rellenan
        assertEquals("Fin", (blocks[2] as Block.Text).text.text)
    }

    @Test fun unzipFindsModelAndBlocksZipSlip() {
        val tmp = kotlin.io.path.createTempDirectory().toFile()
        fun zip(vararg entries: String) = java.io.File(tmp, "m${entries.size}.zip").also { f ->
            java.util.zip.ZipOutputStream(f.outputStream()).use { z ->
                entries.forEach { z.putNextEntry(java.util.zip.ZipEntry(it)); z.write(1); z.closeEntry() }
            }
        }
        val out = java.io.File(tmp, "out")
        unzip(zip("sd15/bins/unet.bin", "sd15/bins/vae.bin"), out)
        assertEquals(java.io.File(out, "sd15/bins").canonicalPath, findModelDir(out)!!.canonicalPath)
        val bad = runCatching { unzip(zip("ok.bin", "../evil.bin", "x.bin"), out) }
        assertTrue(bad.isFailure)
        assertTrue(!java.io.File(tmp, "evil.bin").exists())
        tmp.deleteRecursively()
    }

    @Test fun speakableStripsMarkdown() {
        assertEquals("Hola mundo fin", speakable("**Hola** `mundo`\n```\ncode\n```\nfin"))
    }

    @Test fun calculatorIsExact() {
        assertEquals(53.5, evalMath("(12.5*3)+4^2"), 1e-9)
        assertEquals(-4.0, evalMath("-(2+2)"), 1e-9)
        assertEquals(512.0, evalMath("2^3^2"), 1e-9) // potencia asociativa a la derecha
        assertEquals(2.5, evalMath("10 ÷ 4"), 1e-9)
        assertEquals(0.3, evalMath("0,1+0,2"), 1e-9)
        assertEquals("15", formatNumber(evalMath("10+5")))
        assertTrue(runCatching { evalMath("2+") }.isFailure)
        assertTrue(runCatching { evalMath("(1+2") }.isFailure)
    }

    @Test fun chunksCoverTextWithOverlap() {
        val text = (1..60).joinToString(" ") { "Frase número $it del documento de prueba." }
        val parts = chunk(text, size = 300, overlap = 50)
        assertTrue(parts.size > 5)
        assertTrue(parts.all { it.length <= 300 })
        assertTrue(parts.last().contains("número 60"))
        assertEquals(listOf("corto"), chunk("corto"))
    }

    @Test fun retrieveFindsRelevantChunk() {
        val chunks = listOf(
            "El contrato de alquiler empieza el 1 de marzo y dura doce meses.",
            "La fianza es de dos mensualidades y se devuelve al terminar.",
            "Las mascotas están permitidas si son pequeñas.",
        ) + List(30) { "Texto de relleno sin relación número $it con nada importante aquí." }
        val got = retrieve("¿Cuánto es la fianza?", chunks, budget = 120)
        assertEquals(listOf(chunks[1]), got)
        assertTrue(retrieve("¿se permiten mascotas?", chunks, budget = 120).first().contains("mascotas"))
        assertEquals(chunks.take(2), retrieve("resume", chunks, budget = 130)) // resumen: desde el principio
        assertEquals(chunks.take(2), retrieve("x", chunks.take(2), budget = 6000)) // cabe entero
    }

    @Test fun docxExtractsParagraphs() {
        val bytes = java.io.ByteArrayOutputStream().also { out ->
            java.util.zip.ZipOutputStream(out).use { z ->
                z.putNextEntry(java.util.zip.ZipEntry("word/document.xml"))
                z.write("<w:document><w:body><w:p><w:r><w:t>Hola &amp; adiós</w:t></w:r></w:p><w:p><w:r><w:t>Segunda</w:t></w:r></w:p></w:body></w:document>".toByteArray())
                z.closeEntry()
            }
        }.toByteArray()
        assertEquals("Hola & adiós\nSegunda\n", docxText(bytes.inputStream()))
    }

    @Test fun sentenceEndsForStreamingSpeech() {
        assertEquals(0, lastSentenceEnd("Hola qué tal"))
        assertEquals(5, lastSentenceEnd("Hola. qué tal"))
        assertEquals(5, lastSentenceEnd("Vale!\nY lue"))
        assertEquals(0, lastSentenceEnd("Cuesta 3.5 euros")) // el punto decimal no corta
    }

    @Test fun promptBuilderAndScore() {
        assertEquals(0, promptScore(emptyMap()))
        val v = mapOf("role" to "un chef", "task" to "dame una receta.", "format" to "una lista")
        assertEquals(60, promptScore(v))
        assertEquals("Actúa como un chef.\n\nTu tarea: dame una receta.\n\nFormato de la respuesta: una lista.", buildPrompt(v))
        assertEquals(100, promptScore(PROMPT_PARTS.associate { it.key to "x" }))
        assertTrue(PROMPT_TEMPLATES.values.all { promptScore(it) >= 80 })
    }
}
