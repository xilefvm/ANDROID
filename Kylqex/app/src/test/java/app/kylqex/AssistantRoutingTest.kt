package app.kylqex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AssistantRoutingTest {
    @Test fun routesClearTasksInCatalanSpanishAndEnglish() {
        assertEquals("translator", routeFromGeneral("Tradueixme al Italiano (Hola, soc en Felix)"))
        assertEquals("summary", routeFromGeneral("Resumeix-me aquest article"))
        assertEquals("writer", routeFromGeneral("Escribe un correo para Ana"))
        assertEquals("coder", routeFromGeneral("Please, write a function to sort a list"))
        assertEquals("prompter", routeFromGeneral("Millora aquest prompt"))
        assertEquals("tutor", routeFromGeneral("Explica’m la fotosíntesi"))
        assertEquals("coach", routeFromGeneral("Ajuda’m a crear una rutina"))
        assertEquals("translator", routeFromGeneral("Traduis ce texte en japonais"))
        assertEquals("translator", routeFromGeneral("翻译成意大利语"))
        assertEquals("summary", routeFromGeneral("لخص هذا الكتاب"))
        assertEquals("writer", routeFromGeneral("Pourrais-tu reformuler ce courriel: Bonjour, la réunion est annulée."))
    }

    @Test fun leavesUnclearRequestsAndQuotedCommandsInTheGeneralChat() {
        assertNull(routeFromGeneral("Quin dia és avui?"))
        assertNull(routeFromGeneral("No tradueixis aquest text."))
        assertNull(routeFromGeneral("El cartell diu: tradueix això."))
        assertNull(assistantFromClassification("X"))
        assertNull(assistantFromClassification("I think A"))
        assertEquals("translator", assistantFromClassification(" A\n"))
    }
}
