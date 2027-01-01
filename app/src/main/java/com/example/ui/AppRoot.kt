package com.example.ui

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.components.PinEntryOverlay
import com.example.ui.navigation.AppRoutes
import com.example.ui.screens.CameraTestScreen
import com.example.ui.screens.ChildLibraryScreen
import com.example.ui.screens.MemoryDetailScreen
import com.example.ui.screens.MergedPlayerScreen
import com.example.ui.screens.MergedVideosScreen
import com.example.ui.screens.PreviewEditScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WatchRecordScreen
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch

private data class BottomTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
)

@Composable
fun AppRoot(viewModel: MainViewModel = viewModel()) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val children by viewModel.children.collectAsStateWithLifecycle()
    val videosA by viewModel.videosA.collectAsStateWithLifecycle()
    val videosB by viewModel.videosB.collectAsStateWithLifecycle()
    val allSessions by viewModel.allSessions.collectAsStateWithLifecycle()
    val completedSessions by viewModel.completedSessions.collectAsStateWithLifecycle()
    val pendingOrActiveSessions by viewModel.pendingOrActiveSessions.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val deviceCaps by viewModel.deviceCapabilities.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val isPinUnlocked by viewModel.isPinUnlocked.collectAsStateWithLifecycle()

    var pinError by remember { mutableStateOf<String?>(null) }

    val childAName = children.firstOrNull { it.id == "A" }?.displayName ?: "Bé A"
    val childBName = children.firstOrNull { it.id == "B" }?.displayName ?: "Bé B"

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // PIN Gate protecting both children's libraries when enabled
    if (settings.pinEnabled && !isPinUnlocked) {
        PinEntryOverlay(
            errorText = pinError,
            onPinComplete = { pin ->
                scope.launch {
                    val ok = viewModel.verifyPin(pin)
                    pinError = if (ok) null else "Mã PIN chưa đúng. Vui lòng thử lại."
                }
            },
        )
        return
    }

    val tabs = listOf(
        BottomTab(AppRoutes.CHILD_A, childAName, Icons.Rounded.ChildCare, Icons.Outlined.ChildCare, "nav_tab_a"),
        BottomTab(AppRoutes.CHILD_B, childBName, Icons.Rounded.Face, Icons.Outlined.Face, "nav_tab_b"),
        BottomTab(AppRoutes.MERGED, "Đã ghép", Icons.Rounded.VideoLibrary, Icons.Outlined.VideoLibrary, "nav_tab_merged"),
        BottomTab(AppRoutes.SETTINGS, "Cài đặt", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_tab_settings"),
    )

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showTopLevelNav = currentRoute in tabs.map { it.route }
    val activeBadgeCount = pendingOrActiveSessions.count {
        it.status == "MERGING" || it.status == "QUEUED" || it.status == "FAILED"
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    )
                )
            )
    ) {
        val useRail = maxWidth >= 600.dp

        val navigateTopLevel: (String) -> Unit = { route ->
            navController.navigate(route) {
                popUpTo(AppRoutes.CHILD_A) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }

        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = if (showTopLevelNav) WindowInsets.safeDrawing else WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showTopLevelNav && !useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(tab.route) },
                                icon = {
                                    if (tab.route == AppRoutes.MERGED && activeBadgeCount > 0) {
                                        BadgedBox(badge = { Badge { Text("$activeBadgeCount") } }) {
                                            Icon(
                                                if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label,
                                            )
                                        }
                                    } else {
                                        Icon(
                                            if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label,
                                        )
                                    }
                                },
                                label = { Text(tab.label, maxLines = 1) },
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
                if (showTopLevelNav && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(tab.route) },
                                icon = {
                                    Icon(
                                        if (selected) tab.selectedIcon else tab.unselectedIcon,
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
                    NavHost(
                        navController = navController,
                        startDestination = AppRoutes.CHILD_A,
                    ) {
                        composable(AppRoutes.CHILD_A) {
                            ChildLibraryScreen(
                                childId = "A",
                                childName = childAName,
                                videos = videosA,
                                allSessions = allSessions,
                                pendingOrActiveSessions = pendingOrActiveSessions,
                                isImporting = isImporting,
                                onImportVideo = { uri -> viewModel.importVideo("A", uri) },
                                onRenameChild = { name -> viewModel.updateChildName("A", name) },
                                onRenameVideo = { v, t, s -> viewModel.renameMemoryVideo(v, t, s) },
                                onDeleteVideo = { v -> viewModel.deleteMemoryVideo(v) },
                                onOpenMemoryDetail = { v -> navController.navigate(AppRoutes.memoryDetail(v.id)) },
                                onQuickWatch = { v -> navController.navigate(AppRoutes.watchRecord(v.id)) },
                                onOpenMergedTab = { navigateTopLevel(AppRoutes.MERGED) },
                            )
                        }

                        composable(AppRoutes.CHILD_B) {
                            ChildLibraryScreen(
                                childId = "B",
                                childName = childBName,
                                videos = videosB,
                                allSessions = allSessions,
                                pendingOrActiveSessions = pendingOrActiveSessions,
                                isImporting = isImporting,
                                onImportVideo = { uri -> viewModel.importVideo("B", uri) },
                                onRenameChild = { name -> viewModel.updateChildName("B", name) },
                                onRenameVideo = { v, t, s -> viewModel.renameMemoryVideo(v, t, s) },
                                onDeleteVideo = { v -> viewModel.deleteMemoryVideo(v) },
                                onOpenMemoryDetail = { v -> navController.navigate(AppRoutes.memoryDetail(v.id)) },
                                onQuickWatch = { v -> navController.navigate(AppRoutes.watchRecord(v.id)) },
                                onOpenMergedTab = { navigateTopLevel(AppRoutes.MERGED) },
                            )
                        }

                        composable(AppRoutes.MERGED) {
                            MergedVideosScreen(
                                childAName = childAName,
                                childBName = childBName,
                                completedSessions = completedSessions,
                                pendingOrActiveSessions = pendingOrActiveSessions,
                                storage = viewModel.storage,
                                onOpenMergedPlayer = { s -> navController.navigate(AppRoutes.mergedPlayer(s.id)) },
                                onOpenPreview = { s -> navController.navigate(AppRoutes.previewEdit(s.id)) },
                                onRetryMerge = { s -> viewModel.retryMerge(s.id) },
                                onExportToUri = { s, uri -> viewModel.exportMergedVideoToUri(s, uri) },
                                onDeleteSession = { s -> viewModel.deleteSession(s) },
                            )
                        }

                        composable(AppRoutes.SETTINGS) {
                            SettingsScreen(
                                settings = settings,
                                storageStats = storageStats,
                                deviceCapabilities = deviceCaps,
                                onSetMinDuration = viewModel::setMinSaveDuration,
                                onSetVideoQuality = viewModel::setVideoQuality,
                                onSetMergeLayoutMode = viewModel::setMergeLayoutMode,
                                onSetPipPosition = viewModel::setPipPosition,
                                onSetPipScale = viewModel::setPipScale,
                                onSetOriginalVolume = viewModel::setDefaultOriginalVolume,
                                onSetMicVolume = viewModel::setDefaultMicVolume,
                                onSetKeepOriginals = viewModel::setKeepOriginalFiles,
                                onSetUseMediaProjection = viewModel::setUseMediaProjection,
                                onSetCustomFolder = viewModel::setCustomSaveFolder,
                                onEnablePin = viewModel::enablePin,
                                onDisablePin = viewModel::disablePin,
                                onCleanCache = viewModel::cleanupDiscardedTempCache,
                                onRefreshDiagnostics = viewModel::refreshDiagnostics,
                                onOpenCameraTest = { navController.navigate(AppRoutes.CAMERA_TEST) },
                            )
                        }

                        composable(AppRoutes.CAMERA_TEST) {
                            CameraTestScreen(onBack = { navController.popBackStack() })
                        }

                        composable(
                            route = AppRoutes.MEMORY_DETAIL,
                            arguments = listOf(navArgument("memoryId") { type = NavType.StringType }),
                        ) { entry ->
                            val memoryId = entry.arguments?.getString("memoryId").orEmpty()
                            val video by viewModel.repository.observeVideoById(memoryId)
                                .collectAsStateWithLifecycle(initialValue = null)
                            val sessions by viewModel.repository.observeSessionsForMemory(memoryId)
                                .collectAsStateWithLifecycle(initialValue = emptyList())
                            MemoryDetailScreen(
                                video = video,
                                sessions = sessions,
                                minSaveDurationSec = settings.minSaveDurationSec,
                                onBack = { navController.popBackStack() },
                                onWatchAndRecord = { v -> navController.navigate(AppRoutes.watchRecord(v.id)) },
                                onOpenPreview = { s -> navController.navigate(AppRoutes.previewEdit(s.id)) },
                                onOpenMergedPlayer = { s -> navController.navigate(AppRoutes.mergedPlayer(s.id)) },
                            )
                        }

                        composable(
                            route = AppRoutes.WATCH_RECORD,
                            arguments = listOf(navArgument("memoryId") { type = NavType.StringType }),
                        ) { entry ->
                            val memoryId = entry.arguments?.getString("memoryId").orEmpty()
                            val memory by viewModel.repository.observeVideoById(memoryId)
                                .collectAsStateWithLifecycle(initialValue = null)
                            WatchRecordScreen(
                                memory = memory,
                                settings = settings,
                                storage = viewModel.storage,
                                onSaveSession = { sid, mem, mode, screenPath, camPath, dur, start, end, evs ->
                                    viewModel.saveRecordedSession(
                                        sessionId = sid,
                                        memory = mem,
                                        captureMode = mode,
                                        screenVideoPath = screenPath,
                                        cameraVideoPath = camPath,
                                        durationMs = dur,
                                        startedAt = start,
                                        endedAt = end,
                                        timelineEvents = evs,
                                    )
                                },
                                onDiscardedShort = { msg ->
                                    viewModel.emitMessage(msg)
                                    navController.popBackStack()
                                },
                                onNavigateToPreview = { sessionId ->
                                    navController.navigate(AppRoutes.previewEdit(sessionId)) {
                                        popUpTo(AppRoutes.watchRecord(memoryId)) { inclusive = true }
                                    }
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = AppRoutes.PREVIEW_EDIT,
                            arguments = listOf(navArgument("sessionId") { type = NavType.StringType }),
                        ) { entry ->
                            val sessionId = entry.arguments?.getString("sessionId").orEmpty()
                            val session by viewModel.repository.observeSessionById(sessionId)
                                .collectAsStateWithLifecycle(initialValue = null)
                            val events by viewModel.repository.observeEventsForSession(sessionId)
                                .collectAsStateWithLifecycle(initialValue = emptyList())
                            PreviewEditScreen(
                                session = session,
                                events = events,
                                onStartMerge = { id, trimS, trimE, origVol, micVol, pipPos, pipPct, pipAspect, quality, layout, cameraZoom ->
                                    viewModel.startBackgroundMerge(
                                        id, trimS, trimE, origVol, micVol, pipPos, pipPct, pipAspect, quality, layout, cameraZoom
                                    )
                                    navController.navigate(AppRoutes.MERGED) {
                                        popUpTo(AppRoutes.CHILD_A) { saveState = true }
                                        launchSingleTop = true
                                    }
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = AppRoutes.MERGED_PLAYER,
                            arguments = listOf(navArgument("sessionId") { type = NavType.StringType }),
                        ) { entry ->
                            val sessionId = entry.arguments?.getString("sessionId").orEmpty()
                            val session by viewModel.repository.observeSessionById(sessionId)
                                .collectAsStateWithLifecycle(initialValue = null)
                            MergedPlayerScreen(
                                session = session,
                                storage = viewModel.storage,
                                onExportToUri = viewModel::exportMergedVideoToUri,
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }
}
