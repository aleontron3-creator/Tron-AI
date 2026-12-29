package com.example

import android.os.Bundle
import android.webkit.CookieManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CandlestickChart
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.ui.TronViewModel
import com.example.ui.components.SensitiveActionConfirmationDialog
import com.example.ui.screens.AnalystScreen
import com.example.ui.screens.OrdersScreen
import com.example.ui.screens.PlanScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.TerminalScreen
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.TronAiTheme

private enum class TronTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
) {
    TERMINAL("Terminal", Icons.Filled.Language, Icons.Outlined.Language, "nav_terminal"),
    ANALYST("Analyst", Icons.Filled.Analytics, Icons.Outlined.Analytics, "nav_analyst"),
    PLAN("Plan", Icons.Filled.Schedule, Icons.Outlined.Schedule, "nav_plan"),
    ORDERS("Orders", Icons.Filled.CandlestickChart, Icons.Outlined.CandlestickChart, "nav_orders"),
    REPORTS("History", Icons.Filled.Assessment, Icons.Outlined.Assessment, "nav_reports"),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before Compose UI, ViewModels, or AI calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            TronAiTheme {
                TronAiApp()
            }
        }
    }

    override fun onPause() {
        super.onPause()
        runCatching { CookieManager.getInstance().flush() }
    }

    override fun onStop() {
        super.onStop()
        runCatching { CookieManager.getInstance().flush() }
    }
}

@Composable
private fun TronAiApp(viewModel: TronViewModel = viewModel()) {
    var activeTab by remember { mutableStateOf(TronTab.TERMINAL) }
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
    val browserState by viewModel.webController.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(toastMessage) {
        toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeToast()
        }
    }

    // Back button returns to Terminal from secondary tabs, or navigates Exness browser history.
    BackHandler(enabled = activeTab != TronTab.TERMINAL || browserState.canGoBack) {
        if (activeTab != TronTab.TERMINAL) {
            activeTab = TronTab.TERMINAL
        } else {
            viewModel.webController.goBack()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        TronTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = CyanPulse,
                                    selectedTextColor = CyanPulse,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                    ) {
                        TronTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    // Retain TerminalScreen composed so Exness login cookies and chart stay alive across tab switches.
                    TerminalScreen(
                        viewModel = viewModel,
                        onOpenAnalystTab = { activeTab = TronTab.ANALYST },
                        modifier = Modifier.alpha(if (activeTab == TronTab.TERMINAL) 1f else 0f),
                    )

                    if (activeTab != TronTab.TERMINAL) {
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            when (activeTab) {
                                TronTab.ANALYST -> AnalystScreen(
                                    viewModel = viewModel,
                                    onJumpToTerminal = { activeTab = TronTab.TERMINAL },
                                    onJumpToReports = { activeTab = TronTab.REPORTS },
                                )
                                TronTab.PLAN -> PlanScreen(viewModel = viewModel)
                                TronTab.ORDERS -> OrdersScreen(
                                    viewModel = viewModel,
                                    onJumpToTerminal = { activeTab = TronTab.TERMINAL },
                                )
                                TronTab.REPORTS -> ReportsScreen(viewModel = viewModel)
                                TronTab.TERMINAL -> Unit
                            }
                        }
                    }
                }
            }
        }
    }

    pendingConfirmation?.let { pending ->
        SensitiveActionConfirmationDialog(
            action = pending,
            onConfirm = { viewModel.confirmPendingAction() },
            onDismiss = { viewModel.dismissPendingAction() },
        )
    }
}
