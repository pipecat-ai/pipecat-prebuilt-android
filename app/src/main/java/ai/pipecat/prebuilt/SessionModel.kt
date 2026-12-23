package ai.pipecat.prebuilt

import ai.pipecat.client.PipecatClient
import ai.pipecat.client.PipecatClientOptions
import ai.pipecat.client.PipecatEventCallbacks
import ai.pipecat.client.result.Result
import ai.pipecat.client.small_webrtc_transport.SmallWebRTCTransport
import ai.pipecat.client.types.APIRequest
import ai.pipecat.client.types.AudioLevelData
import ai.pipecat.client.types.BotDeliveryUpdatedData
import ai.pipecat.client.types.BotExpressionData
import ai.pipecat.client.types.BotLLMMarkerData
import ai.pipecat.client.types.BotLLMSearchResponseData
import ai.pipecat.client.types.BotOutputData
import ai.pipecat.client.types.BotOutputType
import ai.pipecat.client.types.BotReadyData
import ai.pipecat.client.types.ErrorData
import ai.pipecat.client.types.LLMFunctionCallInProgressData
import ai.pipecat.client.types.LLMFunctionCallStartedData
import ai.pipecat.client.types.LLMFunctionCallStoppedData
import ai.pipecat.client.types.LLMRawText
import ai.pipecat.client.types.MediaTrackId
import ai.pipecat.client.types.MediaDeviceInfo
import ai.pipecat.client.types.Participant
import ai.pipecat.client.types.STTRawTextData
import ai.pipecat.client.types.SystemLog
import ai.pipecat.client.types.TTSRawText
import ai.pipecat.client.types.Tracks
import ai.pipecat.client.types.TranscriptionSpeaker
import ai.pipecat.client.types.Transcript as UserTranscript
import ai.pipecat.client.types.TransportState
import ai.pipecat.client.types.UserInputData
import ai.pipecat.client.types.UserLLMText
import ai.pipecat.client.types.Value
import android.app.Application
import android.content.Context
import android.media.AudioManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/**
 * The session with a bot: owns the [PipecatClient], and turns its callbacks into the state the
 * screens show. It lives as long as the activity's task, so a session survives rotation.
 */
class SessionModel(app: Application) : AndroidViewModel(app) {

    private val recentBots = RecentBots(app)

    var recent by mutableStateOf(recentBots.load())
        private set

    private var client: PipecatClient<*, *>? = null

    private val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** Tells the current client's callbacks from those of a client already left. */
    private var generation = 0

    var endpoint by mutableStateOf<BotEndpoint?>(null)
        private set
    var inSession by mutableStateOf(false)
        private set
    var transportState by mutableStateOf(TransportState.Disconnected)
        private set
    var botReady by mutableStateOf<BotReadyData?>(null)
        private set
    var error by mutableStateOf<String?>(null)

    var micEnabled by mutableStateOf(true)
        private set
    var camEnabled by mutableStateOf(false)
        private set
    var tracks by mutableStateOf<Tracks?>(null)
        private set
    var botSpeaking by mutableStateOf(false)
        private set
    var localLevel by mutableFloatStateOf(0f)
        private set
    var botLevel by mutableFloatStateOf(0f)
        private set
    var audioDevices by mutableStateOf<List<MediaDeviceInfo>>(emptyList())
        private set
    var selectedAudio by mutableStateOf<MediaDeviceInfo?>(null)
        private set
    var selectedCam by mutableStateOf<MediaDeviceInfo?>(null)
        private set

    var textMode by mutableStateOf(TextMode.Karaoke)

    /**
     * The bot's video, when it sends some. SmallWebRTC always has a bot video track, so the bot's
     * capabilities (RTVI 2.2.0+) decide; without them, only Daily's track means the bot sends video.
     */
    val botVideo: MediaTrackId?
        get() {
            val track = tracks?.bot?.video ?: return null
            val sendsVideo = botReady?.capabilities?.videoOut
                ?: (endpoint?.transport == TransportKind.Daily)
            return track.takeIf { sendsVideo }
        }

    val transcript = Transcript()
    val metrics = SessionMetrics()
    val events = EventLog()

    private val json = Json { prettyPrint = true }

    /** The URL whose `/status` is being read, before connecting. */
    var checking by mutableStateOf<String?>(null)
        private set

    /** Set when the transport can't be chosen without the user; cleared when the picker closes. */
    var choice by mutableStateOf<TransportChoice?>(null)

    /** Tells the latest [open] from one the user has since replaced. */
    private var opening = 0

    /**
     * Finds the transport to reach [target] with, from its runner's `/status`: the one the target
     * names (from a link or a recent bot), or the only one. Otherwise, or when [pick] is set, it
     * leaves the user to pick from [choice], with the one used most recently with this bot marked.
     * Connecting is left to the caller, which asks for permissions first.
     */
    suspend fun open(target: BotTarget, pick: Boolean = false): Opened {
        val attempt = ++opening
        checking = target.url
        choice = null
        val transports = BotTransports.fetch(target.url)
        if (attempt != opening) return Opened.Replaced
        checking = null

        val supported = transports.supported
        if (supported.isEmpty()) {
            val offered = (transports as? BotTransports.Known)?.offered.orEmpty()
            return Opened.Failed(
                if (offered.isNotEmpty()) {
                    "This bot runs with ${offered.joinToString()}, which the app doesn't support."
                } else {
                    "This bot's runner lists no transports."
                }
            )
        }
        if (!pick) {
            transports.choose(target.transport)?.let {
                return Opened.Connect(BotEndpoint(target.url, it))
            }
        }
        val lastUsed = recent.firstOrNull { it.url == target.url }?.transport
        choice = TransportChoice(target.url, supported, lastUsed?.takeIf { it in supported })
        return Opened.Asking
    }

    fun connect(endpoint: BotEndpoint) {
        leave()
        recent = recentBots.add(endpoint)

        this.endpoint = endpoint
        transcript.clear()
        metrics.clear()
        events.clear()
        error = null
        botReady = null
        tracks = null
        micEnabled = true
        camEnabled = false

        val session = ++generation
        val newClient = endpoint.transport.createClient(
            getApplication(),
            PipecatClientOptions(callbacks = Callbacks(session), enableMic = true, enableCam = false)
        )
        client = newClient
        inSession = true
        SessionService.start(getApplication())
        if (endpoint.transport == TransportKind.SmallWebRTC) {
            // SmallWebRTC leaves the phone in its media mode, where the voice-call echo canceller
            // doesn't run and the bot hears itself through the speaker. Daily sets this mode itself.
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        }

        val request = APIRequest(endpoint.startUrl, endpoint.transport.startRequestData)
        events.add("startBot", request.endpoint)
        newClient.initDevices()
            .chain { newClient.startBotAndConnect(request) }
            .withCallback { result ->
                if (session != generation) {
                    return@withCallback
                }
                if (result is Result.Err) {
                    error = result.error.description
                    events.add("error", result.error.description)
                } else if (endpoint.transport == TransportKind.SmallWebRTC) {
                    // SmallWebRTC starts on the earpiece; a voice session is held away from the ear.
                    newClient.updateMic(SmallWebRTCTransport.AudioDevices.Speakerphone.id)
                        .withCallback { refreshDevices() }
                } else {
                    refreshDevices()
                }
            }
    }

    fun leave() {
        val current = client ?: return
        client = null
        generation++
        inSession = false
        botSpeaking = false
        SessionService.stop(getApplication())
        if (endpoint?.transport == TransportKind.SmallWebRTC) {
            audioManager.mode = AudioManager.MODE_NORMAL
        }
        current.disconnect().withCallback { current.release() }
    }

    fun forget(endpoint: BotEndpoint) {
        recent = recentBots.remove(endpoint)
    }

    fun toggleMic() {
        val enable = !micEnabled
        micEnabled = enable
        client?.enableMic(enable)
    }

    fun toggleCamera() {
        val enable = !camEnabled
        camEnabled = enable
        client?.enableCam(enable)?.withCallback { refreshDevices() }
    }

    fun flipCamera() {
        val current = client ?: return
        current.getAllCams().withCallback { result ->
            val cams = (result as? Result.Ok)?.value ?: return@withCallback
            val next = cams.firstOrNull { it.id != current.selectedCam?.id } ?: return@withCallback
            current.updateCam(next.id).withCallback { refreshDevices() }
        }
    }

    fun selectAudio(device: MediaDeviceInfo) {
        client?.updateMic(device.id)?.withCallback { refreshDevices() }
    }

    fun sendText(text: String) {
        val current = client ?: return
        if (!botSupports(2, 3)) {
            // Bots older than RTVI 2.3.0 don't echo text input back as user-input.
            transcript.onUserInput(text, final = true)
        }
        current.sendText(text).withErrorCallback { events.add("error", it.description) }
    }

    fun refreshDevices() {
        val current = client ?: return
        current.getAllMics().withCallback { result ->
            (result as? Result.Ok)?.let { audioDevices = it.value }
            selectedAudio = current.selectedMic
            selectedCam = current.selectedCam
        }
    }

    override fun onCleared() {
        leave()
    }

    private fun botSupports(major: Int, minor: Int): Boolean {
        val version = botReady?.version?.split(".")?.mapNotNull { it.toIntOrNull() } ?: return false
        val botMajor = version.getOrElse(0) { 0 }
        val botMinor = version.getOrElse(1) { 0 }
        return botMajor > major || (botMajor == major && botMinor >= minor)
    }

    private inline fun <reified T> describe(data: T): String =
        try {
            json.encodeToString(serializer<T>(), data)
        } catch (e: Exception) {
            data.toString()
        }

    private inner class Callbacks(private val session: Int) : PipecatEventCallbacks() {

        private val current get() = session == generation

        private inline fun <reified T> log(name: String, data: T) {
            if (current) events.add(name, describe(data))
        }

        private fun log(name: String) {
            if (current) events.add(name)
        }

        /** The last spoken status logged for each segment, so progress updates log only once. */
        private val loggedStatus = mutableMapOf<Int, BotOutputData.SpokenStatus?>()

        /** The bot's voice last logged (RTVI 2.5.0+), so a change of speaker logs once. */
        private var loggedSpeaker: TranscriptionSpeaker? = null

        override fun onBackendError(message: String) {
            if (!current) return
            error = message
            log("error", message)
        }

        override fun onBotError(data: ErrorData) {
            log("botError", data)
        }

        override fun onTransportStateChanged(state: TransportState) {
            if (!current) return
            transportState = state
            log("transportStateChanged", state.name)
        }

        override fun onConnected() = log("connected")

        override fun onDisconnected() {
            if (!current) return
            botSpeaking = false
            log("disconnected")
        }

        override fun onBotConnected(participant: Participant) = log("botConnected", participant.toString())

        override fun onBotDisconnected(participant: Participant) = log("botDisconnected", participant.toString())

        override fun onBotReady(data: BotReadyData) {
            if (!current) return
            botReady = data
            log("botReady", data)
            refreshDevices()
        }

        override fun onInputsUpdated(camera: Boolean, mic: Boolean) {
            if (!current) return
            camEnabled = camera
            micEnabled = mic
        }

        override fun onTracksUpdated(tracks: Tracks) {
            if (current) this@SessionModel.tracks = tracks
        }

        override fun onClientUserAudioLevel(level: Float) {
            if (current) localLevel = level
        }

        override fun onClientBotAudioLevel(level: Float) {
            if (current) botLevel = level
        }

        override fun onUserStartedSpeaking() = log("userStartedSpeaking")

        override fun onUserStoppedSpeaking() = log("userStoppedSpeaking")

        override fun onBotStartedSpeaking() {
            if (!current) return
            botSpeaking = true
            log("botStartedSpeaking")
        }

        override fun onBotStoppedSpeaking() {
            if (!current) return
            botSpeaking = false
            transcript.onBotStoppedSpeaking()
            log("botStoppedSpeaking")
        }

        override fun onBotInterrupted() = log("botInterrupted")

        override fun onUserMuteStarted() = log("userMuteStarted")

        override fun onUserMuteStopped() = log("userMuteStopped")

        override fun onUserInput(data: UserInputData) {
            if (!current) return
            transcript.onUserInput(data.text, data.final)
            log("userInput", data)
        }

        @Deprecated("Use onUserInput() instead.")
        override fun onUserTranscript(data: UserTranscript) {
            // Bots on RTVI 2.3.0+ send user-input too, which onUserInput shows.
            if (!current || botSupports(2, 3)) return
            transcript.onUserInput(data.text, data.final)
            log("userTranscript", data)
        }

        override fun onBotOutput(data: BotOutputData) {
            if (!current) return
            transcript.onBotOutput(data)
            data.speaker?.let { speaker ->
                if (speaker != loggedSpeaker) {
                    loggedSpeaker = speaker
                    log("botSpeaker", speaker)
                }
            }
            if (data.outputType == BotOutputType.Word) return
            val segment = data.segmentId
            if (segment == null || loggedStatus[segment] != data.spokenStatus || segment !in loggedStatus) {
                segment?.let { loggedStatus[it] = data.spokenStatus }
                log("botOutput", data)
            }
        }

        override fun onBotExpression(data: BotExpressionData) = log("botExpression", data.toString())

        override fun onBotDeliveryUpdated(data: BotDeliveryUpdatedData) = log("botDeliveryUpdated", data.toString())

        override fun onMetrics(data: ai.pipecat.client.types.PipecatMetrics) {
            if (current) metrics.add(data)
        }

        override fun onUserLLMText(data: UserLLMText) = log("userLlmText", data)

        override fun onVADUserStartedSpeaking() = log("vadUserStartedSpeaking")

        override fun onVADUserStoppedSpeaking() = log("vadUserStoppedSpeaking")

        // The bot's own measures, sent when its pipeline enables them, for transports such as
        // SmallWebRTC that report no levels.
        override fun onServerUserAudioLevel(data: AudioLevelData) {
            if (current) localLevel = data.value.toFloat()
        }

        override fun onServerBotAudioLevel(data: AudioLevelData) {
            if (current) botLevel = data.value.toFloat()
        }

        override fun onSystemLog(data: SystemLog) = log("systemLog", data)

        override fun onBotLLMMarker(data: BotLLMMarkerData) = log("botLlmMarker", data)

        override fun onSTTRawText(data: STTRawTextData) = log("sttRawText", data)

        override fun onLLMRawText(data: LLMRawText) = log("llmRawText", data)

        override fun onTTSRawText(data: TTSRawText) = log("ttsRawText", data)

        override fun onBotLLMStarted() = log("botLlmStarted")

        override fun onBotLLMStopped() = log("botLlmStopped")

        override fun onBotTTSStarted() = log("botTtsStarted")

        override fun onBotTTSStopped() = log("botTtsStopped")

        override fun onServerMessage(data: Value) = log("serverMessage", data)

        override fun onBotLLMSearchResponse(data: BotLLMSearchResponseData) = log("botLlmSearchResponse", data)

        override fun onLLMFunctionCallStarted(data: LLMFunctionCallStartedData) = log("llmFunctionCallStarted", data)

        override fun onLLMFunctionCallInProgress(data: LLMFunctionCallInProgressData) =
            log("llmFunctionCallInProgress", data)

        override fun onLLMFunctionCallStopped(data: LLMFunctionCallStoppedData) = log("llmFunctionCallStopped", data)

        override fun onParticipantJoined(participant: Participant) = log("participantJoined", participant.toString())

        override fun onParticipantLeft(participant: Participant) = log("participantLeft", participant.toString())
    }
}

/** A bot whose transport the user picks, from those it and the app support. */
data class TransportChoice(
    val url: String,
    val options: List<TransportKind>,
    /** The transport used most recently with this bot, if it is one of the options. */
    val lastUsed: TransportKind?,
)

/** What [SessionModel.open] found. */
sealed interface Opened {
    /** The transport is settled: connect to [endpoint]. */
    data class Connect(val endpoint: BotEndpoint) : Opened

    /** The bot can't be reached with any transport the app supports. */
    data class Failed(val message: String) : Opened

    /** The user picks the transport from [SessionModel.choice]. */
    data object Asking : Opened

    /** A later [SessionModel.open] took over. */
    data object Replaced : Opened
}
