package ai.pipecat.prebuilt.ui

import ai.pipecat.prebuilt.BotMessage
import ai.pipecat.prebuilt.BotSegment
import ai.pipecat.prebuilt.TextMode
import ai.pipecat.prebuilt.TranscriptItem
import ai.pipecat.prebuilt.UserMessage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/** The conversation, newest at the bottom, following new messages as they arrive. */
@Composable
fun TranscriptList(
    items: List<TranscriptItem>,
    mode: TextMode,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
) {
    val state = rememberLazyListState()
    val last = items.lastOrNull()
    LaunchedEffect(items.size, last) {
        if (items.isNotEmpty()) state.animateScrollToItem(items.lastIndex)
    }

    LazyColumn(
        state = state,
        modifier = modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items, key = { it.id }) { item ->
            when (item) {
                is UserMessage -> UserBubble(item)
                is BotMessage -> BotBubble(item, mode)
            }
        }
    }
}

@Composable
private fun UserBubble(message: UserMessage) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            Text(
                message.text,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = if (message.final) 1f else 0.6f),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun BotBubble(message: BotMessage, mode: TextMode) {
    val text = botText(message.segments, mode)
    if (text.isEmpty()) return
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                message.speaker?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(text)
            }
        }
    }
}

/**
 * The bot's text in the given mode: in karaoke the words not yet spoken are faded, in captions
 * they're left out, and in instant mode everything shows at once.
 */
@Composable
fun botText(segments: List<BotSegment>, mode: TextMode, color: Color = MaterialTheme.colorScheme.onSurface): AnnotatedString =
    buildAnnotatedString {
        segments.forEachIndexed { index, segment ->
            if (index > 0 && length > 0) append(" ")
            when (mode) {
                TextMode.Instant -> withStyle(SpanStyle(color = color)) { append(segment.text) }
                TextMode.Captions -> withStyle(SpanStyle(color = color)) { append(segment.spoken) }
                TextMode.Karaoke -> {
                    withStyle(SpanStyle(color = color)) { append(segment.spoken) }
                    withStyle(SpanStyle(color = color.copy(alpha = 0.4f))) { append(segment.unspoken) }
                }
            }
        }
    }

/** A text field that sends what's typed to the bot. */
@Composable
fun MessageInput(onSend: (String) -> Unit, modifier: Modifier = Modifier) {
    var text by rememberSaveable { mutableStateOf("") }
    val send = {
        if (text.isNotBlank()) {
            onSend(text.trim())
            text = ""
        }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        placeholder = { Text("Type a message") },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { send() }),
        trailingIcon = {
            IconButton(onClick = send, enabled = text.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
            }
        },
        modifier = modifier.fillMaxWidth(),
    )
}
