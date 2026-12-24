package io.mealie.mise.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import io.mealie.mise.data.api.PantryProductDto
import io.mealie.mise.ui.MiseViewModel
import kotlinx.coroutines.launch
import retrofit2.HttpException

private val barcodePattern = Regex("[0-9]{4,40}")

@Composable
internal fun PantryBarcodeDialog(
    viewModel: MiseViewModel,
    onDismiss: () -> Unit,
    onAdded: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var barcode by rememberSaveable { mutableStateOf("") }
    var product by remember { mutableStateOf<PantryProductDto?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }

    fun lookup(code: String) {
        barcode = code
        product = null
        if (!barcodePattern.matches(code)) {
            error = "Enter the digits printed below the barcode."
            return
        }
        error = null
        busy = true
        scope.launch {
            try {
                viewModel.lookupPantryBarcode(code)
                    .onSuccess { product = it }
                    .onFailure {
                        val http = it as? HttpException
                        // Retrofit buffers error bodies, so reading it here does no network I/O.
                        val detail = http?.response()?.errorBody()?.string().orEmpty()
                        // A server older than the barcode feature has no such route and answers a bare "Not Found".
                        val routeMissing = http?.code() == 404 && "product" !in detail.lowercase()
                        error = when (if (routeMissing) -1 else http?.code()) {
                            -1 -> "Your Mealie server doesn't support barcode lookup yet. Update the server to use this."
                            404 -> "No product found. You can search for the food in Pantry."
                            502 -> "Open Food Facts didn't answer. Try again in a moment."
                            503 -> "Ask your Mealie admin to connect Open Food Facts in Site Settings."
                            else -> "Could not look up this barcode. Try again."
                        }
                    }
            } finally {
                busy = false
            }
        }
    }

    fun scan() {
        error = null
        scanning = true
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_ITF,
            )
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener {
                scanning = false
                lookup(it.rawValue.orEmpty())
            }
            .addOnCanceledListener { scanning = false }
            .addOnFailureListener {
                scanning = false
                error = "Camera scanning is unavailable. You can enter the barcode below."
            }
    }

    AlertDialog(
        onDismissRequest = { if (!busy && !scanning) onDismiss() },
        title = { Text("Add by Barcode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val match = product
                if (match == null) {
                    OutlinedButton(onClick = ::scan, enabled = !busy && !scanning) {
                        Text(if (scanning) "Opening Camera…" else "Open Camera")
                    }
                    OutlinedTextField(
                        value = barcode,
                        onValueChange = {
                            barcode = it
                            error = null
                        },
                        label = { Text("Barcode") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        enabled = !busy && !scanning,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(match.name, style = MaterialTheme.typography.titleMedium)
                    val subtitle = listOfNotNull(match.brands, match.quantity).joinToString(" · ")
                    if (subtitle.isNotEmpty()) Text(subtitle)
                    Text("Product information from Open Food Facts", style = MaterialTheme.typography.bodySmall)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            val match = product
            if (match == null) {
                Button(
                    onClick = { lookup(barcode.trim()) },
                    enabled = !busy && !scanning && barcodePattern.matches(barcode.trim()),
                ) {
                    Text(if (busy) "Looking Up…" else "Look Up")
                }
            } else {
                Button(
                    onClick = {
                        busy = true
                        error = null
                        scope.launch {
                            try {
                                viewModel.addPantryFood(match.name)
                                    .onSuccess { onAdded() }
                                    .onFailure {
                                        error = if ((it as? HttpException)?.code() == 403) {
                                            "You need permission to add new foods to this group."
                                        } else {
                                            "Could not add this product. Try again."
                                        }
                                    }
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy,
                ) {
                    Text(if (busy) "Adding…" else "Add to Pantry")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy && !scanning) { Text("Cancel") }
        },
    )
}
