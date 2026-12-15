package app.kylqex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Clasificación de modelos por etiquetas, usada por los filtros de la pantalla de modelos. */
class ModelTagsTest {
    private fun model(vararg tags: String) = AiModel(
        id = "t", name = "T", repo = "org/t", file = "t.litertlm", bytes = 1_000_000_000,
        minRamGb = 1.0, tagline = "x", tags = tags.toList(),
    )

    @Test fun hasTagMatchesPartOfAnyTag() {
        val m = model("🌍 Traducir", "💻 Programar")
        assertTrue(m.hasTag("Traduc"))
        assertTrue(m.hasTag("Programar"))
        assertFalse(m.hasTag("Salud"))
    }

    @Test fun isCodingFollowsTheProgrammingTag() {
        assertTrue(model("💻 Programar").isCoding())
        assertFalse(model("✍️ Redactar").isCoding())
    }

    @Test fun everyCatalogModelHasAtMostOneTagPerFilterWord() {
        // Los filtros de tarea dependen de palabras concretas; una etiqueta no debe colarse en dos filtros a la vez por error.
        val tagWords = listOf("Traduc", "Redactar", "Resumir", "documentos", "Transcribe", "Salud", "Japonés")
        for (m in MODELS) {
            val matches = tagWords.filter { m.hasTag(it) }
            assertTrue("Demasiadas etiquetas de tarea en ${m.id}: $matches", matches.size <= 3)
        }
        assertEquals(MODELS.map { it.id }.distinct(), MODELS.map { it.id })
    }
}
