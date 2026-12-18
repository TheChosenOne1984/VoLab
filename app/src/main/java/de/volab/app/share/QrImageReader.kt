package de.volab.app.share

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Reads QR codes from pictures the user picked (e.g. received by e-mail). On the device, with ML Kit. */
class QrImageReader @Inject constructor(@ApplicationContext private val context: Context) {
    /** All QR texts found in the pictures; pictures that cannot be read are skipped. */
    suspend fun read(uris: List<Uri>): List<String> = withContext(Dispatchers.Default) {
        val scanner = BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
        try {
            uris.flatMap { uri ->
                val image = runCatching { InputImage.fromFilePath(context, uri) }.getOrNull() ?: return@flatMap emptyList()
                suspendCancellableCoroutine { cont ->
                    scanner.process(image)
                        .addOnSuccessListener { codes -> cont.resume(codes.mapNotNull { it.rawValue }) }
                        .addOnFailureListener { cont.resume(emptyList()) }
                }
            }
        } finally {
            scanner.close()
        }
    }
}
