package ai.pipecat.prebuilt

import ai.pipecat.client.types.PipecatMetrics
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue

/** A latency the bot reports, per service. */
enum class LatencyCategory(val label: String) {
    TTFB("TTFB"),
    TTFA("TTFA"),
    Processing("Processing"),
}

/**
 * The session's metrics: each service's latencies, in milliseconds, in the order they arrived, and
 * the usage totals.
 */
class SessionMetrics {

    companion object {
        private const val MAX_POINTS = 100
    }

    /** Latencies by category, then by service. */
    val latencies = mutableStateMapOf<LatencyCategory, Map<String, List<Double>>>()

    var promptTokens by mutableIntStateOf(0)
        private set
    var completionTokens by mutableIntStateOf(0)
        private set
    var ttsCharacters by mutableIntStateOf(0)
        private set
    var sttSeconds by mutableDoubleStateOf(0.0)
        private set

    fun clear() {
        latencies.clear()
        promptTokens = 0
        completionTokens = 0
        ttsCharacters = 0
        sttSeconds = 0.0
    }

    fun add(metrics: PipecatMetrics) {
        metrics.ttfb?.forEach { add(LatencyCategory.TTFB, it.processor, it.value) }
        metrics.ttfa?.forEach { add(LatencyCategory.TTFA, it.processor, it.ttfa) }
        metrics.processing?.forEach { add(LatencyCategory.Processing, it.processor, it.value) }
        metrics.tokens?.forEach {
            promptTokens += it.promptTokens
            completionTokens += it.completionTokens
        }
        metrics.characters?.forEach { ttsCharacters += it.value }
        metrics.sttUsage?.forEach { sttSeconds += it.value.audioSeconds }
    }

    private fun add(category: LatencyCategory, processor: String, seconds: Double) {
        val series = latencies[category].orEmpty()
        val points = (series[processor].orEmpty() + seconds * 1000).takeLast(MAX_POINTS)
        latencies[category] = series + (processor to points)
    }
}
