package app.kylqex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** El router elige el modelo de respaldo cuando el actual falla o va lento. */
class ModelRouterTest {
    private fun model(id: String, tier: Int, bytes: Long) = AiModel(
        id = id, name = id, repo = "org/$id", file = "$id.litertlm", bytes = bytes,
        minRamGb = 1.0, tagline = "x", tier = tier,
    )

    private val small = model("small", tier = 1, bytes = 600_000_000)
    private val medium = model("medium", tier = 2, bytes = 1_500_000_000)
    private val large = model("large", tier = 4, bytes = 3_500_000_000)

    @Test fun prefersTheNearestTierThenTheLightestModel() {
        assertEquals("medium", fallbackModel(small, listOf(medium, large), emptySet())?.id)
        assertEquals("medium", fallbackModel(large, listOf(small, medium), emptySet())?.id)
    }

    @Test fun neverRetriesTheCurrentModelOrAlreadyTriedOnes() {
        assertEquals("large", fallbackModel(medium, listOf(medium, large, small), setOf("small"))?.id)
        assertNull(fallbackModel(medium, listOf(medium, small), setOf("small")))
    }

    @Test fun returnsNothingWhenNoOtherModelIsInstalled() {
        assertNull(fallbackModel(small, emptyList(), emptySet()))
    }
}
