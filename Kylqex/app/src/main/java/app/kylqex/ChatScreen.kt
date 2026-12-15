package app.kylqex

import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.delay
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import android.content.ClipData
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.DragInteraction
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
import androidx.compose.foundation.text.input.TextFieldLineLimits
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
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardVoice
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

@Composable
fun ChatScreen(vm: AppViewModel) {
    var input by vm::draft
    val list = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current
    val ctx = LocalContext.current
    // derivedStateOf: la pantalla solo se recompone cuando cambia el resultado, no en cada fragmento de texto.
    val hasLiveReply by remember { derivedStateOf { vm.streaming != null || vm.status != null } }
    val count by remember {
        derivedStateOf { vm.messages.size + (if (hasLiveReply) 1 else 0) + (if (vm.showReplyControls) 1 else 0) }
    }
    var followReply by remember { mutableStateOf(true) }
    LaunchedEffect(vm.activeModel, vm.chatSessionId, vm.profile, vm.activeDoc?.doc) { vm.prepareChatModel() }
    LaunchedEffect(list) {
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start) followReply = false }
    }
    LaunchedEffect(count, followReply) {
        if (count > 0 && followReply) list.scrollToItem(count - 1, Int.MAX_VALUE)
    }
    // Mientras se escribe, seguir el final como mucho cada 150 ms: no hace falta un scroll por cada fragmento.
    LaunchedEffect(followReply) {
        if (followReply) snapshotFlow { vm.streaming?.length }.conflate().collect {
            if (followReply && count > 0) list.scrollToItem(count - 1, Int.MAX_VALUE)
            delay(150)
        }
    }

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
        if (vm.messages.size > before) {
            input = ""
            followReply = true
            keyboard?.hide()
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().navigationBarsPadding()) {
        TopBar(vm) { withMic(vm::startVoice) }
        if (vm.chatSaveFailed) Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).panel().padding(10.dp)) {
            Text(ui(R.string.chat_save_failed), color = MaterialTheme.colorScheme.error)
            TextButton(onClick = vm::saveChatAgain) { Text(ui(R.string.chat_save_again)) }
        }

        Box(Modifier.weight(1f)) {
            if (count == 0) Welcome(vm) { starter ->
                if (input.isBlank()) input = starter + " "
                focus.requestFocus()
                keyboard?.show()
            }
            else LazyColumn(state = list, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)) {
                itemsIndexed(vm.messages, contentType = { _, m -> if (m.user) "user" else "kylqex" }) { i, m ->
                    Message(vm, m, last = i == vm.messages.lastIndex && vm.pendingQuestion == null, runCard = runCard)
                }
                if (hasLiveReply) item(contentType = "live") {
                    val s = vm.streaming
                    if (s.isNullOrEmpty()) Thinking(vm.status ?: ui(R.string.chat_writing))
                    else Message(vm, Msg(false, s, replyAssistantId = vm.respondingAssistantId), live = true, runCard = runCard)
                }
                if (vm.showReplyControls) item(key = "reply-controls", contentType = "reply-controls") { ReplyControls(vm) }
            }
            if (!followReply && count > 0 && list.canScrollForward) {
                IconButton(onClick = { followReply = true },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).panel(CircleShape, Raised)) {
                    Icon(Icons.Outlined.ArrowDownward, ui(R.string.jump_to_latest), tint = Ink)
                }
            }
        }

        if (!vm.showReplyControls && !vm.generating && !vm.draftCanSend) DraftModelSetup(vm)
        if (vm.canCompose || vm.generating) {
            if (vm.translatorMode) OutlinedTextField(
                vm.translationTarget, vm::changeTranslationTarget,
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                label = { Text(ui(R.string.translation_target)) },
                placeholder = { Text(ui(R.string.translation_target_hint)) },
                singleLine = true,
                enabled = !vm.generating && !vm.showReplyControls,
            )
            Attachments(vm)
            Composer(vm, input, { input = it }, ::submit, focus,
                onDoc = { pickDoc.launch(DOC_MIME_TYPES) },
                onPhoto = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onRecord = { withMic(vm::toggleRecording) },
                onDictate = { withMic { vm.dictate { input = it } } })
        }
    }
}

@Composable
private fun TopBar(vm: AppViewModel, onVoice: () -> Unit) =
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
        .panel(RoundedCornerShape(22.dp)).padding(horizontal = 4.dp, vertical = 3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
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
            IconButton(onClick = onVoice, enabled = !vm.translatorMode && vm.activeModel != null && !vm.generating && !vm.showReplyControls) {
                Icon(Icons.Outlined.GraphicEq, ui(R.string.voice_chat))
            }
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
                Text(if (active != null) ui(R.string.chat_ready_status) else ui(R.string.chat_first_setup), Modifier.padding(start = 8.dp),
                    color = if (active == null) Amber else Ink, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            ProfilePicker(vm)
        }
    }

@Composable
private fun Welcome(vm: AppViewModel, onStarter: (String) -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
) {
    val isSkill = vm.currentAssistant.id.startsWith("skill-")
    val heroShape = RoundedCornerShape(28.dp)
    Box(
        Modifier.fillMaxWidth().clip(heroShape).background(Brush.linearGradient(listOf(
            MaterialTheme.colorScheme.primaryContainer, Raised, Night,
        )))
            .border(1.dp, Line, heroShape).heightIn(min = 200.dp),
    ) {
        KylqexCore(185.dp, Modifier.align(Alignment.CenterEnd).offset(x = 40.dp, y = (-16).dp))
        val backdrop = MaterialTheme.colorScheme.primaryContainer
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(backdrop, backdrop.copy(alpha = 0.62f), Color.Transparent))))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.82f).padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(when {
                !vm.canCompose -> ui(R.string.chat_install_title)
                isSkill || vm.translatorMode -> vm.currentAssistant.displayName()
                else -> ui(R.string.welcome_question)
            },
                style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(ui(if (isSkill) R.string.fill_skill else R.string.local_only), color = Muted, style = MaterialTheme.typography.labelMedium)
        }
    }
    Spacer(Modifier.height(16.dp))
    if (!isSkill && !vm.translatorMode && vm.canCompose) {
        val starters = listOf(
            Triple(Icons.Outlined.Lightbulb, R.string.chat_example_explain, R.string.chat_starter_explain),
            Triple(Icons.Outlined.EditNote, R.string.chat_example_write, R.string.chat_starter_write),
            Triple(Icons.Outlined.Description, R.string.chat_example_summary, R.string.chat_starter_summary),
        )
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            for ((icon, label, prompt) in starters) {
                val starter = ui(prompt)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).panel(RoundedCornerShape(18.dp))
                    .clickable(role = Role.Button) { onStarter(starter) }.padding(9.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(icon)
                    Text(ui(label), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
private fun DraftModelSetup(vm: AppViewModel) {
    val model = vm.draftSetupModel
    val progress = model?.let { vm.progress[it.id] }?.coerceIn(0f, 1f)
    val checking = model != null && vm.checkingModel(model.id)
    val label = when {
        vm.attachment != null && vm.audioAttachment != null -> R.string.chat_prepare_media
        vm.attachment != null -> R.string.chat_prepare_photo
        vm.audioAttachment != null -> R.string.chat_prepare_audio
        else -> R.string.chat_prepare
    }
    Column(Modifier.fillMaxWidth().padding(12.dp).panel().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (progress != null || checking) {
            Text(when {
                checking -> ui(R.string.chat_checking_download)
                !vm.internet -> ui(R.string.chat_waiting_connection)
                else -> ui(R.string.download_progress, ((progress ?: 0f) * 100).toInt())
            }, style = MaterialTheme.typography.bodyMedium)
            if (checking) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator(progress = { progress ?: 0f }, modifier = Modifier.fillMaxWidth())
            if (progress != null) TextButton(onClick = { vm.cancelDownload(model) }) { Text(ui(R.string.cancel)) }
        } else if (model != null && vm.internet) {
            GlowButton(ui(label, vm.downloadSize(model.bytes)), Modifier.fillMaxWidth()) { vm.download(model) }
        } else {
            vm.draftModelAvailability()?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodyMedium) }
            if (!vm.refreshingCatalog) TextButton(onClick = { vm.refreshCatalog(force = true) }) { Text(ui(R.string.chat_try_again)) }
        }
        TextButton(onClick = { vm.screen = Screen.MODELS }) { Text(ui(R.string.view_models)) }
    }
}

@Composable
private fun ReplyControls(vm: AppViewModel) {
    val question = vm.pendingQuestion ?: return
    val stage = question.request?.stage ?: return
    val installing = stage == ReplyStage.INSTALLING
    val model = if (installing) vm.queuedModel else vm.chatSetupModel
    val percentage = model?.let { vm.progress[it.id] }?.coerceIn(0f, 1f)
    val readiness = vm.modelAvailability(question)
    val hint = when (stage) {
        ReplyStage.PREPARE, ReplyStage.ANSWERING -> null
        ReplyStage.INSTALLING -> when {
            model != null && vm.checkingModel(model.id) -> ui(R.string.chat_checking_download)
            !vm.internet -> ui(R.string.chat_waiting_connection)
            percentage != null -> ui(R.string.download_progress, (percentage * 100).toInt())
            else -> ui(R.string.chat_starting_download)
        }
        ReplyStage.DOWNLOAD_FAILED -> ui(R.string.chat_retry_download_hint)
        ReplyStage.MODEL_FAILED -> ui(R.string.chat_retry_model_hint)
        ReplyStage.RESPONSE_FAILED -> ui(R.string.chat_retry_response_hint)
        ReplyStage.ATTACHMENT_MISSING -> ui(R.string.chat_attachment_missing)
        ReplyStage.INTERRUPTED -> ui(R.string.chat_interrupted)
    }
    val offer = when {
        stage == ReplyStage.DOWNLOAD_FAILED -> R.string.chat_retry_prepare
        question.image != null && question.audio != null -> R.string.chat_prepare_media
        question.image != null -> R.string.chat_prepare_photo
        question.audio != null -> R.string.chat_prepare_audio
        else -> R.string.chat_prepare
    }
    Column(Modifier.fillMaxWidth().panel(color = MaterialTheme.colorScheme.primaryContainer).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(ui(when {
            installing -> R.string.chat_preparing_device
            vm.chatSaveFailed -> R.string.chat_question_pending
            else -> R.string.chat_question_saved
        }),
            style = MaterialTheme.typography.titleMedium)
        if (hint != null) Text(hint, color = Muted, style = MaterialTheme.typography.bodyMedium)
        if (installing) {
            if (percentage != null) LinearProgressIndicator(progress = { percentage }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = vm::stopPreparingReply) { Text(ui(R.string.chat_stop_preparing)) }
        } else {
            if (!vm.canAnswerPending && (model == null || !vm.internet) && readiness != null) {
                Text(readiness, color = Muted, style = MaterialTheme.typography.bodyMedium)
            }
            when {
                stage == ReplyStage.ATTACHMENT_MISSING -> Unit
                vm.canAnswerPending -> GlowButton(ui(if (stage == ReplyStage.PREPARE) R.string.chat_answer_now else R.string.chat_try_again),
                    Modifier.fillMaxWidth(), onClick = vm::retry)
                model != null && vm.internet -> GlowButton(ui(offer, vm.downloadSize(model.bytes)), Modifier.fillMaxWidth()) {
                    vm.preparePendingReply(model)
                }
                !vm.refreshingCatalog -> TextButton(onClick = { vm.refreshCatalog(force = true) }) { Text(ui(R.string.chat_try_again)) }
            }
            TextButton(onClick = vm::editPendingReply) { Text(ui(R.string.chat_edit_question)) }
        }
    }
}

/** Botón principal: la única superficie que lleva la luz del núcleo. */
@Composable
fun GlowButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Text(label, color = OnAccent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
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
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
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
            val bubbleText = (if (m.art) "🎨 " else "") + m.text
            val codeColor = Amber
            val body = remember(bubbleText, codeColor) { formatDraftLists(bubbleText, codeColor) }
            Text(body, modifier = Modifier.widthIn(max = 300.dp)
                .panel(RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp), MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 16.dp, vertical = 12.dp),
                color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.bodyLarge)
        }
        m.image != null -> Column(Modifier.widthIn(max = 320.dp)) {
            Thumb(m.image, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)))
            IconButton(onClick = { vm.saveImage(m.image) }) { Icon(Icons.Outlined.Download, ui(R.string.save_to_gallery), tint = Muted) }
        }
        else -> Column(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                KylqexCore(26.dp)
                val responder = m.replyAssistantId?.let(vm::assistantFor) ?: vm.currentAssistant
                Text(responder.displayName(), Modifier.padding(start = 7.dp),
                    color = Moon, style = MaterialTheme.typography.labelMedium)
            }
            if (live) Text(m.text, style = MaterialTheme.typography.bodyLarge)
            else if (m.text.isNotEmpty()) SelectionContainer {
                val codeColor = Amber
                val blocks = remember(m.text, codeColor) { parseMarkdown(m.text, codeColor) }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    blocks.forEach { b ->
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
                SmallAction(Icons.Outlined.ContentCopy, ui(R.string.copy)) { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("", m.text))) }; vm.error = vm.text(R.string.copied) }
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
    Text(label, style = MaterialTheme.typography.bodyMedium, color = Muted,
        modifier = Modifier.padding(start = 6.dp).semantics { liveRegion = LiveRegionMode.Polite })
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
            IconButton(onClick = vm::removeAttachment, Modifier.align(Alignment.TopEnd).size(40.dp).background(Color.Black.copy(alpha = 0.7f), CircleShape)) {
                Icon(Icons.Outlined.Close, ui(R.string.remove_photo), Modifier.size(16.dp), tint = Color.White)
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
        Text(ui(R.string.image_mode), style = MaterialTheme.typography.labelLarge, color = OnAccent)
        Icon(Icons.Outlined.Close, ui(R.string.exit_image), Modifier.padding(start = 6.dp).size(16.dp), tint = OnAccent)
    }
}

@Composable
private fun Composer(
    vm: AppViewModel, input: String, onInput: (String) -> Unit, submit: (String) -> Unit,
    focus: FocusRequester,
    onDoc: () -> Unit, onPhoto: () -> Unit, onRecord: () -> Unit, onDictate: () -> Unit,
) = Row(
    Modifier.padding(start = 12.dp, end = 12.dp, top = 7.dp, bottom = 8.dp).fillMaxWidth()
        .panel(RoundedCornerShape(24.dp), Surface).padding(5.dp),
    verticalAlignment = Alignment.Bottom,
) {
    val locked = vm.showReplyControls || vm.readingAttachment
    val keyboard = LocalSoftwareKeyboardController.current
    var menu by remember { mutableStateOf(false) }
    if (!vm.translatorMode) Box {
        IconButton(onClick = { menu = true }, enabled = !locked && !vm.generating) { Icon(Icons.Outlined.Add, ui(R.string.attach)) }
        DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = Raised, shape = RoundedCornerShape(20.dp)) {
            DropdownMenuItem(text = { Text(ui(R.string.chat_insert_bullets)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, null) }, onClick = {
                    menu = false
                    onInput(appendListMarker(input, ordered = false))
                    focus.requestFocus()
                    keyboard?.show()
                })
            DropdownMenuItem(text = { Text(ui(R.string.chat_insert_numbers)) },
                leadingIcon = { Icon(Icons.Outlined.FormatListNumbered, null) }, onClick = {
                    menu = false
                    onInput(appendListMarker(input, ordered = true))
                    focus.requestFocus()
                    keyboard?.show()
                })
            DropdownMenuItem(text = { Text(ui(R.string.attach_document)) }, leadingIcon = { Icon(Icons.Outlined.Description, null) },
                onClick = { menu = false; onDoc() })
            DropdownMenuItem(text = { Text(ui(R.string.attach_photo)) },
                leadingIcon = { Icon(Icons.Outlined.Image, null) }, onClick = { menu = false; onPhoto() })
            DropdownMenuItem(text = { Text(if (vm.recorder.recording) ui(R.string.finish_voice) else ui(R.string.record_voice)) },
                leadingIcon = { Icon(Icons.Outlined.KeyboardVoice, null) }, onClick = { menu = false; onRecord() })
            if (vm.artSupported) DropdownMenuItem(text = { Text(ui(R.string.create_image)) }, leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null) },
                onClick = { menu = false; vm.removeAttachment(); vm.artMode = true })
        }
    }
    BasicTextField(
        vm.draftField, modifier = Modifier.weight(1f).focusRequester(focus).padding(vertical = 13.dp, horizontal = 4.dp),
        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6), enabled = !locked,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink), cursorBrush = SolidColor(Amber),
        decorator = { inner ->
            if (input.isEmpty()) Text(when {
                vm.translatorMode -> ui(R.string.translation_source)
                vm.artMode -> ui(R.string.describe_image)
                vm.speech.listening -> ui(R.string.listening)
                vm.audioAttachment != null -> ui(R.string.ask_audio)
                vm.attachment != null -> ui(R.string.chat_ask_photo)
                else -> ui(R.string.ask_anything)
            }, color = Muted, style = MaterialTheme.typography.bodyLarge)
            inner()
        },
    )
    val canSend = input.isNotBlank() || vm.audioAttachment != null || vm.attachment != null
    val mic = !canSend && !vm.generating
    val lit = vm.generating || canSend || vm.speech.listening
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(if (lit) Glow else SolidColor(Surface))
            .clickable(enabled = vm.generating || !locked && (!canSend || vm.draftCanSend &&
                (!vm.translatorMode || vm.translationTarget.isNotBlank())), role = Role.Button,
                onClickLabel = if (vm.generating) ui(R.string.stop_generation) else null) {
                when {
                    vm.generating -> vm.stop()
                    mic -> onDictate()
                    else -> submit(input.ifBlank {
                        vm.text(if (vm.audioAttachment != null) R.string.answer_audio else R.string.chat_photo_prompt)
                    })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            vm.generating -> Icon(Icons.Outlined.StopCircle, ui(R.string.stop_generation), tint = OnAccent)
            mic && vm.speech.listening -> Icon(Icons.Outlined.StopCircle, ui(R.string.stop_listening), tint = OnAccent)
            mic -> Icon(Icons.Default.Mic, ui(R.string.dictate), tint = Moon)
            else -> Icon(Icons.AutoMirrored.Filled.Send, ui(R.string.send), tint = OnAccent, modifier = Modifier.size(20.dp))
        }
    }
}
