package com.example.deyemonitor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.deyemonitor.ui.AlertyScreen
import com.example.deyemonitor.ui.HistoriaScreen
import com.example.deyemonitor.ui.MainViewModel
import com.example.deyemonitor.ui.RynekScreen
import com.example.deyemonitor.ui.SprzetScreen
import com.example.deyemonitor.ui.TerazScreen
import com.example.deyemonitor.ui.theme.DeyTheme
import com.example.deyemonitor.ui.theme.EnergyColors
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
        TabSpec("teraz", "Teraz", Icons.Filled.Bolt),
        TabSpec("rynek", "Rynek", Icons.Filled.Insights),
        TabSpec("historia", "Historia", Icons.Filled.History),
        TabSpec("sprzet", "Sprzęt", Icons.Filled.Shield)
    )
    val haptic = LocalHapticFeedback.current
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    Scaffold(
        containerColor = Solar.Bg,
        bottomBar = {
            if (currentRoute != "alerty") {
                NavigationBar(
                    containerColor = Solar.NavBar,
                    tonalElevation = 0.dp
                ) {
                    tabs.forEachIndexed { i, tab ->
                        NavigationBarItem(
                            selected = selectedTab == i,
                            onClick = {
                                if (selectedTab != i) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedTab = i
                                }
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.startDestinationId) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Box(
                                    modifier = Modifier
                                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                                        .background(
                                            if (selectedTab == i) EnergyColors.Accent.copy(alpha = 0.14f)
                                            else Color.Transparent
                                        )
                                        .padding(horizontal = 14.dp, vertical = 4.dp)
                                ) {
                                    Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(22.dp))
                                }
                            },
                            label = { Text(tab.label, fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) },
                            alwaysShowLabel = true,
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = EnergyColors.Accent,
                                selectedTextColor = Solar.InkSoft,
                                indicatorColor = Color.Transparent,
                                unselectedIconColor = Solar.Faint,
                                unselectedTextColor = Solar.Faint
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "teraz",
            modifier = Modifier.padding(innerPadding)
        ) {
            fadeComposable("teraz") {
                TerazScreen(
                    viewModel,
                    onAlerts = { navController.navigate("alerty") },
                    onMarket = {
                        selectedTab = 1
                        navController.navigate("rynek") {
                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            fadeComposable("rynek") {
                RynekScreen(viewModel, onAlerts = { navController.navigate("alerty") })
            }
            fadeComposable("historia") {
                HistoriaScreen(viewModel, onAlerts = { navController.navigate("alerty") })
            }
            fadeComposable("sprzet") {
                SprzetScreen(viewModel, onAlerts = { navController.navigate("alerty") })
            }
            fadeComposable("alerty") {
                AlertyScreen(viewModel, onBack = { navController.popBackStack() })
            }
        }
    }
}

private fun NavGraphBuilder.fadeComposable(
    route: String,
    content: @Composable () -> Unit
) {
    composable(
        route = route,
        enterTransition = { fadeIn(animationSpec = tween(220)) },
        exitTransition = { fadeOut(animationSpec = tween(180)) }
    ) {
        content()
    }
}