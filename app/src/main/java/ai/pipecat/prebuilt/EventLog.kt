package ai.pipecat.prebuilt

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class SessionEvent(val id: Long, val timeMs: Long, val name: String, val data: String?)

/**
 * The session's events, newest last, as the Events panel shows them.
 */
class EventLog {

    companion object {
        private const val LIMIT = 500
    }

    val events = mutableStateListOf<SessionEvent>()

    /** While paused, new events are dropped, so the list holds still to be read. */
    var paused by mutableStateOf(false)

    private var nextId = 0L

    fun add(name: String, data: String? = null) {
        if (paused) {
            return
        }
        events.add(SessionEvent(nextId++, System.currentTimeMillis(), name, data))
        if (events.size > LIMIT) {
            events.removeRange(0, events.size - LIMIT)
        }
    }

    fun clear() = events.clear()
}
