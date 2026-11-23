package ai.pipecat.prebuilt.ui

import ai.pipecat.client.daily.VoiceClientVideoView
import ai.pipecat.client.small_webrtc_transport.views.VideoView
import ai.pipecat.client.types.MediaTrackId
import ai.pipecat.prebuilt.TransportKind
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Renders a video track with the view of the transport that carries it.
 *
 * @param onTop Draws the video above other video views, for a tile over the bot's video.
 */
@Composable
fun VideoTrack(
    transport: TransportKind,
    track: MediaTrackId,
    modifier: Modifier = Modifier,
    onTop: Boolean = false,
) {
    key(transport) {
        when (transport) {
            TransportKind.SmallWebRTC -> AndroidView(
                factory = { VideoView(it).apply { bringVideoToFront = onTop } },
                update = { it.track = track },
                modifier = modifier,
            )

            TransportKind.Daily -> AndroidView(
                factory = { VoiceClientVideoView(it).apply { bringVideoToFront = onTop } },
                update = { it.voiceClientTrack = track },
                modifier = modifier,
            )
        }
    }
}
