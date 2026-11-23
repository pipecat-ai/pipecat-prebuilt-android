package ai.pipecat.prebuilt.ui

import ai.pipecat.prebuilt.BotEndpoint
import ai.pipecat.prebuilt.TransportKind
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/**
 * Picks the bot to talk to: its URL, typed or scanned from the QR code the dev runner prints, and
 * the transport to connect with.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectScreen(
    url: String,
    onUrlChange: (String) -> Unit,
    transport: TransportKind,
    onTransportChange: (TransportKind) -> Unit,
    recent: List<BotEndpoint>,
    onConnect: (BotEndpoint) -> Unit,
    onScan: () -> Unit,
    onForget: (BotEndpoint) -> Unit,
) {
    val connect = { if (url.isNotBlank()) onConnect(BotEndpoint(url.trim(), transport)) }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Pipecat Playground", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Talk to a Pipecat bot. Run it with `python bot.py`, then scan the QR code it " +
                    "prints or type its address.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = url,
                onValueChange = onUrlChange,
                label = { Text("Bot URL") },
                placeholder = { Text("192.168.1.20:7860") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { connect() }),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(onClick = onScan, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Scan QR code")
            }

            Text("Transport", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                TransportKind.entries.forEachIndexed { index, kind ->
                    SegmentedButton(
                        selected = kind == transport,
                        onClick = { onTransportChange(kind) },
                        shape = SegmentedButtonDefaults.itemShape(index, TransportKind.entries.size),
                    ) {
                        Text(kind.label)
                    }
                }
            }

            Button(onClick = connect, enabled = url.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text("Connect")
            }

            if (recent.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Recent", style = MaterialTheme.typography.labelLarge)
                recent.forEach { endpoint ->
                    RecentBot(endpoint, onClick = { onConnect(endpoint) }, onForget = { onForget(endpoint) })
                }
            }
        }
    }
}

@Composable
private fun RecentBot(endpoint: BotEndpoint, onClick: () -> Unit, onForget: () -> Unit) {
    OutlinedCard(modifier = Modifier
        .fillMaxWidth()
        .clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(endpoint.url, style = MaterialTheme.typography.bodyLarge)
                Text(
                    endpoint.transport.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onForget) {
                Icon(Icons.Filled.Close, contentDescription = "Remove")
            }
        }
    }
}
