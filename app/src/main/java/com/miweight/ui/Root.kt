package com.miweight.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

private object Routes {
    const val TODAY = "today"
    const val WEIGH = "weigh"
    const val HISTORY = "history"
    const val MANUAL = "manual"
    const val DETAIL = "detail/{id}"
    const val PROFILE = "profile"
    const val SETTINGS = "settings"
}

@Composable
fun MiWeightRoot() {
    val nav = rememberNavController()
    val weighVm: MeasureViewModel = viewModel()
    val session by weighVm.weighSession.collectAsState()

    LaunchedEffect(session?.token) {
        val route = nav.currentDestination?.route
        if (session != null && route != Routes.WEIGH && route != Routes.MANUAL) {
            nav.navigate(Routes.WEIGH) { launchSingleTop = true }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Routes.TODAY,
            modifier = Modifier.padding(padding),
        ) {
            composable(Routes.TODAY) {
                MeasureScreen(
                    onOpenHistory = { nav.navigate(Routes.HISTORY) },
                    onOpenProfile = { nav.navigate(Routes.PROFILE) },
                    onOpenRecord = { id -> nav.navigate("detail/$id") },
                )
            }
            composable(Routes.HISTORY) {
                HistoryScreen(
                    onBack = { nav.popBackStack() },
                    onAddManual = { nav.navigate(Routes.MANUAL) },
                    onOpen = { id -> nav.navigate("detail/$id") },
                )
            }
            composable(Routes.MANUAL) {
                ManualMeasurementScreen(
                    onBack = { nav.popBackStack() },
                    onSaved = { id ->
                        nav.navigate("detail/$id") {
                            popUpTo(Routes.MANUAL) { inclusive = true }
                        }
                    },
                )
            }
            composable(Routes.WEIGH) {
                WeighScreen(
                    onClose = { nav.popBackStack() },
                    onOpenProfile = { nav.navigate(Routes.PROFILE) },
                    onOpenRecord = { id -> nav.navigate("detail/$id") },
                )
            }
            composable(
                route = Routes.DETAIL,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) {
                DetailScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.PROFILE) {
                ProfileScreen(
                    onBack = { nav.popBackStack() },
                    onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(onBack = { nav.popBackStack() })
            }
        }
    }
}
