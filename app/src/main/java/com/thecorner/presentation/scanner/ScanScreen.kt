package com.thecorner.presentation.scanner

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thecorner.R
import com.thecorner.core.utils.DomainError
import com.thecorner.domain.model.SourceType
import com.thecorner.presentation.common.ConfirmDialog
import com.thecorner.presentation.common.VerticalSpacer

/**
 * Point d'entrée des trois façons d'ajouter une carte sans tout retaper.
 *
 * L'import depuis la galerie utilise le sélecteur de photos système : il ne
 * demande **aucune permission** et ne donne accès qu'à l'image choisie, alors
 * qu'une permission de lecture du stockage ouvrirait toute la pellicule.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    onReviewExtraction: () -> Unit,
    onOpenCamera: (CameraMode) -> Unit,
    onEnterManually: () -> Unit,
    viewModel: ScanViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        uri?.let {
            viewModel.analyzeImage(it.toString(), SourceType.OCR_SCREENSHOT)
        }
    }

    LaunchedEffect(state) {
        if (state is ScanUiState.ReadyForReview) {
            viewModel.onReviewNavigated()
            onReviewExtraction()
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.scan_title)) })

        if (state is ScanUiState.Analyzing) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    VerticalSpacer(16)
                    Text(stringResource(R.string.scan_analyzing))
                }
            }
            return@Column
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text(
                text = stringResource(R.string.scan_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            VerticalSpacer(20)

            ScanAction(
                icon = Icons.Outlined.PhotoLibrary,
                title = stringResource(R.string.scan_import_title),
                body = stringResource(R.string.scan_import_body),
                onClick = {
                    pickImage.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
            )
            VerticalSpacer(12)
            ScanAction(
                icon = Icons.Outlined.PhotoCamera,
                title = stringResource(R.string.scan_photo_title),
                body = stringResource(R.string.scan_photo_body),
                onClick = { onOpenCamera(CameraMode.PHOTO) },
            )
            VerticalSpacer(12)
            ScanAction(
                icon = Icons.Outlined.QrCodeScanner,
                title = stringResource(R.string.scan_code_title),
                body = stringResource(R.string.scan_code_body),
                onClick = { onOpenCamera(CameraMode.CODE) },
            )

            VerticalSpacer(24)
            Text(
                text = stringResource(R.string.scan_privacy_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    (state as? ScanUiState.Failed)?.let { failed ->
        // Un message par cause : « rien reconnu » et « image illisible » appellent
        // des gestes différents de la part de l'utilisateur, les confondre ne
        // l'aide pas à s'en sortir.
        val (titleRes, bodyRes) = when (failed.error) {
            DomainError.NothingRecognized ->
                R.string.scan_nothing_found_title to R.string.scan_nothing_found_body

            DomainError.ImageUnreadable ->
                R.string.scan_unreadable_title to R.string.scan_unreadable_body

            else ->
                R.string.scan_unexpected_title to R.string.scan_unexpected_body
        }
        ConfirmDialog(
            title = stringResource(titleRes),
            body = stringResource(bodyRes),
            confirmLabel = stringResource(R.string.scan_enter_manually),
            dismissLabel = stringResource(R.string.action_close),
            onConfirm = {
                viewModel.dismissError()
                onEnterManually()
            },
            onDismiss = viewModel::dismissError,
        )
    }
}

@Composable
private fun ScanAction(
    icon: ImageVector,
    title: String,
    body: String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(icon, contentDescription = null, Modifier.size(32.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
