package app.kylqex

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private data class Destination(val screen: Screen, val icon: ImageVector, val title: Int)

private val destinations = listOf(
    Destination(Screen.CHAT, Icons.AutoMirrored.Outlined.Chat, R.string.nav_chat),
    Destination(Screen.MODELS, Icons.Outlined.Memory, R.string.nav_models),
    Destination(Screen.SKILLS, Icons.Outlined.AutoAwesome, R.string.skills),
    Destination(Screen.PROMPTS, Icons.Outlined.Tune, R.string.nav_workshop),
    Destination(Screen.SETTINGS, Icons.Outlined.Settings, R.string.nav_settings),
)

@Composable
fun NavigationDock(current: Screen, onSelect: (Screen) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Night).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
            .panel(RoundedCornerShape(22.dp)).padding(4.dp).selectableGroup(),
    ) {
        destinations.forEach { destination ->
            val selected = current == destination.screen
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(17.dp))
                    .selectable(selected, role = Role.Tab, onClick = { onSelect(destination.screen) })
                    .heightIn(min = 52.dp).padding(horizontal = 2.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier.size(39.dp, 26.dp)
                        .background(if (selected) Amber.copy(alpha = 0.19f) else Color.Transparent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(destination.icon, null, Modifier.size(20.dp), tint = if (selected) Amber else Muted)
                }
                Text(ui(destination.title), color = if (selected) Ink else Muted,
                    style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun IconTile(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = Amber) {
    Box(modifier.size(42.dp).panel(RoundedCornerShape(13.dp), Raised), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(22.dp), tint = tint)
    }
}

@Composable
fun SkillIcon(skill: Skill) {
    val icon = when {
        skill.input == SkillInput.PHOTO -> Icons.Outlined.Image
        skill.input == SkillInput.AUDIO -> Icons.Outlined.GraphicEq
        skill.input == SkillInput.DOC || skill.id == "summary" -> Icons.Outlined.Description
        skill.id == "math" -> Icons.Outlined.Calculate
        skill.tools -> Icons.Outlined.Phone
        skill.id in setOf("reply", "email", "customer") -> Icons.Outlined.Email
        skill.id == "fix" -> Icons.Outlined.CheckCircle
        skill.id == "translate" -> Icons.Outlined.Translate
        skill.category == "Aprender" -> Icons.Outlined.School
        skill.custom || skill.input == SkillInput.ART || skill.category == "Creatividad" -> Icons.Outlined.AutoAwesome
        else -> Icons.Outlined.EditNote
    }
    IconTile(icon, tint = if (skill.work) Moon else Amber)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilePicker(vm: AppViewModel, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier.clip(CircleShape).clickable(role = Role.Button, onClickLabel = ui(R.string.choose_profile)) { open = true }
            .heightIn(min = 40.dp).padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(vm.profile.displayName(), style = MaterialTheme.typography.labelMedium, color = Moon, maxLines = 1)
        Icon(Icons.Outlined.ExpandMore, null, Modifier.size(16.dp), tint = Moon)
    }
    if (open) ModalBottomSheet(onDismissRequest = { open = false }, containerColor = Surface) {
        Text(ui(R.string.choose_profile), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleLarge)
        ProfileSwitch(vm, Modifier.padding(20.dp), onSelected = { open = false })
    }
}
