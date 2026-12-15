package app.kylqex

import android.os.Bundle
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLanguage.localizedContext(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: AppViewModel = viewModel()
            val dark = vm.themeMode.isDark()
            SideEffect {
                val transparent = android.graphics.Color.TRANSPARENT
                val bars = if (dark) SystemBarStyle.dark(transparent)
                    else SystemBarStyle.light(transparent, android.graphics.Color.BLACK)
                enableEdgeToEdge(bars, bars)
            }
            KylqexTheme(dark) {
                BoxWithConstraints(Modifier.fillMaxSize().background(Night), contentAlignment = Alignment.Center) {
                    if (maxWidth > maxHeight) {
                        Column(Modifier.width(minOf(maxWidth, maxHeight * 0.72f)).fillMaxHeight()) { App(vm) }
                    } else App(vm)
                }
            }
        }
    }
}

/** "Hoy", "Ayer", "Esta semana" o "Antes": agrupa los chats como los recuerda una persona. */
fun dayGroup(updated: Long, today: LocalDate = LocalDate.now()): String {
    val d = Instant.ofEpochMilli(updated).atZone(ZoneId.systemDefault()).toLocalDate()
    return when {
        d == today -> "Hoy"
        d == today.minusDays(1) -> "Ayer"
        d.isAfter(today.minusDays(7)) -> "Esta semana"
        else -> "Antes"
    }
}

@Composable
fun App(vm: AppViewModel) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val state = rememberSaveableStateHolder()
    // Los teclados flotantes y físicos pueden anunciarse sin ocupar el borde inferior.
    val showDock = !vm.voiceMode && WindowInsets.ime.getBottom(LocalDensity.current) == 0
    fun go(action: () -> Unit) { action(); scope.launch { drawer.close() } }

    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(!drawer.isOpen && vm.screen != Screen.CHAT) {
        vm.screen = if (vm.screen == Screen.MORE) Screen.CHAT else Screen.MORE
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = Surface, drawerShape = RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp)) {
                DrawerContent(vm, ::go, onClose = { scope.launch { drawer.close() } })
            }
        },
    ) {
        NightSky {
            LaunchedEffect(vm.error) { if (vm.error != null) { delay(4500); vm.error = null } }
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).then(if (showDock) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier)) {
                    AnimatedContent(vm.screen, transitionSpec = { fadeIn(tween(190)) togetherWith fadeOut(tween(100)) }, label = "screen") { s ->
                        state.SaveableStateProvider(s.name) {
                            when (s) {
                                Screen.CHAT -> ChatScreen(vm)
                                Screen.MORE -> MoreScreen(vm)
                                Screen.MODELS -> ModelsScreen(vm)
                                Screen.ASSISTANTS -> AssistantsScreen(vm)
                                Screen.SKILLS -> SkillsScreen(vm)
                                Screen.PROMPTS -> PromptLabScreen(vm)
                                Screen.SETTINGS -> SettingsScreen(vm)
                            }
                        }
                    }
                }
                if (showDock) NavigationDock(vm.screen, drawer.isOpen, onSelect = { page -> go { vm.screen = page } },
                    onHistory = { scope.launch { drawer.open() } })
            }
            // Avisos: aparecen desde abajo y se van solos.
            AnimatedVisibility(vm.error != null, Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                Text(vm.error.orEmpty(), color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.bodyMedium, modifier = Modifier
                    .navigationBarsPadding().imePadding().padding(start = 16.dp, end = 16.dp, bottom = 92.dp)
                    .panel(RoundedCornerShape(18.dp), MaterialTheme.colorScheme.secondaryContainer)
                    .clickable { vm.error = null }.padding(horizontal = 18.dp, vertical = 14.dp))
            }
        }
    }
}

@Composable
private fun DrawerContent(vm: AppViewModel, go: (() -> Unit) -> Unit, onClose: () -> Unit) =
    Column(Modifier.statusBarsPadding().padding(top = 8.dp)) {
    var pendingDelete by rememberSaveable { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        KylqexCore(54.dp)
        Spacer(Modifier.width(10.dp))
        Text(ui(R.string.history), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, ui(R.string.workshop_close), tint = Muted) }
    }
    if (vm.appUpdateReady) Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().panel(RoundedCornerShape(18.dp), Raised).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(ui(R.string.update_ready), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = vm::installAppUpdate) { Text(ui(R.string.install)) }
    }
    GlowButton(ui(R.string.new_chat), Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
        go { vm.newChat(PRESETS.first()) }
    }

    var query by rememberSaveable { mutableStateOf("") }
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).fillMaxWidth().panel(CircleShape).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, tint = Muted, modifier = Modifier.size(20.dp))
        BasicTextField(query, { query = it }, singleLine = true, cursorBrush = SolidColor(Amber),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink), modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
            decorationBox = { inner -> if (query.isEmpty()) Text(ui(R.string.search_chats), color = Muted, style = MaterialTheme.typography.bodyMedium); inner() })
        if (query.isNotEmpty()) Icon(Icons.Outlined.Close, ui(R.string.clear_search), tint = Muted, modifier = Modifier.size(20.dp).clickable { query = "" })
    }
    val q = query.trim()
    val chats = remember(vm.chats, q) {
        if (q.isEmpty()) vm.chats
        else vm.chats.filter { c -> c.title.contains(q, true) || c.messages.any { it.text.contains(q, true) } }
    }
    LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
        if (chats.isEmpty()) item {
            Text(if (q.isEmpty()) ui(R.string.empty_chats) else ui(R.string.chat_no_match, q),
                color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
        }
        chats.groupBy { dayGroup(it.updated) }.forEach { (group, list) ->
            item(key = "g-$group", contentType = "group") {
                Text(ui(when (group) {
                    "Hoy" -> R.string.today
                    "Ayer" -> R.string.yesterday
                    "Esta semana" -> R.string.this_week
                    else -> R.string.older
                }), style = MaterialTheme.typography.labelLarge, color = Muted, modifier = Modifier.padding(start = 12.dp, top = 14.dp, bottom = 4.dp))
            }
            items(list, key = { it.id }, contentType = { "chat" }) { c ->
                val selected = vm.chat?.id == c.id
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 1.dp)
                        .then(if (selected) Modifier.panel(RoundedCornerShape(16.dp)) else Modifier)
                        .clickable(role = Role.Button) { go { vm.openChat(c) } }.padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(vm.assistantFor(c.assistantId)?.emoji ?: "✨")
                    Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                    IconButton(onClick = { pendingDelete = c.id }) {
                        Icon(Icons.Outlined.Close, ui(R.string.delete_chat, c.title), tint = Muted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp).navigationBarsPadding())
    vm.chats.find { it.id == pendingDelete }?.let { chat ->
        AlertDialog(onDismissRequest = { pendingDelete = null }, title = { Text(ui(R.string.delete_named, chat.title)) },
            confirmButton = {
                TextButton(onClick = { vm.deleteChat(chat); pendingDelete = null }) { Text(ui(R.string.delete), color = Coral) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(ui(R.string.cancel)) } })
    }
}

/** Selector Personal / Trabajo: dos mitades, la activa iluminada. */
@Composable
fun ProfileSwitch(vm: AppViewModel, modifier: Modifier = Modifier, onSelected: () -> Unit = {}) = Row(
    modifier.fillMaxWidth().panel(CircleShape).padding(4.dp).selectableGroup(),
) {
    vm.profiles.forEach { p ->
        val on = p.id == vm.profile.id
        Text("${p.emoji}  ${p.displayName()}", style = MaterialTheme.typography.labelLarge, color = if (on) OnAccent else Muted,
            modifier = Modifier.weight(1f)
                .then(if (on) Modifier.panel(CircleShape, Amber) else Modifier)
                .clip(CircleShape).selectable(on, role = Role.Tab, onClick = { vm.switchProfile(p); onSelected() })
                .padding(vertical = 12.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
