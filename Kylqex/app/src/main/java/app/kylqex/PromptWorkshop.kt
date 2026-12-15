@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.kylqex

import android.content.ClipData
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.UUID

@Composable
fun PromptLabScreen(vm: AppViewModel) = Column(Modifier.fillMaxSize()) {
    ScreenHeader(ui(R.string.prompt_lab), vm)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
        .panel(RoundedCornerShape(17.dp)).padding(4.dp).selectableGroup()) {
        WorkshopPage.entries.forEach { page ->
            val selected = vm.workshopPage == page
            Text(ui(when (page) {
                    WorkshopPage.EDITOR -> R.string.workshop_write
                    WorkshopPage.LIBRARY -> R.string.workshop_library
                    WorkshopPage.GUIDE -> R.string.workshop_guide
                }), modifier = Modifier.weight(1f).clip(RoundedCornerShape(13.dp))
                .background(if (selected) Raised else Color.Transparent)
                .selectable(selected, role = Role.Tab, onClick = { vm.workshopPage = page }).padding(vertical = 13.dp),
                textAlign = TextAlign.Center, color = if (selected) Moon else Muted, style = MaterialTheme.typography.labelLarge)
        }
    }
    when (vm.workshopPage) {
        WorkshopPage.EDITOR -> WorkshopEditor(vm)
        WorkshopPage.LIBRARY -> WorkshopLibrary(vm)
        WorkshopPage.GUIDE -> WorkshopGuide { vm.workshopPage = WorkshopPage.EDITOR }
    }
    vm.skillEditorId?.let { id ->
        val existing = vm.customSkills.find { it.id == id }
        SkillEditor(vm, existing, vm.skillEditorSeed)
    }
}

@Composable
private fun WorkshopEditor(vm: AppViewModel) {
    val context = LocalContext.current
    val draft = vm.workshopDraft
    val prompt = draft.render { field, value -> localizedPromptLine(context, field, value) }
    val templates = localizedTemplates()
    var preview by rememberSaveable(vm.profile.id) { mutableStateOf(false) }
    var reset by rememberSaveable(vm.profile.id) { mutableStateOf(false) }
    val savedName = vm.savedPrompts.find { it.id == draft.savedId }?.name

    Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(savedName ?: ui(R.string.workshop_draft), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    if (draft.fields.isNotEmpty() || !draft.freeText.isNullOrBlank()) {
                        TextButton(onClick = { reset = true }) { Text(ui(R.string.workshop_new)) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!draft.freeMode, { vm.editWorkshop(draft.copy(freeMode = false)) },
                        label = { Text(ui(R.string.workshop_guided_mode)) })
                    FilterChip(draft.freeMode, {
                        vm.editWorkshop(draft.copy(freeMode = true, freeText = draft.freeText ?: prompt))
                    }, label = { Text(ui(R.string.workshop_free_mode)) })
                }
            }
            if (draft.freeMode) {
                item {
                    OutlinedTextField(draft.freeText.orEmpty(), { vm.editWorkshop(draft.copy(freeText = it)) },
                        Modifier.fillMaxWidth(), label = { Text(ui(R.string.prompt_your)) }, minLines = 7)
                }
            } else {
                item {
                    WorkshopPanel {
                        Text(ui(R.string.workshop_templates), style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            templates.forEach { (name, fields) ->
                                SuggestionChip(onClick = {
                                    vm.editWorkshop(draft.copy(fields = fields + draft.fields.filterValues { it.isNotBlank() }))
                                }, label = { Text(name) })
                            }
                        }
                    }
                }
                item { WorkshopField(vm, "task", minLines = 3) }
                item { WorkshopSection(vm, ui(R.string.workshop_context_section), listOf("context", "role")) }
                item { WorkshopSection(vm, ui(R.string.workshop_result_section), listOf("format", "limits", "tone", "example")) }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val hint = when {
                !draft.canPreview -> R.string.workshop_hint_task
                draft.freeMode -> null
                draft.fields["format"].isNullOrBlank() -> R.string.workshop_hint_format
                draft.fields["context"].isNullOrBlank() -> R.string.workshop_hint_context
                else -> null
            }
            hint?.let { Text(ui(it), color = Muted, style = MaterialTheme.typography.bodySmall) }
            GlowButton(ui(R.string.workshop_preview), Modifier.fillMaxWidth(), enabled = draft.canPreview) { preview = true }
        }
    }
    if (preview && draft.canPreview) PromptPreview(vm, prompt, savedName, onDismiss = { preview = false })
    if (reset) WorkshopConfirm(ui(R.string.workshop_new), ui(R.string.workshop_reset_message), ui(R.string.workshop_new),
        onDismiss = { reset = false }) {
        vm.editWorkshop(WorkshopDraft())
        reset = false
    }
}

@Composable
private fun WorkshopSection(vm: AppViewModel, title: String, keys: List<String>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val count = keys.count { !vm.workshopDraft.fields[it].isNullOrBlank() }
    WorkshopPanel {
        TextButton(onClick = { expanded = !expanded }, Modifier.fillMaxWidth()) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (count > 0) Text(count.toString(), color = Muted, modifier = Modifier.padding(end = 10.dp))
            Text(if (expanded) "−" else "+")
        }
        if (expanded) keys.forEach { WorkshopField(vm, it) }
    }
}

@Composable
private fun WorkshopField(vm: AppViewModel, key: String, minLines: Int = 1) {
    val part = PROMPT_PARTS.first { it.key == key }.localized()
    val draft = vm.workshopDraft
    fun fill(value: String) = vm.editWorkshop(draft.copy(fields = draft.fields + (key to value)))
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(draft.fields[key].orEmpty(), ::fill, Modifier.fillMaxWidth(),
            label = { Text(part.title) }, placeholder = { Text(part.example) }, minLines = minLines)
        if (part.suggestions.isNotEmpty() && draft.fields[key].isNullOrBlank()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                part.suggestions.forEach { value -> SuggestionChip({ fill(value) }, label = { Text(value) }) }
            }
        }
    }
}

@Composable
private fun PromptPreview(vm: AppViewModel, prompt: String, name: String?, onDismiss: () -> Unit) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val copied = ui(R.string.copied)
    val saved = ui(R.string.workshop_saved)
    var feedback by rememberSaveable { mutableStateOf<String?>(null) }
    var save by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf(name.orEmpty()) }
    val editorId = rememberSaveable { UUID.randomUUID().toString() }

    WorkshopDialog(ui(R.string.workshop_preview), onDismiss) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
                WorkshopPanel { SelectionContainer { Text(prompt, style = MaterialTheme.typography.bodyLarge) } }
            WorkshopRefinePanel(vm, editorId, prompt) { suggestion ->
                vm.editWorkshop(vm.workshopDraft.copy(freeMode = true, freeText = suggestion))
            }
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GlowButton(ui(R.string.prompt_chat), Modifier.fillMaxWidth()) {
                onDismiss()
                vm.usePrompt(prompt)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("", prompt))) }; feedback = copied }) { Text(ui(R.string.copy)) }
                OutlinedButton(onClick = { save = true }) { Text(ui(R.string.save)) }
                OutlinedButton(onClick = {
                    onDismiss()
                    vm.openSkillEditor(seed = prompt)
                }) { Text(ui(R.string.workshop_convert_skill)) }
            }
            feedback?.let { Text(it, color = Moon, style = MaterialTheme.typography.bodySmall) }
        }
    }
    if (save) AlertDialog(
        onDismissRequest = { save = false },
        title = { Text(ui(R.string.workshop_save_prompt)) },
        text = { OutlinedTextField(title, { title = it }, label = { Text(ui(R.string.name)) }, singleLine = true) },
        confirmButton = {
            TextButton(onClick = { vm.savePrompt(title); save = false; feedback = saved }, enabled = title.isNotBlank()) { Text(ui(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = { save = false }) { Text(ui(R.string.cancel)) } },
    )
}

@Composable
private fun WorkshopLibrary(vm: AppViewModel) {
    var deletePrompt by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteSkill by rememberSaveable { mutableStateOf<String?>(null) }
    var openPrompt by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
        item {
            Text(ui(R.string.workshop_custom_skills), style = MaterialTheme.typography.titleLarge)
            GlowButton(ui(R.string.workshop_create_skill), Modifier.padding(top = 8.dp)) { vm.openSkillEditor() }
        }
        items(vm.customSkills, key = { it.id }) { skill ->
            WorkshopPanel {
                Text(skill.name, style = MaterialTheme.typography.titleMedium)
                if (skill.desc.isNotBlank()) Text(skill.desc, color = Muted)
                val usable = vm.visibleSkills.any { it.id == skill.id }
                if (!usable) Text(ui(R.string.workshop_custom_incompatible), color = Muted, style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (usable) {
                        TextButton(onClick = { vm.startSkill(skill) }) { Text(ui(R.string.use)) }
                    }
                    TextButton(onClick = { vm.openSkillEditor(skill.id) }) { Text(ui(R.string.workshop_edit)) }
                    TextButton(onClick = { deleteSkill = skill.id }) { Text(ui(R.string.delete)) }
                }
            }
        }
        item { Text(ui(R.string.workshop_saved_prompts), style = MaterialTheme.typography.titleLarge) }
        if (vm.savedPrompts.isEmpty()) item { Text(ui(R.string.workshop_no_saved), color = Muted) }
        items(vm.savedPrompts, key = { it.id }) { saved ->
            val excerpt = saved.draft.render { field, value -> localizedPromptLine(context, field, value) }
            WorkshopPanel {
                Text(saved.name, style = MaterialTheme.typography.titleMedium)
                Text(excerpt, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = Muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        val draft = vm.workshopDraft
                        val persisted = vm.savedPrompts.find { it.id == draft.savedId }?.draft
                        val hasChanges = draft != persisted && (draft.fields.values.any { it.isNotBlank() } || !draft.freeText.isNullOrBlank())
                        if (draft != saved.draft && hasChanges) openPrompt = saved.id else vm.openPrompt(saved)
                    }) { Text(ui(R.string.workshop_open)) }
                    TextButton(onClick = { vm.usePrompt(excerpt) }) { Text(ui(R.string.prompt_chat)) }
                    TextButton(onClick = { deletePrompt = saved.id }) { Text(ui(R.string.delete)) }
                }
            }
        }
    }
    vm.savedPrompts.find { it.id == deletePrompt }?.let { saved ->
        WorkshopConfirm(ui(R.string.delete_named, saved.name), null, ui(R.string.delete), { deletePrompt = null }) {
            vm.deletePrompt(saved); deletePrompt = null
        }
    }
    vm.customSkills.find { it.id == deleteSkill }?.let { skill ->
        WorkshopConfirm(ui(R.string.delete_named, skill.name), null, ui(R.string.delete), { deleteSkill = null }) {
            vm.deleteSkill(skill); deleteSkill = null
        }
    }
    vm.savedPrompts.find { it.id == openPrompt }?.let { saved ->
        WorkshopConfirm(ui(R.string.workshop_replace_draft), null, ui(R.string.workshop_open), { openPrompt = null }) {
            vm.openPrompt(saved); openPrompt = null
        }
    }
}

@Composable
private fun WorkshopGuide(onWrite: () -> Unit) = LazyColumn(
    contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    modifier = Modifier.fillMaxSize().navigationBarsPadding(),
) {
    item {
        WorkshopPanel {
            Text(ui(R.string.prompt_question), style = MaterialTheme.typography.titleMedium)
            Text(ui(R.string.prompt_definition), color = Muted)
            Text(ui(R.string.prompt_vague_example), color = Muted)
            Text(ui(R.string.prompt_specific_example))
        }
    }
    items(PROMPT_PARTS) { source ->
        val part = source.localized()
        WorkshopPanel {
            Text(part.title, style = MaterialTheme.typography.titleMedium)
            Text(part.why)
            Text(ui(R.string.prompt_example, part.example), color = Muted)
        }
    }
    item { GlowButton(ui(R.string.prompt_get_started), Modifier.fillMaxWidth(), onClick = onWrite) }
}

@Composable
internal fun WorkshopPanel(content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth().panel().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }

@Composable
internal fun WorkshopDialog(title: String, onDismiss: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Dialog(onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = Night) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, ui(R.string.workshop_close)) }
                }
                content()
            }
        }
    }
}

@Composable
internal fun WorkshopConfirm(title: String, message: String?, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = message?.let { { Text(it) } },
        confirmButton = { TextButton(onClick = onConfirm) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(ui(R.string.cancel)) } })
}

@Composable
internal fun WorkshopRefinePanel(vm: AppViewModel, editorId: String, source: String, onApply: (String) -> Unit) {
    DisposableEffect(editorId) { onDispose { vm.closeWorkshopRefinement(editorId) } }
    val refinement = vm.workshopRefinement?.takeIf { it.editorId == editorId }
    val result = refinement?.result
    when {
        result != null -> WorkshopPanel {
            Text(ui(R.string.workshop_suggestion), style = MaterialTheme.typography.titleMedium)
            SelectionContainer { Text(result) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlowButton(ui(R.string.workshop_apply), enabled = refinement.source == source) {
                    onApply(result)
                    vm.closeWorkshopRefinement(editorId)
                }
                TextButton(onClick = { vm.closeWorkshopRefinement(editorId) }) { Text(ui(R.string.workshop_discard)) }
            }
        }
        refinement?.pending == true -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(Modifier.size(18.dp), color = Amber, strokeWidth = 2.dp)
            Text(ui(R.string.workshop_refining), Modifier.weight(1f))
            TextButton(onClick = { vm.closeWorkshopRefinement(editorId) }) { Text(ui(R.string.cancel)) }
        }
        else -> {
            refinement?.error?.let { Text(it, color = Coral) }
            OutlinedButton(onClick = { vm.refineWorkshop(editorId, source) },
                enabled = vm.activeModel != null && !vm.generating && source.isNotBlank()) {
                Text(ui(R.string.workshop_refine))
            }
            if (vm.activeModel == null) Text(ui(R.string.workshop_model_needed), color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}
