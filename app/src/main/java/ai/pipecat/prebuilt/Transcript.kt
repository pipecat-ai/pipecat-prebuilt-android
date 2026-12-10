package ai.pipecat.prebuilt

import ai.pipecat.client.types.BotOutputData
import ai.pipecat.client.types.BotOutputType
import androidx.compose.runtime.mutableStateListOf

/** How the bot's text appears as it speaks. */
enum class TextMode(val label: String) {
    /** All of the text, the spoken words darker than the rest. */
    Karaoke("Karaoke"),

    /** Only the words spoken so far. */
    Captions("Captions"),

    /** All of the text as soon as the bot has it. */
    Instant("Instant"),
}

sealed interface TranscriptItem {
    val id: Long
}

data class UserMessage(override val id: Long, val text: String, val final: Boolean) : TranscriptItem

data class BotMessage(override val id: Long, val segments: List<BotSegment>) : TranscriptItem

/**
 * A sentence, or text of another type, the bot said, and how much of it has been spoken.
 */
data class BotSegment(val segmentId: Int?, val text: String, val spokenChars: Int) {
    val spoken: String get() = text.take(spokenChars)
    val unspoken: String get() = text.drop(spokenChars)
}

/**
 * The conversation, built from the bot's `user-input` and `bot-output` messages.
 *
 * Sentences arrive before they're spoken. A bot on RTVI 2.0+ reports how far through each sentence
 * the voice is, by segment id; an older bot sends each word as it's spoken instead.
 */
class Transcript {

    val items = mutableStateListOf<TranscriptItem>()

    private var nextId = 0L

    fun clear() = items.clear()

    fun onUserInput(text: String, final: Boolean) {
        val last = items.lastOrNull()
        if (last is UserMessage && !last.final) {
            items[items.lastIndex] = last.copy(text = text, final = final)
        } else {
            items.add(UserMessage(nextId++, text, final))
        }
    }

    fun onBotOutput(data: BotOutputData) {
        when (data.outputType) {
            BotOutputType.Word -> onWordSpoken(data)
            BotOutputType.Token,
            BotOutputType.ExpressionSound,
            BotOutputType.ExpressionPause,
            BotOutputType.Backchannel -> Unit

            else -> onText(data)
        }
    }

    /** Marks everything said so far as spoken, for a voice that reports no progress. */
    fun onBotStoppedSpeaking() {
        val last = items.lastOrNull() as? BotMessage ?: return
        items[items.lastIndex] = last.copy(segments = last.segments.map {
            if (it.segmentId == null) it.copy(spokenChars = it.text.length) else it
        })
    }

    private fun onText(data: BotOutputData) {
        val message = items.lastOrNull() as? BotMessage
        val index = message?.segments?.indexOfFirst {
            data.segmentId != null && it.segmentId == data.segmentId
        } ?: -1

        val spokenChars = when {
            data.willBeSpoken == false -> data.text.length
            data.spokenStatus == BotOutputData.SpokenStatus.Completed -> data.text.length
            data.spokenProgress != null -> data.spokenProgress!!.accumulatedText.length
            else -> 0
        }

        if (message != null && index >= 0) {
            val segments = message.segments.toMutableList()
            val segment = segments[index]
            segments[index] = segment.copy(spokenChars = maxOf(segment.spokenChars, spokenChars))
            items[items.lastIndex] = message.copy(segments = segments)
            return
        }

        val segment = BotSegment(data.segmentId, data.text, spokenChars)
        if (message != null) {
            items[items.lastIndex] = message.copy(segments = message.segments + segment)
        } else {
            items.add(BotMessage(nextId++, listOf(segment)))
        }
    }

    private fun onWordSpoken(data: BotOutputData) {
        val message = items.lastOrNull() as? BotMessage ?: return
        val index = message.segments.indexOfFirst {
            it.segmentId == null && it.spokenChars < it.text.length
        }
        if (index < 0) {
            return
        }
        val segment = message.segments[index]
        val found = segment.text.indexOf(data.text, startIndex = segment.spokenChars)
        if (found < 0) {
            return
        }
        val segments = message.segments.toMutableList()
        segments[index] = segment.copy(spokenChars = found + data.text.length)
        items[items.lastIndex] = message.copy(segments = segments)
    }
}
