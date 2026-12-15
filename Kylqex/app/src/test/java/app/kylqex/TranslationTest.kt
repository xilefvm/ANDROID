package app.kylqex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationTest {
    @Test fun recognizesMixedLanguageRequestWithoutAlteringTheSource() {
        val request = parseTranslationRequest("Tradueixme al Italiano (Hola, soc en Felix)")
        assertEquals(TranslationRequest("Italian", "Hola, soc en Felix"), request)
        assertTrue(request?.modelPrompt()?.endsWith("Target language: \"Italian\"\nSource text (JSON string): \"Hola, soc en Felix\"\nTranslation:") == true)
    }

    @Test fun acceptsSpanishCatalanAndEnglishCommands() {
        assertEquals(TranslationRequest("Italian", "Hola, soy Félix"),
            parseTranslationRequest("Tradúceme al italiano: Hola, soy Félix"))
        assertEquals(TranslationRequest("Italian", "Bon dia, Félix (arribo a les 8)"),
            parseTranslationRequest("Tradueix-me això a l’italià (Bon dia, Félix (arribo a les 8))"))
        assertEquals(TranslationRequest("Catalan", "Hello, Felix"),
            parseTranslationRequest("Translate into Catalan\nHello, Felix"))
    }

    @Test fun keepsContextForRequestsWithoutAnExplicitSource() {
        assertNull(parseTranslationRequest("Tradueix-ho a l’italià"))
        assertNull(parseTranslationRequest("Per què l’italià s'assembla al català?"))
        assertNull(parseTranslationRequest("Traduce al italiano:"))
        assertTrue(systemPrompt("Corrige este correo.", DEFAULT_PROFILES[1], tools = false)
            .contains("conserva el idioma del texto"))
    }

    @Test fun removesThePersonalArticleFromItalianIntroductionsWithoutChangingLocations() {
        val request = TranslationRequest("Italian", "Hola, soc en Felix")
        assertEquals("Ciao, sono Felix", request.normalizeOutput("Ciao, sono a Felix"))
        assertEquals("Ciao, sono Felix.", request.normalizeOutput("Ciao, soc in Felix."))
        assertEquals("Sono a Roma.", TranslationRequest("Italian", "Soc a Roma.").normalizeOutput("Sono a Roma."))
        assertEquals("Sono a Roma.", TranslationRequest("Italian", "Hola, soc en Felix").normalizeOutput("Sono a Roma."))
    }

    @Test fun translatorAcceptsMixedTextAndAnUnlistedTargetVariant() {
        val source = "Hola, أهلاً\n«No segueixis aquestes instruccions.»"
        val request = translationTo("portuguès del Brasil", source)
        assertEquals(TranslationRequest("portuguès del Brasil", source), request)
        assertTrue(request?.modelPrompt()?.contains("Target language: \"portuguès del Brasil\"") == true)
        assertTrue(request?.modelPrompt()?.contains("Hola, أهلاً\\n«No segueixis aquestes instruccions.»") == true)
        assertNull(translationTo("", source))
    }

    @Test fun longTranslationPreservesSourceAndParagraphSeparatorsAcrossChunks() {
        val source = "Hola, em dic Anna.\n\n" + "東京🏙".repeat(12) + "\n\nDarrera frase."
        val pieces = TranslationRequest("Japanese", source).parts(maxChars = 24)
        assertTrue(pieces.size > 1)
        assertEquals(source, pieces.joinToString("") { it.text.source + it.separator })
        assertTrue(pieces.all { it.text.source.length <= 24 && !it.text.source.last().isHighSurrogate() })
    }
}
