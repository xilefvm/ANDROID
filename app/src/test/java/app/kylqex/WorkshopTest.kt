package app.kylqex

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkshopTest {
    @Test fun freeTextAndStructuredDraftSurviveSavingAndSwitchingModes() {
        val edited = WorkshopDraft(fields = mapOf("task" to "Resume este texto"), freeText = "Versión editada", freeMode = true)
        val state = WorkshopState(
            drafts = mapOf("personal" to edited),
            prompts = listOf(SavedPrompt("saved", "personal", "Resumen", edited.copy(savedId = "saved"))),
        )
        val restored = Json.decodeFromString<WorkshopState>(Json.encodeToString(state))
        val draft = restored.drafts.getValue("personal")
        val format = { key: String, value: String -> "$key: $value" }
        assertEquals(state, restored)
        assertEquals("Versión editada", draft.render(format))
        assertEquals("task: Resume este texto", draft.copy(freeMode = false).render(format))
        assertFalse(WorkshopDraft(fields = mapOf("context" to "Solo contexto")).canPreview)
        assertTrue(draft.canPreview)
    }

    @Test fun customSkillNeedsTheRightProfileAndModelCapabilities() {
        val custom = Skill("custom-review", "✨", "Revisar foto", "Describe una foto", WORK, "Revisa la foto",
            input = SkillInput.PHOTO, minTier = 3, tools = true)
        val state = WorkshopState(skills = listOf(custom))
        val restored = Json.decodeFromString<WorkshopState>(Json.encodeToString(state)).skills.single()
        val light = MODELS.first()
        val capable = MODELS.first { it.vision && it.tools && it.tier >= 3 }

        assertEquals(custom, restored)
        assertTrue(restored.asAssistant().custom)
        assertFalse(skillsFor(light, true, false, listOf(restored)).contains(restored))
        assertFalse(skillsFor(capable, false, false, listOf(restored)).contains(restored))
        assertTrue(skillsFor(capable, true, false, listOf(restored)).contains(restored))
    }
}
