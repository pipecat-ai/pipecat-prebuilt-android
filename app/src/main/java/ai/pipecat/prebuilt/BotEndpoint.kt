package ai.pipecat.prebuilt

import ai.pipecat.client.PipecatClient
import ai.pipecat.client.PipecatClientOptions
import ai.pipecat.client.daily.DailyTransport
import ai.pipecat.client.small_webrtc_transport.SmallWebRTCTransport
import ai.pipecat.client.types.Value
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * A transport the app connects with. Each one starts the bot with the `/start` body the web
 * prebuilt sends for it, so a bot that works with `/client` works with the app.
 */
enum class TransportKind(val label: String, val id: String) {
    SmallWebRTC("SmallWebRTC", "smallwebrtc"),
    Daily("Daily", "daily");

    val startRequestData: Value
        get() = when (this) {
            SmallWebRTC -> Value.Object(
                "transport" to Value.Str("webrtc"),
                "enableDefaultIceServers" to Value.Bool(true),
            )

            Daily -> Value.Object(
                "transport" to Value.Str("daily"),
                "createDailyRoom" to Value.Bool(true),
            )
        }

    fun createClient(context: Context, options: PipecatClientOptions): PipecatClient<*, *> =
        when (this) {
            SmallWebRTC -> PipecatClient(SmallWebRTCTransport(context), options)
            Daily -> PipecatClient(DailyTransport(context), options)
        }

    companion object {
        /** Reads a transport by its id, or by `webrtc`, the name Pipecat's runner gives SmallWebRTC. */
        fun from(name: String?): TransportKind? = when (name?.lowercase()) {
            null -> null
            "webrtc" -> SmallWebRTC
            else -> entries.firstOrNull { it.id == name.lowercase() }
        }
    }
}

/**
 * A bot to connect to: the address its runner listens on, and the transport to use.
 */
data class BotEndpoint(val url: String, val transport: TransportKind) {

    /** The bot's `/start` endpoint. */
    val startUrl: String
        get() = BotUrl.endpoint("start", url)
}

/**
 * A bot to reach, before its transport is known: [transport] is set only when a link or a recent
 * bot names one.
 */
data class BotTarget(val url: String, val transport: TransportKind? = null) {

    companion object {
        /**
         * Reads what a QR code or a link holds: `pipecat://connect?url=<bot URL>`, with an optional
         * `&transport=<id>` that runners before `/status` add, or a plain bot URL.
         */
        fun parse(text: String): BotTarget? {
            val value = text.trim()
            if (value.isEmpty()) {
                return null
            }
            val uri = Uri.parse(value)
            if (uri.scheme == "pipecat") {
                val url = uri.getQueryParameter("url") ?: return null
                return BotTarget(url, TransportKind.from(uri.getQueryParameter("transport")))
            }
            return BotTarget(value)
        }
    }
}

/** The endpoints of a bot's runner. */
object BotUrl {
    /**
     * The runner endpoint [name], such as `start` or `status`. Accepts `host:port`, a base URL, or
     * the `/client`, `/start` or `/status` URL.
     */
    fun endpoint(name: String, url: String): String {
        var base = url.trim().trimEnd('/')
        if (!base.contains("://")) {
            base = "http://$base"
        }
        base = base.removeSuffix("/start").removeSuffix("/client").removeSuffix("/status").trimEnd('/')
        return "$base/$name"
    }
}

/**
 * The transports a bot accepts, as its runner's `/status` lists them, the way the web prebuilt
 * reads them.
 */
sealed class BotTransports {
    abstract val supported: List<TransportKind>

    /** The runner listed its transports: those the app supports too, and every one it named. */
    data class Known(override val supported: List<TransportKind>, val offered: List<String>) : BotTransports()

    /**
     * No usable `/status`, as from a server other than Pipecat's runner: any of the app's
     * transports may work.
     */
    data object Unknown : BotTransports() {
        override val supported = TransportKind.entries.toList()
    }

    /**
     * The transport to connect with, without asking: [named] if supported, or the only one
     * supported. Null when the user has to pick.
     */
    fun choose(named: TransportKind?): TransportKind? = when {
        named != null && named in supported -> named
        supported.size == 1 -> supported.first()
        else -> null
    }

    companion object {
        private const val TIMEOUT_MS = 4000

        /**
         * Reads a `/status` answer such as `{"status": "ready", "transports": ["webrtc", "daily"]}`,
         * keeping the app's order.
         */
        fun parse(status: String): BotTransports {
            val listed = runCatching { JSONObject(status).getJSONArray("transports") }.getOrNull()
                ?: return Unknown
            val offered = (0 until listed.length()).mapNotNull { listed.opt(it) as? String }
            val kinds = offered.mapNotNull(TransportKind::from).toSet()
            return Known(TransportKind.entries.filter { it in kinds }, offered)
        }

        /**
         * Asks the bot's runner which transports it was started with. Never throws: a server
         * without `/status`, or one that doesn't answer in time, is [Unknown].
         */
        suspend fun fetch(url: String): BotTransports = withContext(Dispatchers.IO) {
            runCatching {
                val connection = URL(BotUrl.endpoint("status", url)).openConnection() as HttpURLConnection
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                try {
                    if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                        Unknown
                    } else {
                        parse(connection.inputStream.bufferedReader().use { it.readText() })
                    }
                } finally {
                    connection.disconnect()
                }
            }.getOrDefault(Unknown)
        }
    }
}
