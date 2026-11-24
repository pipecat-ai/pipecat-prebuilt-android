package ai.pipecat.prebuilt

import ai.pipecat.prebuilt.ui.ConnectScreen
import ai.pipecat.prebuilt.ui.PrebuiltTheme
import ai.pipecat.prebuilt.ui.SessionScreen
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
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
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallClient
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

private const val TAG = "PipecatPlayground"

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

    /** Opens Play services' QR scanner, downloading it first if this device doesn't have it yet. */
    private fun scan() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        val scanner = GmsBarcodeScanning.getClient(this, options)
        val modules = ModuleInstall.getClient(this)
        modules.areModulesAvailable(scanner)
            .addOnSuccessListener { availability ->
                if (availability.areModulesAvailable()) {
                    startScan(scanner)
                } else {
                    installScanner(modules, scanner)
                }
            }
            .addOnFailureListener(::scanFailed)
    }

    private fun installScanner(modules: ModuleInstallClient, scanner: GmsBarcodeScanner) {
        Toast.makeText(this, "Downloading the QR scanner…", Toast.LENGTH_SHORT).show()
        val listener = object : InstallStatusListener {
            override fun onInstallStatusUpdated(update: ModuleInstallStatusUpdate) {
                when (update.installState) {
                    ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED -> {
                        modules.unregisterListener(this)
                        startScan(scanner)
                    }
                    ModuleInstallStatusUpdate.InstallState.STATE_FAILED,
                    ModuleInstallStatusUpdate.InstallState.STATE_CANCELED -> {
                        modules.unregisterListener(this)
                        scanFailed(Exception("The QR scanner couldn't be downloaded (code ${update.errorCode})."))
                    }
                }
            }
        }
        val request = ModuleInstallRequest.newBuilder()
            .addApi(scanner)
            .setListener(listener)
            .build()
        modules.installModules(request)
            .addOnSuccessListener { response ->
                if (response.areModulesAlreadyInstalled()) {
                    modules.unregisterListener(listener)
                    startScan(scanner)
                }
            }
            .addOnFailureListener {
                modules.unregisterListener(listener)
                scanFailed(it)
            }
    }

    private fun startScan(scanner: GmsBarcodeScanner) {
        scanner.startScan()
            .addOnSuccessListener { code ->
                val endpoint = BotEndpoint.parse(code.rawValue.orEmpty(), transport)
                if (endpoint != null) {
                    connect(endpoint)
                } else {
                    Toast.makeText(this, "That QR code holds no bot URL.", Toast.LENGTH_LONG).show()
                }
            }
            .addOnFailureListener(::scanFailed)
    }

    private fun scanFailed(error: Exception) {
        Log.w(TAG, "QR scan failed", error)
        Toast.makeText(this, "Couldn't scan: ${error.message}", Toast.LENGTH_LONG).show()
    }
}
