package ai.pipecat.prebuilt.ui

import ai.pipecat.client.types.TransportState
import ai.pipecat.prebuilt.BotMessage
import ai.pipecat.prebuilt.SessionModel
import ai.pipecat.prebuilt.TransportKind
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * The session, built like a video call: the bot fills the screen, with its video when it sends
 * one and the conversation otherwise. A tap on the screen shows or hides the controls; Panels opens
 * the web console's panes in a sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionScreen(model: SessionModel, onToggleCamera: () -> Unit) {
    val endpoint = model.endpoint ?: return
    val transport = endpoint.transport
    val botVideo = model.botVideo
    val localVideo = model.tracks?.local?.video?.takeIf { model.camEnabled }

    var controlsVisible by rememberSaveable { mutableStateOf(false) }
    var controlsEverShown by rememberSaveable { mutableStateOf(false) }
    var panelsOpen by rememberSaveable { mutableStateOf(false) }
    var audioOpen by rememberSaveable { mutableStateOf(false) }

    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val controlsHeight by animateDpAsState(if (controlsVisible) 104.dp else 0.dp, label = "controls")

    Surface(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    controlsVisible = !controlsVisible
                    controlsEverShown = true
                }
        ) {
            if (botVideo != null) {
                VideoTrack(transport, botVideo, Modifier.fillMaxSize())
                Caption(model, Modifier
                    .align(Alignment.BottomCenter)
                    .systemBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp + controlsHeight))
            } else {
                Column(modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .imePadding()) {
                    Spacer(Modifier.height(56.dp))
                    BotVisualizer(model.botLevel, model.botSpeaking)
                    TranscriptList(
                        items = model.transcript.items,
                        mode = model.textMode,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                    MessageInput(
                        onSend = model::sendText,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp + controlsHeight),
                    )
                    if (!controlsEverShown) {
                        ControlsHint(Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 4.dp))
                    }
                }
            }

            Column(modifier = Modifier
                .systemBarsPadding()
                .padding(12.dp)) {
                StatusChip(transport, model.transportState)
                model.error?.let { message ->
                    Spacer(Modifier.height(8.dp))
                    ErrorBanner(message, onDismiss = { model.error = null })
                }
            }

            if (localVideo != null) {
                Box(modifier = Modifier
                    .align(Alignment.TopEnd)
                    .systemBarsPadding()
                    .padding(12.dp)
                    .size(width = 96.dp, height = 128.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { model.flipCamera() }) {
                    VideoTrack(transport, localVideo, Modifier.fillMaxSize(), onTop = true)
                }
            }

            if (botVideo != null && !controlsEverShown) {
                ControlsHint(Modifier
                    .align(Alignment.BottomCenter)
                    .systemBarsPadding()
                    .padding(bottom = 4.dp))
            }

            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .systemBarsPadding()
                    .padding(bottom = 12.dp),
            ) {
                ControlBar(
                    model = model,
                    onToggleCamera = onToggleCamera,
                    onAudio = {
                        model.refreshDevices()
                        audioOpen = true
                    },
                    onPanels = { panelsOpen = true },
                )
            }
        }
    }

    if (panelsOpen) {
        ModalBottomSheet(
            onDismissRequest = { panelsOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        ) {
            Panels(model, modifier = Modifier.fillMaxHeight(0.85f))
        }
    }

    if (audioOpen) {
        ModalBottomSheet(onDismissRequest = { audioOpen = false }) {
            AudioOutputs(model, onSelected = { audioOpen = false })
        }
    }
}

@Composable
private fun ControlsHint(modifier: Modifier) {
    Text(
        "Tap the screen to show controls",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@Composable
private fun StatusChip(transport: TransportKind, state: TransportState) {
    val color = when (state) {
        TransportState.Ready -> Color(0xFF2E7D32)
        TransportState.Error -> MaterialTheme.colorScheme.error
        TransportState.Disconnected -> MaterialTheme.colorScheme.outline
        else -> Color(0xFFF9A825)
    }
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(transport.label, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(8.dp))
            Box(Modifier
                .size(8.dp)
                .background(color, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(state.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.errorContainer) {
        Row(modifier = Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                message,
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f, fill = false),
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

/** The bot's latest sentence, over its video. */
@Composable
private fun Caption(model: SessionModel, modifier: Modifier) {
    val message = model.transcript.items.lastOrNull() as? BotMessage ?: return
    val segment = message.segments.lastOrNull() ?: return
    val text = botText(listOf(segment), model.textMode, Color.White)
    if (text.isEmpty()) return
    Surface(shape = RoundedCornerShape(12.dp), color = Color.Black.copy(alpha = 0.6f), modifier = modifier) {
        Text(text, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
    }
}

/**
 * Bars that follow how loud the bot is, or pulse while it speaks when the transport and the bot
 * report no level.
 */
@Composable
private fun BotVisualizer(level: Float, speaking: Boolean) {
    val weights = listOf(0.35f, 0.6f, 0.85f, 1f, 0.85f, 0.6f, 0.35f)
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(350), RepeatMode.Reverse),
        label = "pulse",
    )
    val target = when {
        !speaking -> 0f
        level > 0f -> level.coerceIn(0f, 1f)
        else -> pulse
    }
    val loudness by animateFloatAsState(target, label = "level")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        weights.forEach { weight ->
            Box(
                Modifier
                    .width(6.dp)
                    .height(6.dp + 44.dp * (weight * loudness * 3f).coerceAtMost(1f))
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
            )
        }
    }
}

@Composable
private fun ControlBar(model: SessionModel, onToggleCamera: () -> Unit, onAudio: () -> Unit, onPanels: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
        tonalElevation = 4.dp,
        shadowElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val micLevel = if (model.micEnabled) model.localLevel.coerceIn(0f, 1f) else 0f
            ControlButton(
                icon = if (model.micEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                label = "Mic",
                active = model.micEnabled,
                ring = micLevel,
                onClick = model::toggleMic,
            )
            ControlButton(
                icon = if (model.camEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                label = "Camera",
                active = model.camEnabled,
                onClick = onToggleCamera,
            )
            ControlButton(icon = Icons.AutoMirrored.Filled.VolumeUp, label = "Audio", onClick = onAudio)
            ControlButton(icon = Icons.Filled.Dashboard, label = "Panels", onClick = onPanels)
            ControlButton(icon = Icons.Filled.CallEnd, label = "Leave", danger = true, onClick = model::leave)
        }
    }
}

@Composable
private fun ControlButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    active: Boolean = false,
    danger: Boolean = false,
    ring: Float = 0f,
) {
    val container = when {
        danger -> MaterialTheme.colorScheme.error
        active -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val content = when {
        danger -> MaterialTheme.colorScheme.onError
        active -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(60.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .border(2.dp + 4.dp * ring, MaterialTheme.colorScheme.primary.copy(alpha = ring), CircleShape)
                .clip(CircleShape)
                .background(container)
                .clickable(onClick = onClick),
        ) {
            Icon(icon, contentDescription = label, tint = content)
        }
        Text(label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun AudioOutputs(model: SessionModel, onSelected: () -> Unit) {
    Column(modifier = Modifier.padding(bottom = 24.dp)) {
        Text(
            "Audio output",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        if (model.audioDevices.isEmpty()) {
            Text(
                "No audio devices to choose from yet.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 8.dp)) {
            items(model.audioDevices, key = { it.id.id }) { device ->
                ListItem(
                    headlineContent = { Text(device.name) },
                    trailingContent = {
                        if (device.id == model.selectedAudio?.id) {
                            Icon(Icons.Filled.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    modifier = Modifier.clickable {
                        model.selectAudio(device)
                        onSelected()
                    },
                )
            }
        }
    }
}
