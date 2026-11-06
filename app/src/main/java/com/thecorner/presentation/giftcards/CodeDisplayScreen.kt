package com.thecorner.presentation.giftcards

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thecorner.R
import com.thecorner.core.barcode.CodeImageGenerator
import com.thecorner.core.security.AuthOutcome
import com.thecorner.core.security.BiometricGate
import com.thecorner.presentation.common.EmptyState
import com.thecorner.presentation.common.FullScreenLoader
import com.thecorner.presentation.common.VerticalSpacer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Affichage plein écran d'un code, destiné à être lu par une caisse.
 *
 * Deux détails rendent la lecture réellement fiable :
 *
 * - la **luminosité de l'écran est poussée au maximum** le temps de l'affichage,
 *   puis restaurée. Sous l'éclairage d'un magasin, un écran en mode économie
 *   d'énergie n'est tout simplement pas lu ;
 * - le code est dessiné sur **fond blanc** avec sa zone calme, quel que soit le
 *   thème de l'application. Un QR code en mode sombre n'est pas décodable.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodeDisplayScreen(
    onBack: () -> Unit,
    viewModel: CodeDisplayViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val generator = remember { CodeImageGenerator() }

    val biometricTitle = stringResource(R.string.biometric_title)
    val biometricSubtitle = stringResource(R.string.biometric_subtitle)

    // Luminosité maximale pendant l'affichage, restaurée en sortant.
    DisposableEffect(Unit) {
        val activity = context as? Activity
        val window = activity?.window
        val previous = window?.attributes?.screenBrightness
        window?.attributes = window?.attributes?.apply {
            screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
        }
        onDispose {
            window?.attributes = window?.attributes?.apply {
                screenBrightness = previous ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            viewModel.hide()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.merchantName.ifBlank { stringResource(R.string.code_display_title) }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.isLoading -> FullScreenLoader(Modifier.padding(padding))

            state.hasNoCode -> EmptyState(
                icon = Icons.Outlined.QrCode2,
                title = stringResource(R.string.code_display_unavailable),
                body = stringResource(R.string.detail_no_credentials),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            )

            !state.authenticated -> EmptyState(
                icon = Icons.Outlined.QrCode2,
                title = stringResource(R.string.detail_secrets_protected),
                body = stringResource(R.string.detail_secrets_hint),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                action = {
                    Button(onClick = {
                        val activity = context as? FragmentActivity
                        if (activity == null || !state.requiresAuth) {
                            viewModel.reveal()
                        } else {
                            scope.launch {
                                val outcome = BiometricGate.authenticate(
                                    activity = activity,
                                    title = biometricTitle,
                                    subtitle = biometricSubtitle,
                                )
                                if (outcome is AuthOutcome.Success ||
                                    outcome is AuthOutcome.Unavailable
                                ) {
                                    viewModel.reveal()
                                }
                            }
                        }
                    }) { Text(stringResource(R.string.action_show_code)) }
                },
            )

            else -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                state.qrCode?.let { code ->
                    CodeCard(
                        label = stringResource(R.string.code_display_qr),
                        content = code.content,
                        aspect = 1f,
                    ) { width ->
                        generator.generate(code.content, code.format, width, width)
                    }
                    VerticalSpacer(24)
                }
                state.barcode?.let { code ->
                    CodeCard(
                        label = stringResource(R.string.code_display_barcode),
                        content = code.content,
                        aspect = 2.6f,
                    ) { width ->
                        generator.generate(code.content, code.format, width, (width / 2.6f).toInt())
                    }
                }
                VerticalSpacer(24)
                Text(
                    text = stringResource(R.string.code_display_brightness),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                VerticalSpacer(32)
            }
        }
    }
}

@Composable
private fun CodeCard(
    label: String,
    content: String,
    aspect: Float,
    generate: suspend (widthPx: Int) -> android.graphics.Bitmap?,
) {
    val targetWidth = 900
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, content) {
        value = withContext(Dispatchers.Default) { generate(targetWidth) }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        VerticalSpacer(8)
        val image = bitmap
        if (image == null) {
            Text(
                text = stringResource(R.string.code_display_generation_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = label,
                contentScale = ContentScale.Fit,
                // Fond blanc explicite : un code dessiné sur fond sombre n'est
                // pas décodable par une douchette.
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspect)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .padding(8.dp),
            )
            VerticalSpacer(8)
            Text(
                text = content,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                textAlign = TextAlign.Center,
            )
        }
    }
}
