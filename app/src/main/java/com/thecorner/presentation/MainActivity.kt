package com.thecorner.presentation

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.thecorner.BuildConfig
import com.thecorner.core.debug.CrashReporter
import com.thecorner.data.local.preferences.UserPreferencesRepository
import com.thecorner.presentation.common.CrashReportDialog
import com.thecorner.presentation.navigation.CornerApp
import com.thecorner.presentation.theme.TheCornerTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
/**
 * Activité unique de l'application.
 *
 * Elle hérite de [FragmentActivity] et non de ComponentActivity : BiometricPrompt
 * s'appuie sur le gestionnaire de fragments pour survivre aux changements de
 * configuration pendant l'authentification.
 */
class MainActivity : FragmentActivity() {

    @Inject lateinit var preferencesRepository: UserPreferencesRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Les identifiants de famille et de membre sont créés au premier lancement.
        lifecycleScope.launch { preferencesRepository.current() }

        // FLAG_SECURE empêche la capture d'écran et masque le contenu dans la liste
        // des applications récentes : sans cela, un aperçu affichant un numéro de
        // carte resterait visible après la fermeture de l'application.
        lifecycleScope.launch {
            preferencesRepository.preferences
                .map { it.hideContentInRecents }
                .distinctUntilChanged()
                .collect { hide ->
                    if (hide) {
                        window.setFlags(
                            WindowManager.LayoutParams.FLAG_SECURE,
                            WindowManager.LayoutParams.FLAG_SECURE,
                        )
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
        }

        setContent {
            TheCornerTheme {
                CornerApp()

                if (BuildConfig.DEBUG) {
                    var report by remember { mutableStateOf(CrashReporter.read(this)) }
                    report?.let { crash ->
                        CrashReportDialog(
                            report = crash,
                            onDismiss = {
                                CrashReporter.clear(this)
                                report = null
                            },
                        )
                    }
                }
            }
        }
    }
}
