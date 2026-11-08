package com.thecorner.presentation.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.thecorner.R

/** Routes de navigation. Les paramètres sont toujours des identifiants, jamais des données. */
object Routes {
    const val HOME = "home"
    const val CARDS = "cards"

    /**
     * Declared route for the card list.
     *
     * The filter is an optional query argument, so navigating to plain
     * "cards" from the bottom bar still matches and the tab keeps its
     * selected state.
     */
    const val CARDS_ROUTE = "cards?filter={filter}"
    const val ARG_FILTER = "filter"
    const val SCAN = "scan"
    const val HISTORY = "history"
    const val SETTINGS = "settings"

    const val CARD_DETAIL = "card/{cardId}"
    const val CARD_EDIT = "card/{cardId}/edit"
    const val CARD_NEW = "card/new"
    const val CARD_CODE = "card/{cardId}/code"
    const val CAMERA = "camera/{mode}"
    const val ASSISTANT = "assistant"
    const val FAMILY = "family"
    const val CARD_BALANCE = "card/{cardId}/balance"

    const val ARG_CARD_ID = "cardId"
    const val ARG_CAMERA_MODE = "mode"

    fun cardDetail(cardId: String) = "card/$cardId"
    fun cardEdit(cardId: String) = "card/$cardId/edit"
    fun cardCode(cardId: String) = "card/$cardId/code"
    fun cardBalance(cardId: String) = "card/$cardId/balance"

    fun cards(preset: com.thecorner.domain.model.CardFilterPreset) = "cards?filter=${preset.name}"
    fun camera(mode: com.thecorner.presentation.scanner.CameraMode) = "camera/${mode.name}"
}

/** Onglet de la barre de navigation principale. */
enum class TopLevelDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    HOME(Routes.HOME, R.string.nav_home, Icons.Outlined.Home),
    CARDS(Routes.CARDS, R.string.nav_cards, Icons.Outlined.CreditCard),
    SCAN(Routes.SCAN, R.string.nav_scan, Icons.Outlined.QrCodeScanner),
    HISTORY(Routes.HISTORY, R.string.nav_history, Icons.AutoMirrored.Outlined.List),
    SETTINGS(Routes.SETTINGS, R.string.nav_settings, Icons.Outlined.Settings),
}
