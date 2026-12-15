package app.kylqex

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Cabecera de las pantallas secundarias: volver, título grande y una acción opcional. */
@Composable
fun ScreenHeader(title: String, vm: AppViewModel, subtitle: String? = null, action: @Composable () -> Unit = {}) =
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (vm.screen == Screen.ASSISTANTS) IconButton(onClick = { vm.screen = Screen.CHAT }) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, ui(R.string.back))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.displaySmall)
            subtitle?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
        }
        action()
    }

/** Etiqueta pequeña. Con [on] queda iluminada (filtro activo). */
@Composable
fun Chip(text: String, on: Boolean = false, color: Color = Muted, onClick: (() -> Unit)? = null) = Text(
    text, style = MaterialTheme.typography.labelMedium, color = if (on) OnAccent else color, maxLines = 1,
    modifier = Modifier.clip(RoundedCornerShape(12.dp)).panel(RoundedCornerShape(12.dp), if (on) Amber else Surface)
        .then(if (onClick != null) Modifier.selectable(on, role = Role.RadioButton, onClick = onClick) else Modifier)
        .padding(horizontal = 13.dp, vertical = if (onClick != null) 12.dp else 7.dp),
)

/** Filtros de la pestaña «Todos»: capacidades, tareas, tamaño y si el modelo va fluido en este móvil. */
private enum class CapFilter(val label: Int, val test: (AiModel, ramGb: Double) -> Boolean) {
    ALL(R.string.filter_all, { _, _ -> true }),
    VISION(R.string.filter_vision, { m, _ -> m.vision }),
    AUDIO(R.string.filter_audio, { m, _ -> m.audio }),
    PHONE(R.string.filter_phone, { m, _ -> m.tools }),
    THINK(R.string.filter_think, { m, _ -> m.thinking }),
    FLUID(R.string.filter_fluid, { m, ram -> fit(m, ram) == Fit.SMOOTH }),
    LIGHT(R.string.filter_light, { m, _ -> m.bytes < 1_000_000_000 }),
    MEDIUM(R.string.filter_medium, { m, _ -> m.bytes in 1_000_000_000..3_000_000_000 }),
    LARGE(R.string.filter_large, { m, _ -> m.bytes > 3_000_000_000 }),
    CODE(R.string.filter_code, { m, _ -> m.isCoding() }),
    TRANSLATE(R.string.filter_translate, { m, _ -> m.hasTag("Traduc") }),
    WRITE(R.string.filter_write, { m, _ -> m.hasTag("Redactar") }),
    SUMMARY(R.string.filter_summary, { m, _ -> m.hasTag("Resumir") }),
    DOCS(R.string.filter_docs, { m, _ -> m.hasTag("documentos") }),
    TRANSCRIBE(R.string.filter_transcribe, { m, _ -> m.hasTag("Transcribe") }),
    HEALTH(R.string.filter_health, { m, _ -> m.hasTag("Salud") }),
    JAPANESE(R.string.filter_japanese, { m, _ -> m.hasTag("Japonés") }),
}
private enum class ModelTab(val label: Int) {
    START(R.string.models_start), ALL(R.string.models_browse), INSTALLED(R.string.filter_installed)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelsScreen(vm: AppViewModel) = Column(Modifier.fillMaxSize()) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var explainStorageAccess by rememberSaveable { mutableStateOf(false) }
    val storageSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.findSharedLocalModelFiles()
    }
    if (explainStorageAccess && Build.VERSION.SDK_INT >= 30) {
        AlertDialog(
            onDismissRequest = { explainStorageAccess = false },
            title = { Text(ui(R.string.local_models_device)) },
            text = { Text(ui(R.string.local_models_access_explanation)) },
            confirmButton = {
                TextButton(onClick = {
                    explainStorageAccess = false
                    try {
                        storageSettings.launch(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.fromParts("package", context.packageName, null)))
                    } catch (_: ActivityNotFoundException) {
                        pickStorageSettingsFallback(storageSettings, vm)
                    }
                }) { Text(ui(R.string.local_models_access_settings)) }
            },
            dismissButton = {
                TextButton(onClick = { explainStorageAccess = false }) { Text(ui(R.string.cancel)) }
            },
        )
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.findLocalModelFiles(it, folder = false) }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { vm.findLocalModelFiles(it, folder = true) }
    }
    if (vm.localModelFiles.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = vm::clearLocalModelFiles,
            title = { Text(ui(R.string.local_models_found)) },
            text = {
                Column {
                    Text(ui(R.string.local_models_copy))
                    LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        items(vm.localModelFiles, key = { it.uri.toString() }) { file ->
                            TextButton(onClick = { vm.importLocalModel(file) }) {
                                Text(file.name)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = vm::clearLocalModelFiles) { Text(ui(R.string.cancel)) }
            },
        )
    }
    ScreenHeader(ui(R.string.models), vm, ui(R.string.catalog_subtitle)) {
        if (vm.refreshingCatalog) CircularProgressIndicator(Modifier.padding(12.dp).size(22.dp), color = Amber, strokeWidth = 2.dp)
        else IconButton(onClick = { vm.refreshCatalog(force = true) }) { Icon(Icons.Outlined.Refresh, ui(R.string.catalog_refresh)) }
    }
    var tab by rememberSaveable { mutableStateOf(ModelTab.START) }
    var filter by rememberSaveable { mutableStateOf(CapFilter.ALL) }
    var showImport by rememberSaveable { mutableStateOf(false) }
    val starter = vm.activeModel ?: vm.recommended
    val visible = vm.visibleModels
    val alternatives = if (tab == ModelTab.START) diversifyModels(visible.filter { it.id != starter?.id }) else emptyList()
    val models = when (tab) {
        ModelTab.START -> listOfNotNull(
            alternatives.filter { it.vision }.minByOrNull { it.bytes },
            alternatives.filter { it.audio }.minByOrNull { it.bytes },
            alternatives.filter { it.isCoding() }.minByOrNull { it.bytes },
            alternatives.filter { !it.vision && !it.audio && it.tier > (starter?.tier ?: 0) }.minByOrNull { it.bytes },
        ).distinctBy { it.id }
        ModelTab.ALL -> visible.filter { filter.test(it, vm.ramGb) }
        ModelTab.INSTALLED -> vm.installedModels
    }
    val showArt = vm.artSupported && (tab == ModelTab.ALL && filter == CapFilter.ALL || tab == ModelTab.INSTALLED && vm.artInstalled)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ModelTab.entries.forEach { page -> Chip(ui(page.label), on = tab == page) { tab = page } }
    }
    if (tab == ModelTab.ALL) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CapFilter.entries.forEach { f -> Chip(ui(f.label), on = filter == f) { filter = f } }
    }
    val modelList = rememberSaveable(tab, filter, saver = LazyListState.Saver) { LazyListState() }
    LazyColumn(state = modelList, contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.navigationBarsPadding()) {
        if (tab == ModelTab.START && starter != null) {
            item(key = "starter") { ModelCard(vm, starter, starter = true) }
            if (models.isNotEmpty()) item(key = "alternatives") {
                Text(ui(R.string.models_alternatives), style = MaterialTheme.typography.titleLarge)
            }
        }
        items(models, key = { it.id }, contentType = { "model" }) { m -> ModelCard(vm, m) }
        if (showArt) item(key = "art") { ArtCard(vm) }
        if (models.isEmpty() && !showArt && (tab != ModelTab.START || starter == null)) item {
            Column(Modifier.fillMaxWidth().panel().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                IconTile(Icons.Outlined.Memory)
                Text(if (tab == ModelTab.INSTALLED) ui(R.string.models_none_installed)
                    else vm.modelAvailability() ?: ui(R.string.empty_catalog), color = Muted)
                if (tab == ModelTab.INSTALLED) TextButton(onClick = { tab = ModelTab.START }) {
                    Text(ui(R.string.models_start))
                }
            }
        }
        if (tab == ModelTab.ALL) item(key = "phone") {
            Row(Modifier.fillMaxWidth().panel().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconTile(Icons.Outlined.Speed, tint = Moon)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(ui(R.string.device), style = MaterialTheme.typography.titleSmall, color = Ink)
                    val locale = AppLanguage.current(androidx.compose.ui.platform.LocalContext.current).locale
                    Text(ui(R.string.device_ram, "%.1f".format(locale, vm.ramGb)), style = MaterialTheme.typography.labelMedium, color = Moon)
                    Text(ui(R.string.device_free, vm.chip, "%.0f".format(locale, vm.freeGb)), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }
        item(key = "local-models") {
            Column(Modifier.fillMaxWidth().panel().padding(14.dp)) {
                TextButton(onClick = { showImport = !showImport }) {
                    Text(ui(R.string.models_have_file), style = MaterialTheme.typography.titleSmall)
                    Icon(if (showImport) Icons.Outlined.Remove else Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                if (showImport && vm.galleryInstalled) {
                    Text(ui(R.string.local_models_gallery), color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                if (vm.workingWithLocalModels) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (showImport) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (Build.VERSION.SDK_INT >= 30) {
                        TextButton(onClick = {
                            if (Environment.isExternalStorageManager()) vm.findSharedLocalModelFiles()
                            else explainStorageAccess = true
                        }, enabled = !vm.workingWithLocalModels) {
                            Text(ui(R.string.local_models_device))
                        }
                    }
                    TextButton(onClick = { pickFolder.launch(null) }, enabled = !vm.workingWithLocalModels) {
                        Text(ui(R.string.local_models_folder))
                    }
                    TextButton(onClick = { pickFile.launch(arrayOf("*/*")) }, enabled = !vm.workingWithLocalModels) {
                        Text(ui(R.string.local_models_file))
                    }
                }
            }
        }
    }
}

@androidx.annotation.RequiresApi(30)
private fun pickStorageSettingsFallback(
    launcher: androidx.activity.result.ActivityResultLauncher<Intent>,
    vm: AppViewModel,
) {
    try {
        launcher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
    } catch (_: ActivityNotFoundException) {
        vm.error = vm.text(R.string.local_model_failed)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelCard(vm: AppViewModel, m: AiModel, starter: Boolean = false) {
    val ready = vm.ready[m.id] == true
    val active = vm.activeModelId == m.id && ready
    val p = vm.progress[m.id]
    val container = if (starter || active) MaterialTheme.colorScheme.primaryContainer else Surface
    Column(Modifier.fillMaxWidth().panel(color = container).padding(if (starter) 20.dp else 15.dp)) {
        if (starter) Text(ui(if (active) R.string.models_ready else R.string.models_recommendation),
            style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 14.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            IconTile(Icons.Outlined.Memory, tint = if (active) Moon else Amber)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(m.name, style = MaterialTheme.typography.titleMedium)
                if (m.local) Text(ui(R.string.local_model_label), color = Muted, style = MaterialTheme.typography.labelMedium)
                if (starter && !active) Text(ui(R.string.models_on_your_phone), color = Amber, style = MaterialTheme.typography.labelMedium)
            }
            if (ready) Text(m.sizeLabel, style = MaterialTheme.typography.labelMedium, color = Muted)
        }
        val purpose = when {
            m.vision && m.audio -> R.string.models_use_photos_audio
            m.vision -> R.string.models_use_photos
            m.audio -> R.string.models_use_audio
            m.bytes >= 2_000_000_000 -> R.string.models_use_detailed
            else -> R.string.models_use_simple
        }
        Text(ui(purpose), style = MaterialTheme.typography.bodyMedium, color = Muted, modifier = Modifier.padding(top = 10.dp))
        val tradeoff = when {
            m.bytes >= 2_000_000_000 -> R.string.models_tradeoff_big
            m.bytes < 1_000_000_000 -> R.string.models_tradeoff_small
            else -> R.string.models_tradeoff_medium
        }
        Text(ui(tradeoff), style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(top = 5.dp))
        Spacer(Modifier.height(14.dp))
        when {
            p != null -> {
                LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), color = Amber, trackColor = Raised)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(ui(R.string.download_progress, (p * 100).toInt()), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { vm.cancelDownload(m) }) { Text(ui(R.string.cancel)) }
                }
            }
            vm.checkingModel(m.id) -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Amber, strokeWidth = 2.dp)
                Text(ui(R.string.verify_file), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 10.dp))
            }
            ready -> androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                if (active && starter) GlowButton(ui(R.string.models_open_chat)) { vm.screen = Screen.CHAT }
                else if (active) Text(ui(R.string.in_use), color = Amber, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 8.dp))
                else GlowButton(ui(R.string.use)) { vm.selectModel(m) }
                if (vm.updates[m.id] == true) TextButton(onClick = { vm.updateModel(m) }) { Text(ui(R.string.update)) }
                TextButton(onClick = { vm.deleteModel(m) }) { Text(ui(R.string.delete), color = Muted) }
            }
            else -> GlowButton(ui(R.string.download, m.sizeLabel), Modifier.fillMaxWidth()) { vm.download(m) }
        }
    }
}

@Composable
private fun ArtCard(vm: AppViewModel) {
    val m = IMAGE_MODEL
    val p = vm.progress[m.id]
    Column(Modifier.fillMaxWidth().panel().padding(15.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            IconTile(Icons.Outlined.AutoAwesome, tint = Moon)
            Text(m.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (vm.artInstalled) Text(m.sizeLabel, style = MaterialTheme.typography.labelMedium, color = Muted)
        }
        Text(m.localizedDescription(), style = MaterialTheme.typography.bodyMedium, color = Muted, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(14.dp))
        when {
            vm.artInstalled -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ui(R.string.installed), color = Amber, modifier = Modifier.weight(1f))
                TextButton(onClick = vm::deleteArt) { Text(ui(R.string.delete), color = Muted) }
            }
            vm.artInstalling || m.id in vm.verifying -> {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), color = Amber, trackColor = Raised)
                Text(ui(R.string.installing), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
            p != null -> {
                LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), color = Amber, trackColor = Raised)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(ui(R.string.download_progress, (p * 100).toInt()), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { vm.cancelDownload(m) }) { Text(ui(R.string.cancel)) }
                }
            }
            else -> GlowButton(ui(R.string.download, m.sizeLabel), Modifier.fillMaxWidth()) { vm.download(m) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AssistantsScreen(vm: AppViewModel) {
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Assistant?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(ui(R.string.assistants), vm, ui(R.string.assistants_subtitle))
        LazyVerticalGrid(GridCells.Adaptive(160.dp), contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.navigationBarsPadding()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                GlowButton(ui(R.string.create_assistant), Modifier.fillMaxWidth()) { creating = true }
            }
            items(vm.assistants, key = { it.id }) { a ->
                val selected = a.id == vm.currentAssistant.id
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp))
                    .panel(RoundedCornerShape(19.dp), if (selected) Raised else Surface)
                    .clickable(role = Role.Button) { vm.newChat(a) }.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(a.emoji, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                        if (a.custom) IconButton(onClick = { deleting = a }) {
                            Icon(Icons.Outlined.DeleteOutline, ui(R.string.delete_named, a.displayName()), tint = Muted)
                        }
                    }
                    Text(a.displayName(), style = MaterialTheme.typography.titleMedium, color = if (selected) Moon else Ink)
                    Text(a.localizedPurpose(), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }
    }
    if (creating) CreateAssistant(onDismiss = { creating = false }) { e, n, p -> vm.addAssistant(e, n, p); creating = false }
    deleting?.let { a ->
        AlertDialog(onDismissRequest = { deleting = null }, containerColor = Surface,
            title = { Text(ui(R.string.delete_named, a.displayName())) },
            confirmButton = { TextButton(onClick = { vm.deleteAssistant(a); deleting = null }) { Text(ui(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(ui(R.string.cancel)) } })
    }
}

@Composable
private fun Assistant.localizedPurpose() = if (custom) prompt else ui(when (id) {
    "writer" -> R.string.purpose_writer
    "translator" -> R.string.purpose_translator
    "coder" -> R.string.purpose_coder
    "tutor" -> R.string.purpose_tutor
    "summary" -> R.string.purpose_summary
    "ideas" -> R.string.purpose_ideas
    "prompter" -> R.string.purpose_prompter
    "coach" -> R.string.purpose_coach
    else -> R.string.purpose_general
})

@Composable
private fun CreateAssistant(onDismiss: () -> Unit, onCreate: (String, String, String) -> Unit) {
    var emoji by remember { mutableStateOf("🤖") }
    var name by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Surface,
        title = { Text(ui(R.string.new_assistant)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(emoji, { emoji = it.take(4) }, label = { Text("Emoji") }, singleLine = true)
                OutlinedTextField(name, { name = it.take(30) }, label = { Text(ui(R.string.name)) }, singleLine = true)
                OutlinedTextField(prompt, { prompt = it }, label = { Text(ui(R.string.assistant_behavior)) }, minLines = 4)
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank() && prompt.isNotBlank(), onClick = { onCreate(emoji, name, prompt) }) { Text(ui(R.string.create)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(ui(R.string.cancel)) } },
    )
}
