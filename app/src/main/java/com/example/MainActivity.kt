package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.CallType
import com.example.data.QueueState
import com.example.ui.BaatCheetViewModel
import com.example.ui.components.AppShareSheet
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.CallsScreen
import com.example.ui.screens.ChatDetailScreen
import com.example.ui.screens.ChatsScreen
import com.example.ui.screens.QueueScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StorageScreen
import com.example.ui.theme.BaatCheetTheme

object Routes {
    const val CHATS = "chats"
    const val CALLS = "calls"
    const val QUEUE = "queue"
    const val STORAGE = "storage"
    const val SETTINGS = "settings"
    const val CHAT_DETAIL = "chat_detail/{chatId}"

    fun chatDetail(chatId: String) = "chat_detail/$chatId"
}

private data class TopDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val topDestinations = listOf(
    TopDestination(
        route = Routes.CHATS,
        label = "Chats",
        selectedIcon = Icons.Filled.ChatBubble,
        unselectedIcon = Icons.Outlined.ChatBubbleOutline,
        testTag = "nav_tab_chats"
    ),
    TopDestination(
        route = Routes.CALLS,
        label = "Calls",
        selectedIcon = Icons.Filled.Call,
        unselectedIcon = Icons.Outlined.Call,
        testTag = "nav_tab_calls"
    ),
    TopDestination(
        route = Routes.QUEUE,
        label = "Queue",
        selectedIcon = Icons.Filled.CloudQueue,
        unselectedIcon = Icons.Outlined.CloudQueue,
        testTag = "nav_tab_queue"
    ),
    TopDestination(
        route = Routes.STORAGE,
        label = "Storage",
        selectedIcon = Icons.Filled.PieChart,
        unselectedIcon = Icons.Outlined.PieChart,
        testTag = "nav_tab_storage"
    ),
    TopDestination(
        route = Routes.SETTINGS,
        label = "Settings",
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_tab_settings"
    )
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: BaatCheetViewModel = viewModel()
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()

            BaatCheetTheme(themeMode = prefs.themeMode) {
                BaatCheetApp(viewModel = viewModel)
            }
        }
    }
}

@Composable
fun BaatCheetApp(viewModel: BaatCheetViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.CHATS
    val showTopNavChrome = remember(currentRoute) {
        topDestinations.any { it.route == currentRoute }
    }

    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val chatRows by viewModel.chatRows.collectAsStateWithLifecycle()
    val queueItems by viewModel.queueItems.collectAsStateWithLifecycle()
    val activeCall by viewModel.activeCall.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showShareSheet by remember { mutableStateOf(false) }
    LaunchedEffect(toastMessage) {
        toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeToast()
        }
    }

    val activeQueueCount = remember(queueItems) {
        queueItems.count {
            it.state == QueueState.WAITING_PEER.name ||
                it.state == QueueState.PENDING.name ||
                it.state == QueueState.RETRYING.name ||
                it.state == QueueState.FAILED.name
        }
    }
    val unreadChatsCount = remember(chatRows) {
        chatRows.count { it.contact.unreadCount > 0 }
    }

    val navigateToTab: (String) -> Unit = remember(navController) {
        { route ->
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (showTopNavChrome && !useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        topDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                modifier = Modifier.testTag(dest.testTag),
                                icon = {
                                    NavTabIcon(
                                        dest = dest,
                                        selected = selected,
                                        unreadCount = unreadChatsCount,
                                        queueCount = activeQueueCount
                                    )
                                },
                                label = { Text(dest.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize()) {
                if (showTopNavChrome && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.padding(top = innerPadding.calculateTopPadding())
                    ) {
                        topDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                modifier = Modifier.testTag(dest.testTag),
                                icon = {
                                    NavTabIcon(
                                        dest = dest,
                                        selected = selected,
                                        unreadCount = unreadChatsCount,
                                        queueCount = activeQueueCount
                                    )
                                },
                                label = { Text(dest.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = Routes.CHATS,
                    modifier = Modifier
                        .weight(1f)
                        .padding(
                            bottom = if (showTopNavChrome && !useRail) innerPadding.calculateBottomPadding() else 0.dp
                        )
                ) {
                    composable(Routes.CHATS) {
                        val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
                        val selectedChatFilter by viewModel.selectedChatFilter.collectAsStateWithLifecycle()
                        val networkStatus by viewModel.networkStatus.collectAsStateWithLifecycle()
                        val isServerRunning by viewModel.isServerRunning.collectAsStateWithLifecycle()

                        ChatsScreen(
                            rows = chatRows,
                            searchQuery = searchQuery,
                            selectedFilter = selectedChatFilter,
                            strictOfflineMode = prefs.strictOfflineMode,
                            networkStatus = networkStatus,
                            isServerRunning = isServerRunning,
                            totalQueuedCount = activeQueueCount,
                            onSearchChange = viewModel::updateSearchQuery,
                            onFilterSelected = viewModel::selectChatFilter,
                            onOpenChat = { chatId ->
                                navController.navigate(Routes.chatDetail(chatId))
                            },
                            onToggleOfflineMode = viewModel::setStrictOfflineMode,
                            onCreateContact = { name, handle, ip ->
                                viewModel.createContact(name, handle, ip) { newId ->
                                    navController.navigate(Routes.chatDetail(newId))
                                }
                            },
                            onOpenQueueTab = { navigateToTab(Routes.QUEUE) },
                            onShareApp = { showShareSheet = true },
                            modifier = Modifier.padding(top = innerPadding.calculateTopPadding())
                        )
                    }

                    composable(Routes.CALLS) {
                        val callLogs by viewModel.callLogs.collectAsStateWithLifecycle()
                        val contacts by viewModel.contacts.collectAsStateWithLifecycle()
                        val selectedCallFilter by viewModel.selectedCallFilter.collectAsStateWithLifecycle()
                        val networkStatus by viewModel.networkStatus.collectAsStateWithLifecycle()

                        CallsScreen(
                            callLogs = callLogs,
                            contacts = contacts,
                            selectedFilter = selectedCallFilter,
                            networkStatus = networkStatus,
                            strictOfflineMode = prefs.strictOfflineMode,
                            onFilterSelected = viewModel::selectCallFilter,
                            onStartCall = viewModel::startCall,
                            onClearCallLogs = viewModel::clearCallLogs,
                            modifier = Modifier.padding(top = innerPadding.calculateTopPadding())
                        )
                    }

                    composable(Routes.QUEUE) {
                        val selectedQueueFilter by viewModel.selectedQueueFilter.collectAsStateWithLifecycle()
                        val discoveredPeers by viewModel.discoveredPeers.collectAsStateWithLifecycle()
                        val isServerRunning by viewModel.isServerRunning.collectAsStateWithLifecycle()
                        val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
                        val localIp by viewModel.localIpAddress.collectAsStateWithLifecycle()
                        val transportStatus by viewModel.transportStatus.collectAsStateWithLifecycle()
                        val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

                        QueueScreen(
                            queueItems = queueItems,
                            selectedFilter = selectedQueueFilter,
                            discoveredPeers = discoveredPeers,
                            strictOfflineMode = prefs.strictOfflineMode,
                            isServerRunning = isServerRunning,
                            isScanning = isScanning,
                            localIpAddress = localIp,
                            transportStatus = transportStatus,
                            isBusy = isBusy,
                            onFilterSelected = viewModel::selectQueueFilter,
                            onToggleOfflineMode = viewModel::setStrictOfflineMode,
                            onScanNearby = viewModel::scanNearby,
                            onAddPeer = viewModel::connectDiscoveredPeer,
                            onRetryItem = viewModel::retryQueueItem,
                            onBoostPriority = viewModel::boostQueuePriority,
                            onRetryAll = viewModel::retryAllQueued,
                            onSimulateLocalFlush = viewModel::simulateLocalFlush,
                            onRemoveItem = viewModel::removeQueueItem,
                            onClearCompleted = viewModel::clearCompletedQueue,
                            modifier = Modifier.padding(top = innerPadding.calculateTopPadding())
                        )
                    }

                    composable(Routes.STORAGE) {
                        val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
                        val mediaAssets by viewModel.mediaAssets.collectAsStateWithLifecycle()
                        val storageCategory by viewModel.storageCategory.collectAsStateWithLifecycle()
                        val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

                        StorageScreen(
                            stats = storageStats,
                            mediaAssets = mediaAssets,
                            selectedCategory = storageCategory,
                            defaultPreset = prefs.defaultCompression,
                            maxCacheLimitMb = prefs.maxCacheLimitMb,
                            isBusy = isBusy,
                            onRefresh = viewModel::refreshStorageStats,
                            onCategorySelected = viewModel::selectStorageCategory,
                            onClearCache = viewModel::clearTempCache,
                            onRecompressAll = viewModel::recompressAllPhotos,
                            onDeleteMediaAsset = viewModel::deleteMediaAsset,
                            onDeleteMultipleAssets = viewModel::deleteMultipleMediaAssets,
                            onDeleteOldMedia = viewModel::deleteOldMedia,
                            onDownloadMedia = viewModel::downloadMediaToGallery,
                            modifier = Modifier.padding(top = innerPadding.calculateTopPadding())
                        )
                    }

                    composable(Routes.SETTINGS) {
                        val networkStatus by viewModel.networkStatus.collectAsStateWithLifecycle()
                        val localIp by viewModel.localIpAddress.collectAsStateWithLifecycle()

                        SettingsScreen(
                            prefs = prefs,
                            networkStatus = networkStatus,
                            localIpAddress = localIp,
                            onUpdateProfile = viewModel::updateProfile,
                            onSelectCompression = viewModel::setDefaultCompression,
                            onSelectConnectivityMode = viewModel::setConnectivityMode,
                            onUpdateRelayUrl = viewModel::setRelayServerUrl,
                            onToggleStrictOffline = viewModel::setStrictOfflineMode,
                            onToggleAutoClean = viewModel::setAutoCleanCache,
                            onSetMaxCacheMb = viewModel::setMaxCacheLimitMb,
                            onToggleAutoRetry = viewModel::setAutoRetryQueue,
                            onSelectTheme = viewModel::setThemeMode,
                            onShareWhatsApp = viewModel::shareViaWhatsApp,
                            onShareApk = viewModel::shareAppApkOffline,
                            onDownloadApk = viewModel::downloadApkToDownloads,
                            onShareInvite = viewModel::shareAppInvite,
                            onResetAllData = viewModel::clearAllChatsAndReset,
                            modifier = Modifier.padding(top = innerPadding.calculateTopPadding())
                        )
                    }

                    composable(
                        route = Routes.CHAT_DETAIL,
                        arguments = listOf(navArgument("chatId") { type = NavType.StringType })
                    ) { entry ->
                        val chatId = entry.arguments?.getString("chatId") ?: return@composable
                        val contact by viewModel.observeContact(chatId)
                            .collectAsStateWithLifecycle(initialValue = null)
                        val messages by viewModel.observeMessages(chatId)
                            .collectAsStateWithLifecycle(initialValue = emptyList())
                        val pendingDraft by viewModel.pendingDraft.collectAsStateWithLifecycle()
                        val compressionProgress by viewModel.compressionProgress.collectAsStateWithLifecycle()

                        LaunchedEffect(chatId) { viewModel.onChatOpened(chatId) }

                        ChatDetailScreen(
                            contact = contact,
                            messages = messages,
                            pendingDraft = pendingDraft,
                            compressionProgress = compressionProgress,
                            strictOfflineMode = prefs.strictOfflineMode,
                            onBack = { navController.popBackStack() },
                            onSendText = { text -> viewModel.sendText(chatId, text) },
                            onMediaPicked = viewModel::preparePickedMedia,
                            onDraftPresetSelected = viewModel::updateDraftPreset,
                            onConfirmSendMedia = { caption -> viewModel.confirmSendMedia(chatId, caption) },
                            onDismissDraft = viewModel::dismissDraft,
                            onDeleteMessage = viewModel::deleteMessage,
                            onClearChat = { viewModel.clearChat(chatId) },
                            onUpdatePeerIp = { ip -> viewModel.updatePeerIp(chatId, ip) },
                            onRetryMessageNow = viewModel::retryAllQueued,
                            onDownloadMedia = viewModel::downloadMediaToGallery,
                            onVoiceCall = { viewModel.startCall(chatId, CallType.VOICE) },
                            onVideoCall = { viewModel.startCall(chatId, CallType.VIDEO) }
                        )
                    }
                }
            }
        }

        // Full-screen Voice / Video Call Overlay
        activeCall?.let { session ->
            ActiveCallScreen(
                session = session,
                micLevelFlow = viewModel.callManager.micLevel,
                onToggleMute = viewModel.callManager::toggleMute,
                onToggleSpeaker = viewModel.callManager::toggleSpeaker,
                onToggleVideo = viewModel.callManager::toggleVideo,
                onFlipCamera = viewModel.callManager::flipCamera,
                onStartLocalPreview = viewModel.callManager::startLocalPreviewCall,
                onEndCall = viewModel::endActiveCall
            )
        }

        if (showShareSheet) {
            val localIp by viewModel.localIpAddress.collectAsStateWithLifecycle()
            AppShareSheet(
                displayName = prefs.displayName,
                deviceId = prefs.deviceId,
                localIp = localIp,
                onShareWhatsApp = viewModel::shareViaWhatsApp,
                onShareApk = viewModel::shareAppApkOffline,
                onDownloadApk = viewModel::downloadApkToDownloads,
                onShareInvite = viewModel::shareAppInvite,
                onDismiss = { showShareSheet = false }
            )
        }
    }
}

@Composable
private fun NavTabIcon(
    dest: TopDestination,
    selected: Boolean,
    unreadCount: Int,
    queueCount: Int
) {
    val badgeValue = when (dest.route) {
        Routes.CHATS -> unreadCount
        Routes.QUEUE -> queueCount
        else -> 0
    }
    BadgedBox(
        badge = {
            if (badgeValue > 0) {
                Badge(
                    containerColor = if (dest.route == Routes.QUEUE) MaterialTheme.colorScheme.tertiary
                    else MaterialTheme.colorScheme.primary
                ) {
                    Text(badgeValue.toString())
                }
            }
        }
    ) {
        Icon(
            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
            contentDescription = dest.label
        )
    }
}
