package app.kylqex

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

// ---------- Skills ----------

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SkillsScreen(vm: AppViewModel) = Column(Modifier.fillMaxSize()) {
    ScreenHeader(ui(R.string.skills), vm, vm.activeModel?.name) {
        ProfilePicker(vm)
    }
    var query by rememberSaveable { mutableStateOf("") }
    val available = vm.visibleSkills.map { it.localized() }
    val matching = available.filter { query.isBlank() || it.name.contains(query.trim(), true) || it.desc.contains(query.trim(), true) }
    LazyVerticalGrid(
        GridCells.Adaptive(160.dp), contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.navigationBarsPadding().imePadding(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "create") {
            GlowButton(ui(R.string.workshop_create_skill), Modifier.fillMaxWidth()) { vm.openSkillEditor() }
        }
        if (available.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "search") {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text(ui(R.string.search_skills)) },
                singleLine = true, shape = RoundedCornerShape(14.dp))
        }
        if (matching.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
            if (vm.activeModel == null && available.isEmpty()) {
                GlowButton(ui(R.string.pick_model)) { vm.screen = Screen.MODELS }
            } else {
                Text(if (available.isEmpty()) ui(R.string.no_skills) else ui(R.string.no_results), color = Muted)
            }
        }
        matching.groupBy { it.category }.forEach { (category, skills) ->
            if (vm.profile.id != "work") item(span = { GridItemSpan(maxLineSpan) }, key = "c-$category") {
                Text(categoryLabel(category), style = MaterialTheme.typography.titleMedium, color = Moon, modifier = Modifier.padding(top = 6.dp))
            }
            items(skills, key = { it.id }) { s -> SkillCard(vm, s) }
        }
    }
}

@Composable
private fun SkillCard(vm: AppViewModel, s: Skill) = Column(
    Modifier.fillMaxWidth().heightIn(min = 132.dp).clip(RoundedCornerShape(19.dp)).panel(RoundedCornerShape(19.dp))
        .clickable(role = androidx.compose.ui.semantics.Role.Button) { vm.startSkill(s) }
        .padding(16.dp),
) {
    SkillIcon(s)
    Spacer(Modifier.height(6.dp))
    Text(s.name, style = MaterialTheme.typography.titleSmall)
    Text(s.desc, style = MaterialTheme.typography.bodySmall, color = Muted)
    val need = when {
        s.tools -> ui(R.string.need_tools)
        s.input == SkillInput.PHOTO -> ui(R.string.need_photo)
        s.input == SkillInput.AUDIO -> ui(R.string.need_audio)
        s.input == SkillInput.DOC -> ui(R.string.need_doc)
        else -> null
    }
    need?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Amber, modifier = Modifier.padding(top = 8.dp)) }
}
