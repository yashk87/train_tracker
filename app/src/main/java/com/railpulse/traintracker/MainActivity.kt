package com.railpulse.traintracker

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.viewmodel.compose.viewModel
import com.railpulse.traintracker.notifications.NotificationHelper
import com.railpulse.traintracker.ui.screens.SearchScreen
import com.railpulse.traintracker.ui.screens.SettingsScreen
import com.railpulse.traintracker.ui.screens.TrackedRoutesScreen
import com.railpulse.traintracker.ui.theme.RailPulseTheme
import com.railpulse.traintracker.ui.viewmodel.TrainTrackerViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RailPulseTheme {
                RailPulseRoot()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RailPulseRoot(viewModel: TrainTrackerViewModel = viewModel()) {
    val context = LocalContext.current
    val searchState by viewModel.searchState.collectAsState()
    val trackedRoutes by viewModel.trackedRoutes.collectAsState()
    val settings by viewModel.settings.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var hasNotifPermission by remember {
        mutableStateOf(NotificationHelper.hasNotificationPermission(context))
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val title = when (selectedTab) {
                        0 -> "RailPulse • Train Finder"
                        1 -> "Tracked Routes"
                        else -> "Settings"
                    }
                    Text(text = title, fontWeight = FontWeight.Bold)
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                    label = { Text("Search") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Bookmarks, contentDescription = "Tracked") },
                    label = { Text("Tracked (${trackedRoutes.size})") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> SearchScreen(
                    state = searchState,
                    onSelectFrom = viewModel::selectFromStation,
                    onSelectTo = viewModel::selectToStation,
                    onSwapStations = viewModel::swapStations,
                    onSelectDate = viewModel::selectDate,
                    onSelectClassFilter = viewModel::selectClassFilter,
                    onSearch = { viewModel.searchTrains(triggerHaptic = true) },
                    onTrackRoute = viewModel::trackCurrentRoute,
                    onJumpToRecommendedDate = viewModel::jumpToRecommendedDate,
                    onDismissBanner = viewModel::clearStatusBanner
                )
                1 -> TrackedRoutesScreen(
                    routes = trackedRoutes,
                    hasNotificationPermission = hasNotifPermission,
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onToggleAlert = viewModel::toggleRouteAlert,
                    onDeleteRoute = viewModel::deleteRoute,
                    onCheckAllNow = viewModel::runImmediateNotificationCheck
                )
                else -> SettingsScreen(
                    settings = settings,
                    onToggleHaptics = viewModel::updateHapticsEnabled,
                    onUpdateDataSource = viewModel::updateDataSource,
                    onUpdateNotificationTime = viewModel::updateDailyNotificationTime,
                    onSendTestNotification = viewModel::runImmediateNotificationCheck
                )
            }
        }
    }
}
