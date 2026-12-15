package app.kylqex

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: AppViewModel) = Column(Modifier.fillMaxSize()) {
    ScreenHeader(ui(R.string.settings), vm)
    Column(
        Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Group(ui(R.string.appearance), Icons.Outlined.Brightness6) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppThemeMode.entries.forEach { mode ->
                    val icon = when (mode) {
                        AppThemeMode.SYSTEM -> Icons.Outlined.Brightness6
                        AppThemeMode.LIGHT -> Icons.Outlined.LightMode
                        AppThemeMode.DARK -> Icons.Outlined.DarkMode
                    }
                    FilterChip(
                        selected = vm.themeMode == mode,
                        onClick = { vm.selectTheme(mode) },
                        label = { Text(ui(mode.label)) },
                        leadingIcon = { Icon(icon, contentDescription = null) },
                    )
                }
            }
        }
        Group(ui(R.string.language), Icons.Outlined.Language) {
            val activity = LocalActivity.current
            val current = AppLanguage.current(LocalContext.current)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AppLanguage.entries.forEach { language ->
                    FilterChip(current == language, { activity?.let { AppLanguage.select(it, language) } }, { Text(language.label) })
                }
            }
        }
        Group(vm.profile.displayName(), Icons.Outlined.PersonOutline) {
            ProfileEditor(vm, vm.profile)
        }
        Group(ui(R.string.storage), Icons.Outlined.Storage) {
            val last = vm.lastCleanup
            val locale = AppLanguage.current(LocalContext.current).locale
            Text(if (last == 0L) ui(R.string.cleanup_none)
                else ui(R.string.last_cleanup, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(last))),
                style = MaterialTheme.typography.bodySmall, color = Muted)
            GlowButton(ui(R.string.cleanup_now)) { vm.cleanNow() }
        }
        val hidden = vm.hiddenDownloads
        val artHidden = !vm.artSupported && (vm.artInstalled || IMAGE_MODEL.id in vm.progress)
        if (hidden.isNotEmpty() || artHidden) Group(ui(R.string.model_files), Icons.Outlined.Memory, ui(R.string.model_files_help)) {
            (hidden + listOfNotNull(IMAGE_MODEL.takeIf { artHidden })).forEach { m ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(m.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    if (m.id in vm.progress) TextButton(onClick = { vm.cancelDownload(m) }) { Text(ui(R.string.cancel)) }
                    else TextButton(onClick = { if (m.id == IMAGE_MODEL.id) vm.deleteArt() else vm.deleteModel(m) }) { Text(ui(R.string.delete)) }
                }
            }
        }
        Group(ui(R.string.updates), Icons.Outlined.SystemUpdate) {
            val ctx = LocalContext.current
            val version = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }
            Text("Kylqex $version", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (vm.appUpdateReady) GlowButton(ui(R.string.install_update)) { vm.installAppUpdate() }
                else TextButton(onClick = { vm.checkAppUpdate() }) { Text(ui(R.string.check_update)) }
            }
        }
        Group(ui(R.string.privacy), Icons.Outlined.Lock) {
            listOf(
                ui(R.string.privacy_files),
                ui(R.string.privacy_network),
                ui(R.string.privacy_actions),
            ).forEach { Text(it, color = Muted, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun Group(title: String, icon: ImageVector, sub: String = "", content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth().panel().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconTile(icon)
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = Muted)
        content()
    }

@Composable
private fun ProfileEditor(vm: AppViewModel, p: Profile) {
    val defaultStyle = DEFAULT_PROFILES.firstOrNull { it.id == p.id }?.style
    val storedStyle = if (p.id == "work" && p.style == defaultStyle) ui(R.string.profile_work_style) else p.style
    val language = AppLanguage.current(LocalContext.current)
    var about by rememberSaveable(p.id, p.about) { mutableStateOf(p.about) }
    var style by rememberSaveable(p.id, p.style, language) { mutableStateOf(storedStyle) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(about, { about = it }, Modifier.fillMaxWidth(), label = { Text(ui(R.string.profile_about)) },
            placeholder = { Text(ui(R.string.about_hint)) }, minLines = 2)
        OutlinedTextField(style, { style = it }, Modifier.fillMaxWidth(), label = { Text(ui(R.string.profile_style)) },
            placeholder = { Text(ui(R.string.style_hint)) }, minLines = 2)
        if (about != p.about || style != storedStyle) GlowButton(ui(R.string.save)) {
            vm.saveProfile(p.copy(about = about.trim(), style = if (style == storedStyle) p.style else style.trim()))
            vm.error = vm.text(R.string.profile_saved)
        }
    }
}
