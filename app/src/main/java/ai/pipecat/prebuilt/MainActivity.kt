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
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallClient
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch

private const val TAG = "PipecatPlayground"

class MainActivity : ComponentActivity() {

    private val model: SessionModel by viewModels()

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
                        recent = model.recent,
                        checking = model.checking != null,
                        choice = model.choice,
                        onConnect = { open(BotTarget(url.trim())) },
                        onOpenRecent = { open(BotTarget(it.url, it.transport)) },
                        onPickRecent = { open(BotTarget(it.url), pick = true) },
                        onScan = ::scan,
                        onForget = model::forget,
                        onPick = {
                            model.choice = null
                            connect(it)
                        },
                        onDismissChoice = { model.choice = null },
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
        BotTarget.parse(link.toString())?.let { open(it) }
    }

    /**
     * Connects to [target] with the transport its runner's `/status` settles, or once the user
     * picks one in the sheet the Connect screen shows.
     */
    private fun open(target: BotTarget, pick: Boolean = false) {
        lifecycleScope.launch {
            when (val opened = model.open(target, pick)) {
                is Opened.Connect -> connect(opened.endpoint)
                is Opened.Failed -> Toast.makeText(this@MainActivity, opened.message, Toast.LENGTH_LONG).show()
                Opened.Asking, Opened.Replaced -> Unit
            }
        }
    }

    private fun connect(endpoint: BotEndpoint) {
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
                val target = BotTarget.parse(code.rawValue.orEmpty())
                if (target != null) {
                    open(target)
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
