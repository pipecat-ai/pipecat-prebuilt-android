package ai.pipecat.prebuilt

import ai.pipecat.prebuilt.ui.ConnectScreen
import ai.pipecat.prebuilt.ui.PrebuiltTheme
import ai.pipecat.prebuilt.ui.SessionScreen
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

class MainActivity : ComponentActivity() {

    private val model: SessionModel by viewModels()

    /** The transport picked on the Connect screen, for a scanned URL that names none. */
    private var transport by mutableStateOf(TransportKind.SmallWebRTC)

    private var pendingConnect: BotEndpoint? = null

    private val connectPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            val endpoint = pendingConnect ?: return@registerForActivityResult
            pendingConnect = null
            if (results[Manifest.permission.RECORD_AUDIO] == true) {
                model.connect(endpoint)
            } else {
                Toast.makeText(this, "The microphone permission is needed to talk to the bot.", Toast.LENGTH_LONG).show()
            }
        }

    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) model.toggleCamera()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model.recent.firstOrNull()?.let { transport = it.transport }
        if (savedInstanceState == null) {
            handleIntent(intent)
        }

        setContent {
            PrebuiltTheme {
                var url by rememberSaveable { mutableStateOf(model.recent.firstOrNull()?.url ?: "") }

                if (model.inSession) {
                    // Back leaves the session running, as a call does; Leave ends it.
                    BackHandler { moveTaskToBack(true) }
                    SessionScreen(model, onToggleCamera = ::toggleCamera)
                } else {
                    ConnectScreen(
                        url = url,
                        onUrlChange = { url = it },
                        transport = transport,
                        onTransportChange = { transport = it },
                        recent = model.recent,
                        onConnect = ::connect,
                        onScan = ::scan,
                        onForget = model::forget,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Connects to the bot a `pipecat://connect` link names. */
    private fun handleIntent(intent: Intent?) {
        val link = intent?.data?.takeIf { it.scheme == "pipecat" } ?: return
        BotEndpoint.parse(link.toString(), transport)?.let(::connect)
    }

    private fun connect(endpoint: BotEndpoint) {
        transport = endpoint.transport
        val needed = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }

        if (needed.isEmpty()) {
            model.connect(endpoint)
        } else {
            pendingConnect = endpoint
            connectPermissions.launch(needed.toTypedArray())
        }
    }

    private fun toggleCamera() {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (model.camEnabled || granted) {
            model.toggleCamera()
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun scan() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        GmsBarcodeScanning.getClient(this, options).startScan()
            .addOnSuccessListener { code ->
                val endpoint = BotEndpoint.parse(code.rawValue.orEmpty(), transport)
                if (endpoint != null) {
                    connect(endpoint)
                } else {
                    Toast.makeText(this, "That QR code holds no bot URL.", Toast.LENGTH_LONG).show()
                }
            }
            .addOnFailureListener {
                Toast.makeText(this, "Couldn't scan: ${it.message}", Toast.LENGTH_LONG).show()
            }
    }
}
