package app.kylqex

import org.junit.Assert.assertEquals
import org.junit.Test

/** El texto de la respuesta se muestra a ritmo constante, sin cortar emojis. */
class RevealTest {
    @Test fun nothingPendingMeansNothingToShow() {
        assertEquals(0, revealEnd(0, ""))
        assertEquals(5, revealEnd(5, "hola!"))
    }

    @Test fun advancesAQuarterOfThePendingTextAtLeastThreeCharacters() {
        assertEquals(3, revealEnd(0, "abc"))        // 3 pendientes: mínimo de 3
        assertEquals(10, revealEnd(0, "a".repeat(40))) // 40 / 4
        assertEquals(17, revealEnd(10, "a".repeat(40))) // 30 pendientes: 30 / 4 = 7
    }

    @Test fun neverSplitsASurrogatePair() {
        val text = "ab😀cdefgh"                   // el emoji ocupa dos caracteres UTF-16 (índices 2 y 3)
        assertEquals(2, revealEnd(0, text))        // cortar en 3 partiría el emoji: se queda en 2
    }
}
