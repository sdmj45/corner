package com.thecorner.presentation.balance

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thecorner.R
import com.thecorner.core.security.AuthOutcome
import com.thecorner.core.security.BiometricGate
import com.thecorner.domain.balance.AutofillPlanner
import kotlinx.coroutines.launch

/**
 * Checking a balance on the merchant's own page.
 *
 * ## Why the page is shown rather than queried
 *
 * These merchants publish no API for cardholders. What exists behind their
 * pages is undocumented, changes without notice, and is normally forbidden by
 * the terms attached to the card. Opening the real page keeps the person in
 * front of what is happening and keeps the app out of anything it was not
 * invited into.
 *
 * ## Why the fields are copied rather than filled
 *
 * Filling them automatically would mean knowing each site's field names and
 * keeping up as they change. A selector that goes stale does not fail
 * quietly in a harmless way: it would type a card number into whatever field
 * now matches, possibly a search box that logs it. Copying puts the value one
 * long-press away and cannot land in the wrong place.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BalanceCheckScreen(
    onBack: () -> Unit,
    viewModel: BalanceCheckViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var amountInput by remember { mutableStateOf("") }
    var webView by remember { mutableStateOf<WebView?>(null) }

    val biometricTitle = stringResource(R.string.biometric_title)
    val biometricSubtitle = stringResource(R.string.biometric_subtitle)
    val copiedMessage = stringResource(R.string.balance_copied)
    val filledMessage = stringResource(R.string.balance_filled)
    val notFilledMessage = stringResource(R.string.balance_not_filled)

    // The plaintext lives only while this screen does — in the app's memory
    // and in the page's form fields alike. Without the second part, opening
    // the checker for another card would show the previous card's number
    // sitting in the boxes.
    DisposableEffect(Unit) {
        onDispose {
            viewModel.lock()
            webView?.apply {
                clearFormData()
                loadUrl("about:blank")
                destroy()
            }
        }
    }

    // Leaves at once, without waiting on a message.
    //
    // showSnackbar suspends until the message goes away, so the screen stayed
    // on the merchant's page for several seconds after the balance had been
    // recorded — long enough to look as though nothing had happened. The
    // message was pointless anyway: it belonged to a screen about to be
    // dismissed. The confirmation the user actually gets is the new balance,
    // already on the card when they land back on it.
    LaunchedEffect(state.recorded) {
        if (state.recorded) onBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.card?.merchantName ?: stringResource(R.string.balance_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, stringResource(R.string.action_back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        val site = state.site
        if (site == null) {
            // Said plainly rather than sending the person somewhere random.
            Text(
                text = stringResource(
                    R.string.balance_no_site,
                    state.card?.merchantName.orEmpty(),
                ),
                modifier = Modifier.padding(padding).padding(16.dp),
            )
            return@Scaffold
        }

        Column(Modifier.padding(padding).fillMaxSize()) {
            Card(Modifier.fillMaxWidth().padding(12.dp)) {
                Column(
                    Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (site.needsAccount) {
                        Text(
                            text = stringResource(R.string.balance_needs_account),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (site.knownCaptcha) {
                        Text(
                            text = stringResource(R.string.balance_captcha_notice),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }

                    if (!state.unlocked) {
                        Button(
                            onClick = {
                                val activity = context as? FragmentActivity
                                if (activity == null) {
                                    viewModel.unlock(false)
                                } else {
                                    scope.launch {
                                        val outcome = BiometricGate.authenticate(
                                            activity = activity,
                                            title = biometricTitle,
                                            subtitle = biometricSubtitle,
                                        )
                                        viewModel.unlock(outcome == AuthOutcome.Success)
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.balance_unlock)) }
                    } else {
                        // Offered first, and failing over to copying rather
                        // than guessing. A page whose fields do not identify
                        // themselves gets nothing written into it.
                        Button(
                            onClick = {
                                val view = webView ?: return@Button
                                view.evaluateJavascript(AutofillBridge.READ_FIELDS_JS) { raw ->
                                    val plan = AutofillPlanner.plan(AutofillBridge.parseFields(raw))
                                    plan.cardNumberIndex?.let { index ->
                                        state.cardNumber?.let {
                                            view.evaluateJavascript(
                                                AutofillBridge.fillJs(index, it),
                                                null,
                                            )
                                        }
                                    }
                                    plan.pinIndex?.let { index ->
                                        state.pin?.let {
                                            view.evaluateJavascript(
                                                AutofillBridge.fillJs(index, it),
                                                null,
                                            )
                                        }
                                    }
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            if (plan.fillsNothing) notFilledMessage
                                            else filledMessage,
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.balance_autofill)) }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.cardNumber?.let { number ->
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(number))
                                        scope.launch { snackbarHostState.showSnackbar(copiedMessage) }
                                    },
                                ) { Text(stringResource(R.string.balance_copy_number)) }
                            }
                            state.pin?.let { pin ->
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(pin))
                                        scope.launch { snackbarHostState.showSnackbar(copiedMessage) }
                                    },
                                ) { Text(stringResource(R.string.balance_copy_pin)) }
                            }
                        }
                    }
                }
            }

            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        // A normal, visible browser session. No custom user
                        // agent and no automation: the point is to be an
                        // ordinary visitor, not to look like one.
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = WebViewClient()
                        loadUrl(site.url)
                        webView = this
                    }
                },
            )

            Card(Modifier.fillMaxWidth().padding(12.dp)) {
                Column(
                    Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.balance_record_hint),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        label = { Text(stringResource(R.string.balance_amount_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { viewModel.recordConfirmedBalance(amountInput) },
                        enabled = amountInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.balance_record_action)) }
                }
            }
        }
    }
}
