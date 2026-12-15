package app.kylqex

import kotlinx.serialization.Serializable

@Serializable
data class WorkshopDraft(
    val fields: Map<String, String> = emptyMap(),
    val freeText: String? = null,
    val freeMode: Boolean = false,
    val savedId: String? = null,
) {
    fun render(format: (String, String) -> String): String =
        if (freeMode) freeText.orEmpty().trim() else buildPrompt(fields, format)

    val canPreview get() = if (freeMode) !freeText.isNullOrBlank() else !fields["task"].isNullOrBlank()
}

@Serializable
data class SavedPrompt(val id: String, val profileId: String, val name: String, val draft: WorkshopDraft)

@Serializable
data class WorkshopState(
    val drafts: Map<String, WorkshopDraft> = emptyMap(),
    val prompts: List<SavedPrompt> = emptyList(),
    val skills: List<Skill> = emptyList(),
)

/** Un resultado pertenece al editor y al texto exacto que lo solicitó. */
data class WorkshopRefinement(
    val editorId: String,
    val source: String,
    val result: String? = null,
    val error: String? = null,
) {
    val pending get() = result == null && error == null
}

enum class WorkshopPage { EDITOR, LIBRARY, GUIDE }
