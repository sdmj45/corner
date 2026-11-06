package com.thecorner.presentation.scanner

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.NoPhotography
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thecorner.R
import com.thecorner.data.ocr.LiveBarcodeAnalyzer
import com.thecorner.domain.model.SourceType
import com.thecorner.presentation.common.EmptyState
import com.thecorner.presentation.common.VerticalSpacer
import java.io.File
import java.util.concurrent.Executors

/** Ce que la caméra doit faire. */
enum class CameraMode {
    /** Photographier la carte pour en reconnaître le texte. */
    PHOTO,

    /** Lire un QR code ou un code-barres en direct. */
    CODE,
}

/**
 * Écran caméra.
 *
 * La permission est demandée au moment où elle sert, pas au lancement de
 * l'application. Si elle est refusée, l'écran l'annonce clairement et renvoie
 * vers l'import de capture d'écran, qui n'exige aucune permission : le refus
 * n'enlève donc aucune fonctionnalité essentielle.
 */
@Composable
fun CameraScreen(
    mode: CameraMode,
    onBack: () -> Unit,
    onReviewExtraction: () -> Unit,
    viewModel: ScanViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var hasPermission by remember { mutableStateOf(context.hasCameraPermission()) }
    var permissionRequested by remember { mutableStateOf(false) }
    var captureError by remember { mutableStateOf(false) }

    val requestPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
        permissionRequested = true
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) requestPermission.launch(Manifest.permission.CAMERA)
    }

    LaunchedEffect(state) {
        if (state is ScanUiState.ReadyForReview) {
            viewModel.onReviewNavigated()
            onReviewExtraction()
        }
    }

    if (!hasPermission) {
        Column(Modifier.fillMaxSize()) {
            BackRow(onBack)
            EmptyState(
                icon = Icons.Outlined.NoPhotography,
                title = stringResource(R.string.camera_permission_title),
                body = stringResource(
                    if (permissionRequested) {
                        R.string.camera_permission_denied
                    } else {
                        R.string.camera_permission_body
                    },
                ),
                modifier = Modifier.fillMaxSize(),
                action = {
                    if (!permissionRequested) {
                        Button(onClick = {
                            requestPermission.launch(Manifest.permission.CAMERA)
                        }) { Text(stringResource(R.string.camera_permission_grant)) }
                    }
                },
            )
        }
        return
    }

    val imageCapture = remember(mode) {
        if (mode == CameraMode.PHOTO) ImageCapture.Builder().build() else null
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
            },
            update = { previewView ->
                val providerFuture = ProcessCameraProvider.getInstance(context)
                providerFuture.addListener({
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().apply {
                        surfaceProvider = previewView.surfaceProvider
                    }

                    val useCases = buildList {
                        add(preview)
                        imageCapture?.let { add(it) }
                        if (mode == CameraMode.CODE) {
                            add(
                                ImageAnalysis.Builder()
                                    // On ne traite que la dernière image : accumuler
                                    // du retard rendrait la visée désagréable.
                                    .setBackpressureStrategy(
                                        ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST,
                                    )
                                    .build()
                                    .apply {
                                        setAnalyzer(
                                            executor,
                                            LiveBarcodeAnalyzer(viewModel::acceptScannedCode),
                                        )
                                    },
                            )
                        }
                    }

                    runCatching {
                        provider.unbindAll()
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            *useCases.toTypedArray(),
                        )
                    }
                }, ContextCompat.getMainExecutor(context))
            },
        )

        BackRow(onBack, Modifier.align(Alignment.TopStart))

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .navigationBarsPadding()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(
                    if (mode == CameraMode.PHOTO) {
                        R.string.camera_hint_card
                    } else {
                        R.string.camera_hint_code
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
            )
            if (captureError) {
                VerticalSpacer(8)
                Text(
                    text = stringResource(R.string.camera_capture_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (mode == CameraMode.PHOTO) {
                VerticalSpacer(16)
                Button(
                    onClick = {
                        captureError = false
                        imageCapture?.capture(context, executor) { uri ->
                            if (uri == null) {
                                captureError = true
                            } else {
                                viewModel.analyzeImage(uri, SourceType.OCR_PHOTO)
                            }
                        }
                    },
                    enabled = state !is ScanUiState.Analyzing,
                ) { Text(stringResource(R.string.camera_capture)) }
            }
        }
    }
}

@Composable
private fun BackRow(onBack: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onBack, modifier = modifier.padding(8.dp)) {
        Icon(
            Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = stringResource(R.string.action_back),
            tint = Color.White,
        )
    }
}

private fun Context.hasCameraPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

/**
 * Prise de vue vers un fichier temporaire du cache.
 *
 * Le cache et non le stockage partagé : la photo d'une carte cadeau n'a rien à
 * faire dans la galerie. Si l'utilisateur confirme la fiche, l'image est
 * recopiée dans le stockage interne par `CardImageStore`.
 */
private fun ImageCapture.capture(
    context: Context,
    executor: java.util.concurrent.Executor,
    onResult: (String?) -> Unit,
) {
    val file = File.createTempFile("corner_capture_", ".jpg", context.cacheDir)
    val options = ImageCapture.OutputFileOptions.Builder(file).build()
    takePicture(
        options,
        executor,
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                ContextCompat.getMainExecutor(context).execute {
                    onResult(android.net.Uri.fromFile(file).toString())
                }
            }

            override fun onError(exception: ImageCaptureException) {
                file.delete()
                ContextCompat.getMainExecutor(context).execute { onResult(null) }
            }
        },
    )
}
