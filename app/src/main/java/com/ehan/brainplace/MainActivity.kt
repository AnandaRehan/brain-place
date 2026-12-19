package com.ehan.brainplace

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ehan.brainplace.data.settings.AppSettings
import com.ehan.brainplace.ui.chat.ChatScreen
import com.ehan.brainplace.ui.chat.ChatViewModel
import com.ehan.brainplace.ui.chats.ChatsScreen
import com.ehan.brainplace.ui.localizedContext
import com.ehan.brainplace.ui.models.ModelsScreen
import com.ehan.brainplace.ui.models.ModelsViewModel
import com.ehan.brainplace.ui.settings.SettingsScreen
import com.ehan.brainplace.ui.settings.SettingsViewModel
import com.ehan.brainplace.ui.about.AboutScreen
import com.ehan.brainplace.ui.theme.BrainPlaceTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as BrainPlaceApp).container
        setContent {
            BrainPlaceRoot(container)
        }
    }
}

@Composable
private fun BrainPlaceRoot(container: AppContainer) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    BrainPlaceTheme(themeMode = settings.themeMode) {
        val baseContext = LocalContext.current
        val localizedResources = remember(settings.language, baseContext) {
            localizedContext(baseContext, settings.language).resources
        }
        CompositionLocalProvider(
            LocalConfiguration provides localizedResources.configuration,
            LocalResources provides localizedResources,
        ) {
            BrainPlaceNav(container)
        }
    }
}

private object Routes {
    const val CHAT = "chat"
    const val CHATS = "chats"
    const val MODELS = "models"
    const val SETTINGS = "settings"
    const val ABOUT = "about"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrainPlaceNav(container: AppContainer) {
    val navController = rememberNavController()
    val chatViewModel: ChatViewModel = viewModel()
    val modelsViewModel: ModelsViewModel = viewModel()
    val settingsViewModel: SettingsViewModel = viewModel()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute == Routes.CHAT ||
        currentRoute == Routes.MODELS ||
        currentRoute == Routes.SETTINGS
    val imeVisible = WindowInsets.isImeVisible

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showBottomBar && !imeVisible) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == Routes.CHAT,
                        onClick = { navController.navigateTab(Routes.CHAT) },
                        icon = { Icon(Icons.Rounded.ChatBubble, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_chat)) },
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.MODELS,
                        onClick = { navController.navigateTab(Routes.MODELS) },
                        icon = { Icon(Icons.Rounded.Memory, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_models)) },
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.SETTINGS,
                        onClick = { navController.navigateTab(Routes.SETTINGS) },
                        icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_settings)) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.CHAT,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(Routes.CHAT) {
                ChatScreen(
                    viewModel = chatViewModel,
                    onOpenChats = { navController.navigate(Routes.CHATS) },
                    onOpenModels = { navController.navigateTab(Routes.MODELS) },
                )
            }
            composable(Routes.CHATS) {
                ChatsScreen(
                    viewModel = chatViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Routes.MODELS) {
                ModelsScreen(viewModel = modelsViewModel)
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    onClearChats = { chatViewModel.clearAllChats() },
                    onOpenAbout = { navController.navigate(Routes.ABOUT) },
                )
            }
            composable(Routes.ABOUT) {
                AboutScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}

private fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
