package com.veildns.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.veildns.app.ui.home.HomeScreen
import com.veildns.app.ui.home.HomeViewModel
import com.veildns.app.ui.settings.AppBypassScreen
import com.veildns.app.ui.settings.SettingsScreen
import com.veildns.app.ui.settings.SettingsViewModel
import com.veildns.app.ui.theme.VeilDnsTheme
import dagger.hilt.android.AndroidEntryPoint

private object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val APP_BYPASS = "app_bypass"
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val homeViewModel: HomeViewModel = hiltViewModel()
            val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()

            VeilDnsTheme(dynamicColor = homeUiState.dynamicColorEnabled) {
                val navController = rememberNavController()
                NavHost(
                    navController = navController,
                    startDestination = Routes.HOME,
                ) {
                    composable(Routes.HOME) {
                        HomeScreen(
                            viewModel = homeViewModel,
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        )
                    }
                    composable(Routes.SETTINGS) {
                        val settingsViewModel: SettingsViewModel = hiltViewModel()
                        SettingsScreen(
                            viewModel = settingsViewModel,
                            onBack = { navController.popBackStack() },
                            onOpenAppBypass = { navController.navigate(Routes.APP_BYPASS) },
                        )
                    }
                    composable(Routes.APP_BYPASS) {
                        val settingsViewModel: SettingsViewModel = hiltViewModel()
                        AppBypassScreen(
                            viewModel = settingsViewModel,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }
        }
    }
}
