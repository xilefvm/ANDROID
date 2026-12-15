package app.kylqex

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardVoice
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

@Composable
fun ChatScreen(vm: AppViewModel, openDrawer: () -> Unit) {
    var input by vm::draft
    val list = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val ctx = LocalContext.current
    val count = vm.messages.size + (if (vm.streaming != null || vm.status != null) 1 else 0)
    LaunchedEffect(count, vm.streaming?.length) { if (count > 0) list.scrollToItem(count - 1, Int.MAX_VALUE) }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::attach) }
    LaunchedEffect(vm.pendingPhotoPick) {
        if (vm.pendingPhotoPick) { vm.pendingPhotoPick = false; pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }
    val pickDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::attachDoc) }
    LaunchedEffect(vm.pendingDocPick) { if (vm.pendingDocPick) { vm.pendingDocPick = false; pickDoc.launch(DOC_MIME_TYPES) } }

    // Un mismo lanzador de permisos para micrófono y contactos: recuerda qué hacer al concederse.
    var afterGrant by remember { mutableStateOf<() -> Unit>({}) }
    var denied by remember { mutableStateOf("") }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) afterGrant() else vm.error = denied }
    fun withPermission(permission: String, deniedText: String, action: () -> Unit) =
        if (ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED) action()
        else { afterGrant = action; denied = deniedText; ask.launch(permission) }
    val micDenied = ui(R.string.mic_denied)
    fun withMic(action: () -> Unit) = withPermission(Manifest.permission.RECORD_AUDIO, micDenied, action)
    LaunchedEffect(vm.pendingRecord) { if (vm.pendingRecord) { vm.pendingRecord = false; withMic(vm::toggleRecording) } }
    val runCard: (PhoneAction) -> Unit = { a ->
        if (a.needsContacts) withPermission(Manifest.permission.READ_CONTACTS, vm.text(R.string.contacts_denied, a.who)) { vm.runCard(a) }
        else vm.runCard(a)
    }

    if (vm.voiceMode) return VoiceMode(vm)

    fun submit(text: String) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val before = vm.messages.size
        vm.send(text)
        if (vm.messages.size > before) input = ""
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().navigationBarsPadding()) {
        TopBar(vm, openDrawer) { withMic(vm::startVoice) }

        Box(Modifier.weight(1f)) {
            if (count == 0) Welcome(vm)
            else LazyColumn(state = list, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)) {
                itemsIndexed(vm.messages, contentType = { _, m -> if (m.user) "user" else "kylqex" }) { i, m ->
                    Message(vm, m, last = i == vm.messages.lastIndex, runCard = runCard)
                }
                if (vm.status != null || vm.streaming != null) item(contentType = "live") {
                    val s = vm.streaming
                    if (s.isNullOrEmpty()) Thinking(vm.status ?: ui(R.string.thinking)) else Message(vm, Msg(false, s), live = true, runCard = runCard)
                }
            }
        }

        Attachments(vm)
        Composer(vm, input, { input = it }, ::submit,
            onDoc = { pickDoc.launch(DOC_MIME_TYPES) },
            onPhoto = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onRecord = { withMic(vm::toggleRecording) },
            onDictate = { withMic { vm.dictate { input = it } } })
    }
}

@Composable
private fun TopBar(vm: AppViewModel, openDrawer: () -> Unit, onVoice: () -> Unit) =
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = openDrawer) { Icon(Icons.Outlined.History, ui(R.string.history), tint = Moon) }
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = ui(R.string.assistants)) { vm.screen = Screen.ASSISTANTS }
                    .heightIn(min = 48.dp).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(vm.currentAssistant.displayName(), style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.Outlined.ExpandMore, null, Modifier.size(19.dp), tint = Muted)
            }
            IconButton(onClick = onVoice) { Icon(Icons.Outlined.GraphicEq, ui(R.string.voice_chat), tint = Amber) }
            IconButton(onClick = { vm.newChat(PRESETS.first()) }) { Icon(Icons.Outlined.Add, ui(R.string.new_chat)) }
        }
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            val active = vm.activeModel
            Row(
                Modifier.weight(1f).clip(CircleShape).heightIn(min = 40.dp).clickable(role = Role.Button,
                    onClickLabel = ui(R.string.models)) { vm.screen = Screen.MODELS }.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(7.dp).background(if (active != null) Moon else Muted, CircleShape))
                Text(active?.name ?: ui(R.string.choose_chat_model), Modifier.padding(start = 8.dp),
                    color = Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            ProfilePicker(vm)
        }
    }

@Composable
private fun Welcome(vm: AppViewModel) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
) {
    val isSkill = vm.currentAssistant.id.startsWith("skill-")
    val heroShape = RoundedCornerShape(28.dp)
    Box(
        Modifier.fillMaxWidth().clip(heroShape).background(Brush.linearGradient(listOf(Surface, Raised, Night)))
            .border(1.dp, Line, heroShape).heightIn(min = 200.dp),
    ) {
        KylqexCore(220.dp, Modifier.align(Alignment.CenterEnd).offset(x = 48.dp, y = (-14).dp), energy = 0.15f)
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(Surface, Surface.copy(alpha = 0.48f), Color.Transparent))))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.82f).padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(if (isSkill) vm.currentAssistant.displayName() else ui(R.string.welcome_question),
                style = MaterialTheme.typography.displaySmall, color = Ink)
            Text(ui(if (isSkill) R.string.fill_skill else R.string.local_only), color = Moon, style = MaterialTheme.typography.labelMedium)
        }
    }
    Spacer(Modifier.height(16.dp))
    if (vm.activeModel == null) {
        val rec = vm.recommended
        Column(Modifier.fillMaxWidth().panel().padding(20.dp)) {
            IconTile(Icons.Outlined.Memory, tint = Moon)
            Text(ui(R.string.choose_first_model), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium)
            Text(if (rec == null) ui(R.string.browse_models)
                else ui(R.string.recommended_model, rec.name, rec.sizeLabel),
                color = Muted, modifier = Modifier.padding(vertical = 10.dp))
            GlowButton(ui(R.string.view_models)) { vm.screen = Screen.MODELS }
        }
    } else if (!isSkill && vm.visibleSkills.isNotEmpty()) {
        Text(ui(R.string.getting_started), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 10.dp))
        val suggestions = vm.visibleSkills.filter { it.input == SkillInput.TEXT }.take(4)
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            suggestions.chunked(2).forEach { group ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    group.forEach { original ->
                        val s = original.localized()
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(17.dp)).panel(RoundedCornerShape(17.dp))
                            .clickable(role = Role.Button) { vm.startSkill(s) }.heightIn(min = 98.dp).padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SkillIcon(s)
                            Text(s.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (group.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** Botón principal: la única superficie que lleva la luz del núcleo. */
@Composable
fun GlowButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Text(label, color = Night, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = modifier
        .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
        .clip(RoundedCornerShape(15.dp)).background(Glow).clickable(enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 14.dp))

/** Miniatura desde archivo local (las fotos ya vienen reducidas a ≤1024 px). */
@Composable
private fun Thumb(path: String, modifier: Modifier) {
    val bmp = remember(path) { BitmapFactory.decodeFile(path)?.asImageBitmap() }
    if (bmp != null) Image(bmp, null, modifier, contentScale = ContentScale.Crop)
}

@Composable
private fun Message(vm: AppViewModel, m: Msg, last: Boolean = false, live: Boolean = false, runCard: (PhoneAction) -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    when {
        m.doc != null -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Row(Modifier.widthIn(max = 300.dp).panel(RoundedCornerShape(20.dp), Raised).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Description, null, tint = Amber, modifier = Modifier.size(28.dp))
                Column(Modifier.padding(start = 12.dp)) {
                    Text(m.text, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(ui(R.string.ready_to_chat), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }
        m.user -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            m.image?.let { Thumb(it, Modifier.width(200.dp).aspectRatio(1f).clip(RoundedCornerShape(20.dp))) }
            m.audio?.let { AudioChip(ui(R.string.voice_note)) }
            Text((if (m.art) "🎨 " else "") + m.text, modifier = Modifier.widthIn(max = 300.dp)
                .panel(RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp), Raised).padding(horizontal = 16.dp, vertical = 12.dp))
        }
        m.image != null -> Column(Modifier.widthIn(max = 320.dp)) {
            Thumb(m.image, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)))
            IconButton(onClick = { vm.saveImage(m.image) }) { Icon(Icons.Outlined.Download, ui(R.string.save_to_gallery), tint = Muted) }
        }
        else -> Column(Modifier.fillMaxWidth().animateContentSize()) {
            Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                KylqexCore(26.dp, energy = if (live) 1f else 0f)
                Text(vm.currentAssistant.displayName(), Modifier.padding(start = 7.dp),
                    color = Moon, style = MaterialTheme.typography.labelMedium)
            }
            if (m.text.isNotEmpty()) SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    parseMarkdown(m.text, Amber).forEach { b ->
                        when (b) {
                            is Block.Text -> Text(b.text, style = MaterialTheme.typography.bodyLarge)
                            is Block.Code -> Text(b.code, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = Moon,
                                modifier = Modifier.fillMaxWidth().panel(RoundedCornerShape(14.dp)).horizontalScroll(rememberScrollState()).padding(14.dp))
                            is Block.Table -> Table(b)
                        }
                    }
                }
            }
            m.actions.forEach { ActionCard(it, runCard) }
            if (!live && m.text.isNotEmpty()) Row {
                val speaking = vm.speech.speaking == m.text
                SmallAction(if (speaking) Icons.Outlined.StopCircle else Icons.AutoMirrored.Outlined.VolumeUp,
                    if (speaking) ui(R.string.stop_reading) else ui(R.string.read_aloud), if (speaking) Coral else Muted) { vm.speech.toggleSpeak(m.text) }
                SmallAction(Icons.Outlined.ContentCopy, ui(R.string.copy)) { clipboard.setText(AnnotatedString(m.text)); vm.error = vm.text(R.string.copied) }
                SmallAction(Icons.Outlined.Share, ui(R.string.share)) {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, m.text), null))
                }
                if (last) SmallAction(Icons.Outlined.Refresh, ui(R.string.retry_answer)) { vm.retry() }
            }
        }
    }
}

@Composable
private fun SmallAction(icon: ImageVector, label: String, tint: Color = Muted, onClick: () -> Unit) =
    IconButton(onClick = onClick) { Icon(icon, label, tint = tint, modifier = Modifier.size(19.dp)) }

/** Tarjeta de una acción del móvil: dice exactamente qué hará y solo lo hace al tocarla. */
@Composable
private fun ActionCard(a: PhoneAction, run: (PhoneAction) -> Unit) = Row(
    Modifier.padding(top = 10.dp).fillMaxWidth().border(1.dp, Line, RoundedCornerShape(22.dp)).padding(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(a.emoji, style = MaterialTheme.typography.headlineSmall)
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(a.localizedTitle(), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val detail = a.localizedDetail()
        if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
    GlowButton(a.localizedButton()) { run(a) }
}

@Composable
private fun AudioChip(label: String, onRemove: (() -> Unit)? = null) = Row(
    Modifier.panel(CircleShape, Raised).padding(start = 12.dp, end = if (onRemove != null) 4.dp else 14.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(Icons.Outlined.KeyboardVoice, null, tint = Amber, modifier = Modifier.size(18.dp))
    Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp))
    if (onRemove != null) IconButton(onClick = onRemove, Modifier.size(32.dp)) { Icon(Icons.Outlined.Close, ui(R.string.remove_audio), Modifier.size(16.dp)) }
}

@Composable
private fun Table(t: Block.Table) {
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.horizontalScroll(rememberScrollState()).border(1.dp, Line, shape).clip(shape)) {
        @Composable fun Row(cells: List<AnnotatedString>, header: Boolean, odd: Boolean) = androidx.compose.foundation.layout.Row(
            Modifier.background(if (header) Raised else if (odd) Surface else Color.Transparent),
        ) {
            cells.forEach { c ->
                Text(c, style = MaterialTheme.typography.bodyMedium, fontWeight = if (header) FontWeight.SemiBold else null,
                    modifier = Modifier.width(140.dp).padding(horizontal = 12.dp, vertical = 9.dp))
            }
        }
        Row(t.header, header = true, odd = false)
        t.rows.forEachIndexed { i, r -> Row(r, header = false, odd = i % 2 == 1) }
    }
}

@Composable
private fun Thinking(label: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    KylqexCore(40.dp, energy = 1f)
    Text(label, style = MaterialTheme.typography.bodyMedium, color = Muted, modifier = Modifier.padding(start = 6.dp))
}

/** Lo que acompañará al siguiente mensaje: documento activo, foto, nota de voz o modo imagen. */
@Composable
private fun Attachments(vm: AppViewModel) = Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    vm.activeDoc?.let { d ->
            Text(ui(R.string.doc_questions, d.text), style = MaterialTheme.typography.labelLarge, color = Moon, maxLines = 1,
            modifier = Modifier.padding(top = 6.dp).panel(CircleShape, Raised).padding(horizontal = 14.dp, vertical = 8.dp))
    }
    vm.attachment?.let { path ->
        Box(Modifier.padding(top = 6.dp)) {
            Thumb(path, Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)))
            IconButton(onClick = vm::removeAttachment, Modifier.align(Alignment.TopEnd).size(28.dp).background(Night.copy(alpha = 0.7f), CircleShape)) {
                Icon(Icons.Outlined.Close, ui(R.string.remove_photo), Modifier.size(16.dp))
            }
        }
    }
    vm.audioAttachment?.let { Box(Modifier.padding(top = 6.dp)) { AudioChip(ui(R.string.voice_ready), vm::removeAudio) } }
    if (vm.recorder.recording) {
        val blink by rememberInfiniteTransition(label = "rec").animateFloat(0.3f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "b")
        Row(Modifier.padding(top = 6.dp).panel(CircleShape, Raised).clickable(role = Role.Button) { vm.toggleRecording() }
            .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).graphicsLayer { alpha = blink }.background(Coral, CircleShape))
            Text(ui(R.string.recording), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
        }
    }
    if (vm.artMode) Row(
        Modifier.padding(top = 6.dp).clip(CircleShape).background(Glow).clickable(role = Role.Button) { vm.artMode = false }
            .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(ui(R.string.image_mode), style = MaterialTheme.typography.labelLarge, color = Night)
        Icon(Icons.Outlined.Close, ui(R.string.exit_image), Modifier.padding(start = 6.dp).size(16.dp), tint = Night)
    }
}

@Composable
private fun Composer(
    vm: AppViewModel, input: String, onInput: (String) -> Unit, submit: (String) -> Unit,
    onDoc: () -> Unit, onPhoto: () -> Unit, onRecord: () -> Unit, onDictate: () -> Unit,
) = Row(
    Modifier.padding(start = 12.dp, end = 12.dp, top = 7.dp, bottom = 8.dp).fillMaxWidth()
        .panel(RoundedCornerShape(22.dp), Raised).padding(5.dp),
    verticalAlignment = Alignment.Bottom,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.Add, ui(R.string.attach), tint = Moon) }
        DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = Raised, shape = RoundedCornerShape(20.dp)) {
            DropdownMenuItem(text = { Text(ui(R.string.attach_document)) }, leadingIcon = { Icon(Icons.Outlined.Description, null) },
                onClick = { menu = false; onDoc() })
            if (vm.activeModel?.vision == true) DropdownMenuItem(text = { Text(ui(R.string.attach_photo)) },
                leadingIcon = { Icon(Icons.Outlined.Image, null) }, onClick = { menu = false; onPhoto() })
            if (vm.activeModel?.audio == true) DropdownMenuItem(text = { Text(if (vm.recorder.recording) ui(R.string.finish_voice) else ui(R.string.record_voice)) },
                leadingIcon = { Icon(Icons.Outlined.KeyboardVoice, null) }, onClick = { menu = false; onRecord() })
            if (vm.artSupported) DropdownMenuItem(text = { Text(ui(R.string.create_image)) }, leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null) },
                onClick = { menu = false; vm.removeAttachment(); vm.artMode = true })
        }
    }
    BasicTextField(
        input, onInput, modifier = Modifier.weight(1f).padding(vertical = 13.dp, horizontal = 4.dp), maxLines = 6,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink), cursorBrush = SolidColor(Amber),
        decorationBox = { inner ->
            if (input.isEmpty()) Text(when {
                vm.artMode -> ui(R.string.describe_image)
                vm.speech.listening -> ui(R.string.listening)
                vm.audioAttachment != null -> ui(R.string.ask_audio)
                else -> ui(R.string.ask_anything)
            }, color = Muted, style = MaterialTheme.typography.bodyLarge)
            inner()
        },
    )
    val canSend = input.isNotBlank() || vm.audioAttachment != null
    val mic = !canSend && !vm.generating
    val lit = vm.generating || canSend || vm.speech.listening
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(if (lit) Glow else SolidColor(Surface))
            .clickable(role = Role.Button, onClickLabel = if (vm.generating) ui(R.string.stop_generation) else null) {
                when {
                    vm.generating -> vm.stop()
                    mic -> onDictate()
                else -> submit(input.ifBlank { vm.text(R.string.answer_audio) })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            vm.generating -> Icon(Icons.Outlined.StopCircle, ui(R.string.stop_generation), tint = Night)
            mic && vm.speech.listening -> Icon(Icons.Outlined.StopCircle, ui(R.string.stop_listening), tint = Night)
            mic -> Icon(Icons.Default.Mic, ui(R.string.dictate), tint = Moon)
            else -> Icon(Icons.AutoMirrored.Filled.Send, ui(R.string.send), tint = Night, modifier = Modifier.size(20.dp))
        }
    }
}
