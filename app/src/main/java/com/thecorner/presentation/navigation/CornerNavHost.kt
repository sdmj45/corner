package com.thecorner.presentation.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.thecorner.domain.model.CardScope
import com.thecorner.presentation.giftcards.CardDetailScreen
import com.thecorner.presentation.giftcards.CardEditScreen
import com.thecorner.presentation.giftcards.CardListScreen
import com.thecorner.presentation.home.HomeScreen
import com.thecorner.presentation.ai.AiAssistantScreen
import com.thecorner.presentation.giftcards.CodeDisplayScreen
import com.thecorner.presentation.scanner.CameraMode
import com.thecorner.presentation.scanner.CameraScreen
import com.thecorner.presentation.scanner.ScanScreen
import com.thecorner.domain.model.CardFilterPreset
import com.thecorner.presentation.balance.BalanceCheckScreen
import com.thecorner.presentation.family.FamilyScreen
import com.thecorner.presentation.settings.SettingsScreen
import com.thecorner.presentation.transactions.HistoryScreen

@Composable
fun CornerApp(navController: NavHostController = rememberNavController()) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // Compared without the query part. The card list is declared as
    // "cards?filter={filter}", so a plain equality test said it was not a
    // top-level destination and hid the bottom bar entirely — leaving no way
    // back to the home screen.
    val baseRoute = currentRoute?.substringBefore('?')
    val isTopLevel = TopLevelDestination.entries.any { it.route == baseRoute }

    Scaffold(
        bottomBar = {
            if (isTopLevel) {
                CornerBottomBar(
                    currentRoute = baseRoute,
                    onNavigate = { destination ->
                        navController.navigate(destination.route) {
                            popUpTo(Routes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            CornerNavHost(navController = navController)
        }
    }
}

@Composable
private fun CornerNavHost(navController: NavHostController) {
    NavHost(
        navController = navController,
        startDestination = Routes.HOME,
        enterTransition = {
            slideIntoContainer(
                AnimatedContentTransitionScope.SlideDirection.Start,
                tween(220),
            ) + fadeIn(tween(220))
        },
        exitTransition = { fadeOut(tween(120)) },
        popEnterTransition = { fadeIn(tween(160)) },
        popExitTransition = {
            slideOutOfContainer(
                AnimatedContentTransitionScope.SlideDirection.End,
                tween(220),
            ) + fadeOut(tween(220))
        },
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                onCardClick = { navController.navigate(Routes.cardDetail(it)) },
                onAddCard = { navController.navigate(Routes.CARD_NEW) },
                onOpenCards = { preset -> navController.navigate(Routes.cards(preset)) },
                onScan = { navController.navigate(Routes.SCAN) },
                onAskAssistant = { navController.navigate(Routes.ASSISTANT) },
            )
        }

        composable(
            route = Routes.CARDS_ROUTE,
            arguments = listOf(
                navArgument(Routes.ARG_FILTER) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            CardListScreen(
                preset = CardFilterPreset.fromRoute(entry.arguments?.getString(Routes.ARG_FILTER)),
                onCardClick = { navController.navigate(Routes.cardDetail(it)) },
                onAddCard = { navController.navigate(Routes.CARD_NEW) },
            )
        }

        composable(Routes.SCAN) {
            ScanScreen(
                onReviewExtraction = { navController.navigate(Routes.CARD_NEW) },
                onOpenCamera = { mode -> navController.navigate(Routes.camera(mode)) },
                onEnterManually = { navController.navigate(Routes.CARD_NEW) },
            )
        }

        composable(Routes.HISTORY) {
            HistoryScreen(onCardClick = { navController.navigate(Routes.cardDetail(it)) })
        }

        composable(Routes.FAMILY) {
            FamilyScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                onOpenAssistant = { navController.navigate(Routes.ASSISTANT) },
                onOpenFamily = { navController.navigate(Routes.FAMILY) },
            )
        }

        composable(Routes.ASSISTANT) {
            AiAssistantScreen(
                onBack = { navController.popBackStack() },
                onOpenSettings = {
                    navController.navigate(Routes.SETTINGS) { popUpTo(Routes.HOME) }
                },
                onCardClick = { navController.navigate(Routes.cardDetail(it)) },
            )
        }

        composable(Routes.CARD_NEW) {
            CardEditScreen(onDone = { navController.popBackStack() })
        }

        composable(
            route = Routes.CAMERA,
            arguments = listOf(navArgument(Routes.ARG_CAMERA_MODE) { type = NavType.StringType }),
        ) { entry ->
            val mode = runCatching {
                CameraMode.valueOf(entry.arguments?.getString(Routes.ARG_CAMERA_MODE).orEmpty())
            }.getOrDefault(CameraMode.PHOTO)

            CameraScreen(
                mode = mode,
                onBack = { navController.popBackStack() },
                onReviewExtraction = {
                    navController.navigate(Routes.CARD_NEW) {
                        // La caméra ne doit pas réapparaître quand on revient
                        // du formulaire.
                        popUpTo(Routes.SCAN)
                    }
                },
            )
        }

        composable(
            route = Routes.CARD_CODE,
            arguments = listOf(navArgument(Routes.ARG_CARD_ID) { type = NavType.StringType }),
        ) {
            CodeDisplayScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = Routes.CARD_BALANCE,
            arguments = listOf(navArgument(Routes.ARG_CARD_ID) { type = NavType.StringType }),
        ) {
            BalanceCheckScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = Routes.CARD_DETAIL,
            arguments = listOf(navArgument(Routes.ARG_CARD_ID) { type = NavType.StringType }),
        ) {
            CardDetailScreen(
                onBack = { navController.popBackStack() },
                onEdit = { cardId -> navController.navigate(Routes.cardEdit(cardId)) },
                onShowCode = { cardId -> navController.navigate(Routes.cardCode(cardId)) },
                onCheckBalance = { cardId -> navController.navigate(Routes.cardBalance(cardId)) },
                onDeleted = { navController.popBackStack() },
            )
        }

        composable(
            route = Routes.CARD_EDIT,
            arguments = listOf(navArgument(Routes.ARG_CARD_ID) { type = NavType.StringType }),
        ) {
            CardEditScreen(onDone = { navController.popBackStack() })
        }
    }
}
