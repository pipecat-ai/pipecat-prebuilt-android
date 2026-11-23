package ai.pipecat.prebuilt

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * The bots connected to most recently, newest first.
 */
class RecentBots(context: Context) {

    companion object {
        private const val PREFS = "recent_bots"
        private const val KEY = "bots"
        private const val LIMIT = 5
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): List<BotEndpoint> {
        val array = runCatching { JSONArray(prefs.getString(KEY, "[]")) }.getOrNull()
            ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val transport = TransportKind.from(item.optString("transport")) ?: return@mapNotNull null
            BotEndpoint(item.optString("url"), transport)
        }
    }

    /** Puts [endpoint] first, and returns the list as it now stands. */
    fun add(endpoint: BotEndpoint): List<BotEndpoint> =
        save((listOf(endpoint) + load().filterNot { it == endpoint }).take(LIMIT))

    fun remove(endpoint: BotEndpoint): List<BotEndpoint> = save(load().filterNot { it == endpoint })

    private fun save(bots: List<BotEndpoint>): List<BotEndpoint> {
        val array = JSONArray()
        bots.forEach {
            array.put(JSONObject().put("url", it.url).put("transport", it.transport.id))
        }
        prefs.edit().putString(KEY, array.toString()).apply()
        return bots
    }
}
