package com.example.deyemonitor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.deyemonitor.ui.DashboardScreen
import com.example.deyemonitor.ui.ForecastScreen
import com.example.deyemonitor.ui.MainViewModel
import com.example.deyemonitor.ui.SalesScreen
import com.example.deyemonitor.ui.StatsScreen
import com.example.deyemonitor.ui.WskaznikiScreen
import com.example.deyemonitor.ui.theme.DeyTheme
import com.example.deyemonitor.ui.theme.Solar

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            DeyTheme {
                MainAppScaffold(viewModel)
            }
        }
    }
}

private data class TabSpec(val route: String, val label: String, val icon: ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScaffold(viewModel: MainViewModel) {
    val navController = rememberNavController()
    var selectedTab by remember { mutableStateOf(0) }

    val tabs = listOf(
        TabSpec("dashboard", "Live", Icons.Filled.Home),
        TabSpec("stats", "Statystyki", Icons.Filled.Timeline),
        TabSpec("metrics", "Wskaźniki", Icons.Filled.Speed),
        TabSpec("forecast", "Prognoza", Icons.Filled.WbSunny),
        TabSpec("sales", "Sprzedaż", Icons.Filled.MonetizationOn)
    )
    val haptic = LocalHapticFeedback.current

    Scaffold(
        containerColor = Solar.Bg,
        bottomBar = {
            NavigationBar(
                containerColor = Color.White,
                tonalElevation = 0.dp
            ) {
                tabs.forEachIndexed { i, tab ->
                    NavigationBarItem(
                        selected = selectedTab == i,
                        onClick = {
                            if (selectedTab != i) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            selectedTab = i
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.startDestinationId)
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, fontSize = 10.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Solar.Amber,
                            selectedTextColor = Solar.Ink,
                            indicatorColor = Solar.Amber.copy(alpha = 0.14f),
                            unselectedIconColor = Solar.InkSoft,
                            unselectedTextColor = Solar.InkSoft
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "dashboard",
            modifier = Modifier.padding(innerPadding)
        ) {
            fadeComposable("dashboard") { DashboardScreen(viewModel) }
            fadeComposable("stats") { StatsScreen(viewModel) }
            fadeComposable("metrics") { WskaznikiScreen(viewModel) }
            fadeComposable("forecast") { ForecastScreen(viewModel) }
            fadeComposable("sales") { SalesScreen(viewModel) }
        }
    }
}

private fun NavGraphBuilder.fadeComposable(
    route: String,
    content: @Composable () -> Unit
) {
    composable(
        route = route,
        enterTransition = { fadeIn(animationSpec = tween(260)) },
        exitTransition = { fadeOut(animationSpec = tween(200)) }
    ) {
        content()
    }
}
