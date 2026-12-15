package app.kylqex

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Conversación por voz manos libres: escucha → piensa → habla → vuelve a escuchar. */
@Composable
fun VoiceMode(vm: AppViewModel) {
    BackHandler { vm.stopVoice() }
    val s = vm.speech
    val phase = when {
        s.listening -> ui(R.string.listening)
        vm.generating && vm.streaming.isNullOrEmpty() -> vm.status ?: ui(R.string.thinking)
        s.talking || vm.generating -> ui(R.string.speaking)
        else -> ui(R.string.tap_to_speak)
    }
    // El kylqex crece con tu voz al escuchar y late mientras habla.
    val target = when {
        s.listening -> 1f + s.level * 0.35f
        s.talking -> 1.12f
        else -> 0.95f
    }
    val scale by animateFloatAsState(target, spring(dampingRatio = 0.5f, stiffness = 300f), label = "orb")
    val shown = when {
        s.listening || vm.heard.isNotEmpty() && !vm.generating && !s.talking -> vm.heard
        else -> vm.streaming ?: vm.messages.lastOrNull { !it.user }?.text.orEmpty()
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            IconButton(onClick = vm::stopVoice) { Icon(Icons.Default.Close, ui(R.string.exit_voice)) }
        }
        Text(ui(R.string.voice_chat), style = MaterialTheme.typography.displaySmall)
        Text(vm.currentAssistant.displayName(), style = MaterialTheme.typography.labelLarge, color = Muted)
        Spacer(Modifier.weight(1f))
        val microphoneAction = ui(R.string.tap_to_speak)
        Box(
            Modifier.size(240.dp).scale(scale).clickable(remember { MutableInteractionSource() },
                indication = null, role = Role.Button, onClickLabel = microphoneAction) { vm.tapVoice() },
            contentAlignment = Alignment.Center,
        ) { KylqexCore(240.dp, energy = if (vm.generating || s.listening) 1f else 0.15f) }
        val meterColor = if (s.listening) Moon else Amber
        Canvas(Modifier.size(112.dp, 28.dp)) {
            val level = if (s.listening) s.level else if (s.talking) 0.38f else 0f
            for (index in 0..10) {
                val distance = kotlin.math.abs(5 - index)
                val height = 3.dp.toPx() + size.height * level * (0.62f - distance * 0.1f)
                val x = size.width * (index + 1) / 12
                drawLine(meterColor, Offset(x, center.y - height / 2),
                    Offset(x, center.y + height / 2), 2.dp.toPx(), StrokeCap.Round)
            }
        }
        Text(phase, style = MaterialTheme.typography.titleLarge, color = Moon, textAlign = TextAlign.Center)
        Spacer(Modifier.weight(1f))
        Text(
            speakable(shown).takeLast(280), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
            maxLines = 6, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).panel().padding(12.dp),
        )
        Text(ui(R.string.tap_to_interrupt), style = MaterialTheme.typography.bodySmall,
            color = Muted)
    }
}
