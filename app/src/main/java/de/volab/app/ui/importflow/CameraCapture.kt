package de.volab.app.ui.importflow

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import de.volab.app.R
import de.volab.app.privacy.ImageTools
import de.volab.app.ui.common.BigButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** CameraX preview + capture. The photo stays in memory only; nothing is written to storage. */
@Composable
fun CameraCapture(onPhoto: (Bitmap) -> Unit, onUnavailable: () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        asked = true
    }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }

    if (!granted) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.camera_permission), textAlign = TextAlign.Center)
            if (asked) BigButton(stringResource(R.string.import_gallery_instead), onClick = onUnavailable)
        }
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
        }
    }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(controller) { controller.bindToLifecycle(lifecycleOwner) }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx -> PreviewView(ctx).apply { this.controller = controller } },
            modifier = Modifier.fillMaxSize(),
        )
        Text(
            stringResource(R.string.camera_hint),
            modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
            color = androidx.compose.ui.graphics.Color.White,
            textAlign = TextAlign.Center,
        )
        LargeFloatingActionButton(
            onClick = {
                if (busy) return@LargeFloatingActionButton
                busy = true
                controller.takePicture(
                    ContextCompat.getMainExecutor(context),
                    object : ImageCapture.OnImageCapturedCallback() {
                        override fun onCaptureSuccess(image: ImageProxy) {
                            // Shrink first, then rotate, and both off the main thread: a full camera photo is big
                            // enough to freeze the screen (audit L29).
                            scope.launch {
                                val bmp = withContext(Dispatchers.Default) {
                                    try {
                                        val small = ImageTools.bound(image.toBitmap(), ImageTools.MAX_WORK_EDGE)
                                        ImageTools.rotate(small, image.imageInfo.rotationDegrees)
                                    } finally {
                                        image.close()
                                    }
                                }
                                busy = false
                                onPhoto(bmp)
                            }
                        }

                        override fun onError(exception: ImageCaptureException) {
                            busy = false
                        }
                    },
                )
            },
            modifier = Modifier.align(Alignment.BottomCenter).padding(32.dp),
        ) {
            if (busy) {
                CircularProgressIndicator()
            } else {
                Icon(Icons.Filled.CameraAlt, contentDescription = stringResource(R.string.camera_take), modifier = Modifier.size(36.dp))
            }
        }
    }
}
