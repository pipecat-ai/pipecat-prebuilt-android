package ai.pipecat.prebuilt

import ai.pipecat.client.PipecatClient
import ai.pipecat.client.PipecatClientOptions
import ai.pipecat.client.daily.DailyTransport
import ai.pipecat.client.small_webrtc_transport.SmallWebRTCTransport
import ai.pipecat.client.types.Value
import android.content.Context
import android.net.Uri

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

    /** The bot's `/start` endpoint. Accepts `host:port`, a base URL, or the `/client` page's URL. */
    val startUrl: String
        get() {
            var base = url.trim().trimEnd('/')
            if (!base.contains("://")) {
                base = "http://$base"
            }
            base = base.removeSuffix("/start").removeSuffix("/client").trimEnd('/')
            return "$base/start"
        }

    companion object {
        /**
         * Reads what a QR code or a link holds: `pipecat://connect?url=<bot URL>&transport=<id>`,
         * or a plain bot URL, connected with [fallback].
         */
        fun parse(text: String, fallback: TransportKind): BotEndpoint? {
            val value = text.trim()
            if (value.isEmpty()) {
                return null
            }
            val uri = Uri.parse(value)
            if (uri.scheme == "pipecat") {
                val url = uri.getQueryParameter("url") ?: return null
                val transport = TransportKind.from(uri.getQueryParameter("transport")) ?: fallback
                return BotEndpoint(url, transport)
            }
            return BotEndpoint(value, fallback)
        }
    }
}
