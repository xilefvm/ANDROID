@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.kylqex

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.UUID

@Composable
internal fun SkillEditor(vm: AppViewModel, existing: Skill?, seed: String = "") {
    val context = LocalContext.current
    val id = rememberSaveable(existing?.id) { existing?.id ?: "custom-" + UUID.randomUUID() }
    val editorId = "editor-$id"
    var mode by rememberSaveable(id) { mutableStateOf(if (existing != null || seed.isNotBlank()) "edit" else "choose") }
    var name by rememberSaveable(id) { mutableStateOf(existing?.name.orEmpty()) }
    var description by rememberSaveable(id) { mutableStateOf(existing?.desc.orEmpty()) }
    var instructions by rememberSaveable(id) { mutableStateOf(existing?.prompt ?: seed) }
    var starter by rememberSaveable(id) { mutableStateOf(existing?.starter.orEmpty()) }
    var input by rememberSaveable(id) { mutableStateOf(existing?.input ?: SkillInput.TEXT) }
    var minTier by rememberSaveable(id) { mutableIntStateOf(existing?.minTier ?: 1) }
    var tools by rememberSaveable(id) { mutableStateOf(existing?.tools ?: false) }
    var goal by rememberSaveable(id) { mutableStateOf("") }
    var output by rememberSaveable(id) { mutableStateOf("") }
    var limits by rememberSaveable(id) { mutableStateOf("") }
    var options by rememberSaveable(id) { mutableStateOf(false) }
    var confirmClose by rememberSaveable(id) { mutableStateOf(false) }
    val modified = name != existing?.name.orEmpty() || description != existing?.desc.orEmpty() ||
        instructions != existing?.prompt.orEmpty() || starter != existing?.starter.orEmpty() ||
        input != (existing?.input ?: SkillInput.TEXT) || minTier != (existing?.minTier ?: 1) ||
        tools != (existing?.tools ?: false) || goal.isNotBlank() || output.isNotBlank() || limits.isNotBlank()

    fun close() {
        vm.closeWorkshopRefinement(editorId)
        vm.closeSkillEditor()
    }

    WorkshopDialog(ui(if (existing == null) R.string.workshop_create_skill else R.string.workshop_edit_skill),
        onDismiss = { if (modified) confirmClose = true else close() }) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(ui(R.string.workshop_skill_profile, vm.profile.displayName()), color = Muted)
            when (mode) {
                "choose" -> {
                    WorkshopPanel {
                        Text(ui(R.string.workshop_manual_help), color = Muted)
                        OutlinedButton(onClick = { mode = "edit" }, Modifier.fillMaxWidth()) { Text(ui(R.string.workshop_manual)) }
                    }
                    WorkshopPanel {
                        Text(ui(R.string.workshop_assisted_help), color = Muted)
                        GlowButton(ui(R.string.workshop_assisted), Modifier.fillMaxWidth()) { mode = "guide" }
                    }
                }
                "guide" -> {
                    OutlinedTextField(goal, { goal = it }, Modifier.fillMaxWidth(), minLines = 3,
                        label = { Text(ui(R.string.workshop_skill_goal)) },
                        placeholder = { Text(ui(R.string.workshop_skill_example)) })
                    OutlinedTextField(output, { output = it }, Modifier.fillMaxWidth(),
                        label = { Text(ui(R.string.workshop_skill_output)) })
                    OutlinedTextField(limits, { limits = it }, Modifier.fillMaxWidth(),
                        label = { Text(ui(R.string.workshop_skill_limits)) })
                    GlowButton(ui(R.string.workshop_write_instructions), Modifier.fillMaxWidth(), enabled = goal.isNotBlank()) {
                        instructions = buildPrompt(mapOf("task" to goal, "format" to output, "limits" to limits)) { field, value ->
                            localizedPromptLine(context, field, value)
                        }
                        mode = "edit"
                    }
                    TextButton(onClick = { mode = "choose" }) { Text(ui(R.string.back)) }
                }
                else -> {
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(),
                        label = { Text(ui(R.string.name)) }, singleLine = true)
                    OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(),
                        label = { Text(ui(R.string.workshop_skill_description)) })
                    OutlinedTextField(instructions, { instructions = it }, Modifier.fillMaxWidth(),
                        label = { Text(ui(R.string.workshop_skill_instructions)) }, minLines = 4)
                    WorkshopRefinePanel(vm, editorId, instructions) { instructions = it }
                    OutlinedTextField(starter, { starter = it }, Modifier.fillMaxWidth(),
                        label = { Text(ui(R.string.workshop_skill_starter)) }, minLines = 2)
                    WorkshopPanel {
                        Text(ui(R.string.workshop_skill_input), style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(SkillInput.TEXT, SkillInput.DOC, SkillInput.PHOTO, SkillInput.AUDIO).forEach { kind ->
                                FilterChip(input == kind, { input = kind }, label = { Text(ui(inputLabel(kind))) })
                            }
                        }
                        TextButton(onClick = { options = !options }) { Text(ui(R.string.workshop_skill_advanced)) }
                        if (options) {
                            FilterChip(tools, { tools = !tools }, label = { Text(ui(R.string.workshop_skill_tools)) })
                            Text(ui(R.string.workshop_skill_tier), color = Muted)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                (1..4).forEach { tier ->
                                    FilterChip(tier == minTier, { minTier = tier }, label = { Text(ui(R.string.workshop_skill_level, tier)) })
                                }
                            }
                        }
                    }
                }
            }
        }
        if (mode == "edit") {
            GlowButton(ui(R.string.workshop_save_skill), Modifier.fillMaxWidth().padding(16.dp),
                enabled = name.isNotBlank() && instructions.isNotBlank()) {
                vm.closeWorkshopRefinement(editorId)
                vm.saveSkill(Skill(id, "✨", name.trim(), description.trim(), CUSTOM_SKILLS,
                    instructions.trim(), starter, input, minTier, tools))
            }
        }
    }
    if (confirmClose) {
        WorkshopConfirm(ui(R.string.workshop_discard_skill), null, ui(R.string.workshop_discard), { confirmClose = false }, ::close)
    }
}

private fun inputLabel(input: SkillInput): Int = when (input) {
    SkillInput.TEXT -> R.string.workshop_input_text
    SkillInput.DOC -> R.string.workshop_input_doc
    SkillInput.PHOTO -> R.string.workshop_input_photo
    SkillInput.AUDIO -> R.string.workshop_input_audio
    SkillInput.ART -> R.string.create_image
}
