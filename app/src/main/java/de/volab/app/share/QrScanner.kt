package de.volab.app.share

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import de.volab.app.R
import java.util.concurrent.Executors
import javax.inject.Inject

/** Shows a camera view and reports every QR code it reads. Replaced by a fake in UI tests. */
interface QrScanner {
    @Composable
    fun Scanner(onCode: (String) -> Unit, modifier: Modifier)
}

/**
 * CameraX + ML Kit barcode scanning, bundled model: the camera pictures are read on the device and never stored or
 * sent. Only QR codes are looked for.
 */
class MlKitQrScanner @Inject constructor() : QrScanner {
    @Composable
    override fun Scanner(onCode: (String) -> Unit, modifier: Modifier) {
        val context = LocalContext.current
        var granted by remember {
            mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
        }
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
        LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }
        if (!granted) {
            Box(modifier, contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.camera_permission), textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
            }
            return
        }
        val report by rememberUpdatedState(onCode)
        val lifecycleOwner = LocalLifecycleOwner.current
        val executor = remember { Executors.newSingleThreadExecutor() }
        val scanner = remember {
            BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
        }
        val controller = remember {
            LifecycleCameraController(context).apply {
                setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
                // Dense codes (up to version 20) need more pixels than the default analysis size.
                imageAnalysisResolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                    .build()
                imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                setImageAnalysisAnalyzer(
                    executor,
                    analyzer(scanner) { code ->
                        ContextCompat.getMainExecutor(context).execute { report(code) }
                    },
                )
            }
        }
        LaunchedEffect(controller) { controller.bindToLifecycle(lifecycleOwner) }
        DisposableEffect(Unit) {
            onDispose {
                controller.unbind()
                controller.clearImageAnalysisAnalyzer()
                scanner.close()
                executor.shutdown()
            }
        }
        AndroidView(factory = { ctx -> PreviewView(ctx).apply { this.controller = controller } }, modifier = modifier)
    }

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    private fun analyzer(scanner: com.google.mlkit.vision.barcode.BarcodeScanner, onCode: (String) -> Unit) =
        ImageAnalysis.Analyzer { proxy ->
            val media = proxy.image
            if (media == null) {
                proxy.close()
                return@Analyzer
            }
            scanner.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
                .addOnSuccessListener { codes -> codes.mapNotNull { it.rawValue }.forEach(onCode) }
                .addOnCompleteListener { proxy.close() }
        }
}
