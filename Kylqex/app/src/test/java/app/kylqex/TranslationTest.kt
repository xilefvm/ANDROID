package app.kylqex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationTest {
    @Test fun recognizesMixedLanguageRequestWithoutAlteringTheSource() {
        val request = parseTranslationRequest("Tradueixme al Italiano (Hola, soc en Felix)")
        assertEquals(TranslationRequest("Italian", "Hola, soc en Felix"), request)
        assertEquals("Translate into Italian. Write only in Italian.\n\nSource text:\nHola, soc en Felix", request?.modelPrompt())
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
}
