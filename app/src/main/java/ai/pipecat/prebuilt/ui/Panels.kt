package ai.pipecat.prebuilt.ui

import ai.pipecat.client.types.Value
import ai.pipecat.prebuilt.LatencyCategory
import ai.pipecat.prebuilt.SessionEvent
import ai.pipecat.prebuilt.SessionModel
import ai.pipecat.prebuilt.TextMode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Panel(val label: String) {
    Conversation("Conversation"),
    Metrics("Metrics"),
    Events("Events"),
    Info("Info"),
}

/** The web console's panes, one tab each. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Panels(model: SessionModel, modifier: Modifier = Modifier) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    Column(modifier = modifier) {
        PrimaryScrollableTabRow(selectedTabIndex = selected, edgePadding = 8.dp) {
            Panel.entries.forEachIndexed { index, panel ->
                Tab(selected = index == selected, onClick = { selected = index }, text = { Text(panel.label, maxLines = 1) })
            }
        }
        when (Panel.entries[selected]) {
            Panel.Conversation -> ConversationPanel(model)
            Panel.Metrics -> MetricsPanel(model)
            Panel.Events -> EventsPanel(model)
            Panel.Info -> InfoPanel(model)
        }
    }
}

@Composable
private fun ConversationPanel(model: SessionModel) {
    Column(modifier = Modifier.imePadding()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            var open by remember { mutableStateOf(false) }
            Box {
                TextButton(onClick = { open = true }) { Text(model.textMode.label) }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    TextMode.entries.forEach { mode ->
                        DropdownMenuItem(text = { Text(mode.label) }, onClick = {
                            model.textMode = mode
                            open = false
                        })
                    }
                }
            }
        }
        TranscriptList(
            items = model.transcript.items,
            mode = model.textMode,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
        MessageInput(onSend = model::sendText, modifier = Modifier.padding(16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MetricsPanel(model: SessionModel) {
    var usage by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            listOf("Performance", "Usage").forEachIndexed { index, label ->
                SegmentedButton(
                    selected = usage == (index == 1),
                    onClick = { usage = index == 1 },
                    shape = SegmentedButtonDefaults.itemShape(index, 2),
                ) { Text(label) }
            }
        }

        val metrics = model.metrics
        if (usage) {
            UsageRow("LLM prompt tokens", metrics.promptTokens.toString())
            UsageRow("LLM completion tokens", metrics.completionTokens.toString())
            UsageRow("TTS characters", metrics.ttsCharacters.toString())
            UsageRow("STT audio", "%.1f s".format(metrics.sttSeconds))
        } else {
            val categories = LatencyCategory.entries.filter { !metrics.latencies[it].isNullOrEmpty() }
            if (categories.isEmpty()) {
                Text(
                    "No metrics yet. The bot sends them when its pipeline has metrics enabled.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            categories.forEach { category ->
                LatencySection(category.label, metrics.latencies[category].orEmpty())
            }
        }
    }
}

@Composable
private fun UsageRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

private val seriesColors = listOf(
    Color(0xFF1E88E5), Color(0xFFE53935), Color(0xFF43A047), Color(0xFFFB8C00), Color(0xFF8E24AA),
)

@Composable
private fun LatencySection(title: String, series: Map<String, List<Double>>) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            series.entries.forEachIndexed { index, (processor, points) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier
                        .size(8.dp)
                        .background(seriesColors[index % seriesColors.size], CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        processor,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text("%.0f ms".format(points.last()), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            LineChart(series.values.toList(), Modifier
                .fillMaxWidth()
                .height(120.dp))
        }
    }
}

/** One line per series, each point a report in arrival order, scaled to the highest value. */
@Composable
private fun LineChart(series: List<List<Double>>, modifier: Modifier) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier = modifier) {
        val max = series.flatten().maxOrNull()?.takeIf { it > 0 } ?: return@Canvas
        drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height))
        series.forEachIndexed { index, points ->
            if (points.size < 2) {
                val y = size.height * (1 - points.first() / max).toFloat()
                drawCircle(seriesColors[index % seriesColors.size], 4f, Offset(0f, y))
                return@forEachIndexed
            }
            val path = Path()
            points.forEachIndexed { i, value ->
                val x = size.width * i / (points.size - 1)
                val y = size.height * (1 - value / max).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, seriesColors[index % seriesColors.size], style = Stroke(width = 4f))
        }
    }
}

@Composable
private fun EventsPanel(model: SessionModel) {
    var filter by rememberSaveable { mutableStateOf("") }
    val log = model.events
    val events = log.events.asReversed().filter {
        filter.isBlank() || it.name.contains(filter, ignoreCase = true) ||
            it.data?.contains(filter, ignoreCase = true) == true
    }

    Column {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                placeholder = { Text("Filter events") },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { log.paused = !log.paused }) {
                Icon(
                    if (log.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    contentDescription = if (log.paused) "Resume" else "Pause",
                )
            }
            IconButton(onClick = log::clear) {
                Icon(Icons.Filled.Delete, contentDescription = "Clear")
            }
        }
        LazyColumn {
            items(events, key = { it.id }) { event ->
                EventRow(event)
                HorizontalDivider()
            }
        }
    }
}

private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

@Composable
private fun EventRow(event: SessionEvent) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = Modifier
        .fillMaxWidth()
        .clickable(enabled = event.data != null) { expanded = !expanded }
        .padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                timeFormat.format(Date(event.timeMs)),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Text(event.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        val data = event.data ?: return@Column
        if (expanded) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            ) {
                Text(
                    data,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(8.dp),
                )
            }
        } else {
            Text(
                data.replace(Regex("\\s+"), " "),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun InfoPanel(model: SessionModel) {
    val endpoint = model.endpoint
    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        InfoSection("Connection") {
            InfoRow("Status", model.transportState.name)
            InfoRow("Bot URL", endpoint?.startUrl ?: "-")
            InfoRow("Transport", endpoint?.transport?.label ?: "-")
        }
        InfoSection("Devices") {
            InfoRow("Microphone", if (model.micEnabled) "On" else "Off")
            InfoRow("Audio output", model.selectedAudio?.name ?: "-")
            InfoRow("Camera", if (model.camEnabled) model.selectedCam?.name ?: "On" else "Off")
        }
        InfoSection("Bot") {
            InfoRow("RTVI version", model.botReady?.version ?: "-")
            (model.botReady?.about as? Value.Object)?.value?.forEach { (key, value) ->
                InfoRow(key, (value as? Value.Str)?.value ?: value.toString())
            }
        }
    }
}

@Composable
private fun InfoSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        content()
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(0.4f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, modifier = Modifier.weight(0.6f))
    }
}
