package com.example

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Queue
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Queue
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ComponentId
import com.example.data.model.ThemeMode
import com.example.ui.player.VideoPlayerScreen
import com.example.ui.screens.DownloadScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.QueueScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SetupScreen
import com.example.ui.theme.NicoDlpTheme
import com.example.ui.viewmodel.AppTab
import com.example.ui.viewmodel.NicoDlpViewModel

class MainActivity : ComponentActivity() {
  private val viewModel: NicoDlpViewModel by viewModels()
  private val isInPipModeState = mutableStateOf(false)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      isInPipModeState.value = isInPictureInPictureMode
    }
    handleIncomingIntent(intent)

    setContent {
      val settings by viewModel.settings.collectAsStateWithLifecycle()
      val isDark =
        when (settings.themeMode) {
          ThemeMode.SYSTEM -> isSystemInDarkTheme()
          ThemeMode.LIGHT -> false
          ThemeMode.DARK -> true
        }
      val inPip by isInPipModeState

      DisposableEffect(isDark) {
        enableEdgeToEdge(
          statusBarStyle =
            if (isDark) SystemBarStyle.dark(Color.TRANSPARENT)
            else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
          navigationBarStyle =
            if (isDark) SystemBarStyle.dark(Color.TRANSPARENT)
            else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        onDispose {}
      }

      NicoDlpTheme(darkTheme = isDark, dynamicColor = settings.dynamicColor) {
        NicoDlpApp(viewModel = viewModel, isInPictureInPictureMode = inPip)
      }
    }
  }

  override fun onPictureInPictureModeChanged(
    isInPictureInPictureMode: Boolean,
    newConfig: Configuration,
  ) {
    super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
    isInPipModeState.value = isInPictureInPictureMode
  }

  override fun onUserLeaveHint() {
    super.onUserLeaveHint()
    if (
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) &&
        viewModel.activePlayer.value != null &&
        viewModel.isPlayerActivelyPlaying
    ) {
      val params =
        PictureInPictureParams.Builder()
          .setAspectRatio(Rational(16, 9))
          .build()
      runCatching { enterPictureInPictureMode(params) }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleIncomingIntent(intent)
  }

  private fun handleIncomingIntent(intent: Intent?) {
    if (intent == null) return
    when (intent.action) {
      Intent.ACTION_SEND -> {
        if (intent.type == "text/plain") {
          intent.getStringExtra(Intent.EXTRA_TEXT)?.let { viewModel.handleSharedText(it) }
        }
      }
      else -> {
        when (intent.getStringExtra("open_tab")) {
          "queue" -> viewModel.selectTab(AppTab.QUEUE)
          "settings" -> viewModel.selectTab(AppTab.SETTINGS)
          "history" -> viewModel.selectTab(AppTab.HISTORY)
        }
      }
    }
  }
}

@Composable
private fun NicoDlpApp(viewModel: NicoDlpViewModel, isInPictureInPictureMode: Boolean) {
  // Keep the player branch isolated from task/setup/fetch state so background queue
  // updates do not recompose the video player wrapper while it is open or in PiP.
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val activePlayer by viewModel.activePlayer.collectAsStateWithLifecycle()

  if (activePlayer != null) {
    VideoPlayerScreen(
      request = activePlayer!!,
      renderConfig = settings.commentRenderConfig,
      isInPictureInPictureMode = isInPictureInPictureMode,
      onAttachCommentsJson = viewModel::attachCommentsJsonToActivePlayer,
      onActivePlayingChanged = viewModel::updatePlayerActivelyPlaying,
      onOpenExternal = viewModel::openExternalIntent,
      onMessage = viewModel::emitMessage,
      onClose = viewModel::closePlayer,
    )
    return
  }

  NicoDlpMainContent(
    viewModel = viewModel,
    settings = settings,
  )
}

@Composable
private fun NicoDlpMainContent(
  viewModel: NicoDlpViewModel,
  settings: com.example.data.model.AppSettings,
) {
  val setupState by viewModel.setupState.collectAsStateWithLifecycle()
  val setupLog by viewModel.setupLog.collectAsStateWithLifecycle()
  val fetchState by viewModel.fetchState.collectAsStateWithLifecycle()
  val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
  val allTasks by viewModel.allTasks.collectAsStateWithLifecycle()
  val completedTasks by viewModel.completedTasks.collectAsStateWithLifecycle()
  val templates by viewModel.templates.collectAsStateWithLifecycle()
  val components by viewModel.components.collectAsStateWithLifecycle()
  val availablePlugins by viewModel.availablePlugins.collectAsStateWithLifecycle()
  val isCheckingUpdates by viewModel.isCheckingUpdates.collectAsStateWithLifecycle()
  val certifiVersion by viewModel.certifiVersion.collectAsStateWithLifecycle()
  val appUpdateInfo by viewModel.appUpdateInfo.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  LaunchedEffect(Unit) {
    viewModel.snackbarEvents.collect { msg -> snackbarHostState.showSnackbar(msg) }
  }

  if (!settings.setupCompleted) {
    SetupScreen(
      setupState = setupState,
      setupLog = setupLog,
      initialChannel = settings.updateChannel,
      onStartSetup = { online, ch -> viewModel.runInitialSetup(online, ch) },
    )
    return
  }

  val activeCount = allTasks.count { !it.status.isTerminal }
  val activeTask = allTasks.firstOrNull { !it.status.isTerminal }
  val hasAnyUpdate = appUpdateInfo.updateAvailable || components.values.any { it.updateAvailable }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 840.dp

    if (useRail) {
      Row(modifier = Modifier.fillMaxSize()) {
        NavigationRail(modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
          AppTab.entries.forEach { tab ->
            val selected = currentTab == tab
            NavigationRailItem(
              selected = selected,
              onClick = { viewModel.selectTab(tab) },
              icon = { TabIcon(tab, selected, activeCount, hasAnyUpdate) },
              label = { Text(tab.label) },
              modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
            )
          }
        }
        Scaffold(
          snackbarHost = { SnackbarHost(snackbarHostState) },
          contentWindowInsets = WindowInsets.safeDrawing,
          modifier = Modifier.weight(1f),
        ) { innerPadding ->
          Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            ActiveTabContent(
              currentTab = currentTab,
              viewModel = viewModel,
              settings = settings,
              fetchState = fetchState,
              allTasks = allTasks,
              completedTasks = completedTasks,
              activeTask = activeTask,
              templates = templates,
              components = components,
              availablePlugins = availablePlugins,
              isCheckingUpdates = isCheckingUpdates,
              certifiVersion = certifiVersion,
              appUpdateInfo = appUpdateInfo,
            )
          }
        }
      }
    } else {
      Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
          NavigationBar(windowInsets = WindowInsets.navigationBars) {
            AppTab.entries.forEach { tab ->
              val selected = currentTab == tab
              NavigationBarItem(
                selected = selected,
                onClick = { viewModel.selectTab(tab) },
                icon = { TabIcon(tab, selected, activeCount, hasAnyUpdate) },
                label = { Text(tab.label) },
                modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
              )
            }
          }
        },
      ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
          ActiveTabContent(
            currentTab = currentTab,
            viewModel = viewModel,
            settings = settings,
            fetchState = fetchState,
            allTasks = allTasks,
            completedTasks = completedTasks,
            activeTask = activeTask,
            templates = templates,
            components = components,
            availablePlugins = availablePlugins,
            isCheckingUpdates = isCheckingUpdates,
            certifiVersion = certifiVersion,
            appUpdateInfo = appUpdateInfo,
          )
        }
      }
    }
  }
}

@Composable
private fun TabIcon(tab: AppTab, selected: Boolean, activeCount: Int, hasAnyUpdate: Boolean) {
  val icon =
    when (tab) {
      AppTab.DOWNLOAD -> if (selected) Icons.Rounded.Download else Icons.Outlined.Download
      AppTab.QUEUE -> if (selected) Icons.Rounded.Queue else Icons.Outlined.Queue
      AppTab.HISTORY -> if (selected) Icons.Rounded.Folder else Icons.Outlined.Folder
      AppTab.SETTINGS -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
    }
  BadgedBox(
    badge = {
      if (tab == AppTab.QUEUE && activeCount > 0) {
        Badge { Text(activeCount.toString()) }
      } else if (tab == AppTab.SETTINGS && hasAnyUpdate) {
        Badge()
      }
    }
  ) {
    Icon(icon, contentDescription = tab.label)
  }
}

@Composable
private fun ActiveTabContent(
  currentTab: AppTab,
  viewModel: NicoDlpViewModel,
  settings: com.example.data.model.AppSettings,
  fetchState: com.example.ui.viewmodel.FetchUiState,
  allTasks: List<com.example.data.db.DownloadTaskEntity>,
  completedTasks: List<com.example.data.db.DownloadTaskEntity>,
  activeTask: com.example.data.db.DownloadTaskEntity?,
  templates: List<com.example.data.db.CommandTemplateEntity>,
  components: Map<ComponentId, com.example.data.model.ComponentInfo>,
  availablePlugins: Map<ComponentId, List<com.example.data.model.AvailablePluginOption>>,
  isCheckingUpdates: Boolean,
  certifiVersion: String,
  appUpdateInfo: com.example.data.model.AppUpdateInfo,
) {
  when (currentTab) {
    AppTab.DOWNLOAD ->
      DownloadScreen(
        fetchState = fetchState,
        settings = settings,
        components = components,
        appUpdateInfo = appUpdateInfo,
        templates = templates,
        activeTask = activeTask,
        onUrlChange = viewModel::onUrlInputChange,
        onFetchClick = viewModel::fetchVideoInfoAndShowSheet,
        onDismissSheet = viewModel::dismissOptionsSheet,
        onEnqueue = viewModel::enqueueDownload,
        onUpdateYtDlpNow = viewModel::updateYtDlpNow,
        onSkipYtDlpUpdate = viewModel::skipCurrentYtDlpUpdate,
        onSkipAppUpdate = viewModel::skipCurrentAppUpdate,
        onOpenExternal = viewModel::openExternalIntent,
        onOpenSettings = { viewModel.selectTab(AppTab.SETTINGS) },
        onOpenQueue = { viewModel.selectTab(AppTab.QUEUE) },
      )
    AppTab.QUEUE ->
      QueueScreen(
        tasks = allTasks,
        onCancel = viewModel::cancelTask,
        onRetry = viewModel::retryTask,
        onRemove = { viewModel.removeTask(it, deleteFiles = false) },
        onClearFinished = viewModel::clearFinishedTasks,
        onCopiedMessage = viewModel::emitMessage,
      )
    AppTab.HISTORY ->
      HistoryScreen(
        completedTasks = completedTasks,
        onOpenPlayer = viewModel::openPlayer,
        onOpenExternal = viewModel::openExternalIntent,
        onDelete = viewModel::removeTask,
      )
    AppTab.SETTINGS ->
      SettingsScreen(
        settings = settings,
        components = components,
        appUpdateInfo = appUpdateInfo,
        availablePlugins = availablePlugins,
        isCheckingUpdates = isCheckingUpdates,
        certifiVersion = certifiVersion,
        templates = templates,
        onCheckUpdates = { viewModel.checkAllUpdates(manual = true) },
        onUpdateYtDlp = viewModel::updateYtDlpNow,
        onUpdateCertifi = viewModel::updateCertifiNow,
        onSkipAppUpdate = viewModel::skipCurrentAppUpdate,
        onSetAppUpdateRepo = viewModel::setAppUpdateRepo,
        onRefreshPlugins = viewModel::refreshPlugins,
        onSelectPlugin = viewModel::selectPlugin,
        onSetThemeMode = viewModel::setThemeMode,
        onSetDynamicColor = viewModel::setDynamicColor,
        onSetDefaultOutputMode = viewModel::setDefaultOutputMode,
        onSetDefaultQuality = viewModel::setDefaultQuality,
        onSetSaveCommentsJson = viewModel::setSaveCommentsJson,
        onSetFilenameTemplate = viewModel::setFilenameTemplate,
        onSetAria2c = viewModel::setAria2cSettings,
        onSetUpdateChannel = viewModel::setUpdateChannel,
        onSetUpdateFrequency = viewModel::setUpdateFrequency,
        onSetCheckOnLaunch = viewModel::setCheckOnLaunch,
        onSetWifiOnlyCheck = viewModel::setWifiOnlyCheck,
        onSetUpdateBehavior = viewModel::setUpdateBehavior,
        onSetAllowCustomUrls = viewModel::setAllowCustomUrls,
        onSetCommentRenderConfig = viewModel::setCommentRenderConfig,
        onSaveUserSession = viewModel::saveUserSession,
        onSaveNetscape = viewModel::saveNetscapeCookies,
        onSetCookieEnabled = viewModel::setCookieEnabled,
        onClearCookies = viewModel::clearCookies,
        onSaveTemplate = viewModel::saveTemplate,
        onDeleteTemplate = viewModel::deleteTemplate,
        onOpenExternal = viewModel::openExternalIntent,
      )
  }
}
