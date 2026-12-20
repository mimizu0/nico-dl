package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.NicoDlpApplication
import com.example.data.db.CommandTemplateEntity
import com.example.data.db.DownloadTaskEntity
import com.example.data.model.AppSettings
import com.example.data.model.AppUpdateInfo
import com.example.data.model.AvailablePluginOption
import com.example.data.model.CommentRenderConfig
import com.example.data.model.ComponentId
import com.example.data.model.ComponentInfo
import com.example.data.model.CookieType
import com.example.data.model.FilenameTemplate
import com.example.data.model.OutputMode
import com.example.data.model.QualityPreset
import com.example.data.model.TaskStatus
import com.example.data.model.ThemeMode
import com.example.data.model.UpdateBehavior
import com.example.data.model.UpdateChannel
import com.example.data.model.UpdateFrequency
import com.example.data.model.UrlParser
import com.example.data.model.VideoMetadata
import com.example.download.DownloadEngine
import com.example.download.DownloadService
import com.example.download.MediaStoreExporter
import com.example.engine.UpdateCheckWorker
import com.example.ui.player.PlayerRequest
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
  DOWNLOAD("ダウンロード"),
  QUEUE("キュー"),
  HISTORY("保存済み"),
  SETTINGS("設定"),
}

data class SetupUiState(
  val isRunning: Boolean = false,
  val progress: Float = 0f,
  val stepMessage: String = "必要なコンポーネントを準備します",
  val errorMessage: String? = null,
)

data class FetchUiState(
  val isFetching: Boolean = false,
  val urlInput: String = "",
  val urlError: String? = null,
  val metadata: VideoMetadata? = null,
  val showOptionsSheet: Boolean = false,
)

class NicoDlpViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application as NicoDlpApplication
  private val repository = app.repository
  private val settingsStore = app.settingsStore
  private val engineManager = app.engineManager
  private val downloadEngine =
    DownloadEngine(application, settingsStore, engineManager::getPluginBinaryPath)

  val settings: StateFlow<AppSettings> =
    settingsStore.settings.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = AppSettings(),
    )

  val allTasks: StateFlow<List<DownloadTaskEntity>> =
    repository.allTasks.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptyList(),
    )

  val completedTasks: StateFlow<List<DownloadTaskEntity>> =
    repository.completedTasks.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptyList(),
    )

  val templates: StateFlow<List<CommandTemplateEntity>> =
    repository.templates.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptyList(),
    )

  val components: StateFlow<Map<ComponentId, ComponentInfo>> = engineManager.components
  val availablePlugins: StateFlow<Map<ComponentId, List<AvailablePluginOption>>> =
    engineManager.availablePlugins
  val isCheckingUpdates: StateFlow<Boolean> = engineManager.isCheckingUpdates
  val certifiVersion: StateFlow<String> = engineManager.certifiVersion
  val appUpdateInfo: StateFlow<AppUpdateInfo> = engineManager.appUpdateInfo
  val setupLog: StateFlow<String> = engineManager.setupLog

  private val _currentTab = MutableStateFlow(AppTab.DOWNLOAD)
  val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

  private val _setupState = MutableStateFlow(SetupUiState())
  val setupState: StateFlow<SetupUiState> = _setupState.asStateFlow()

  private val _fetchState = MutableStateFlow(FetchUiState())
  val fetchState: StateFlow<FetchUiState> = _fetchState.asStateFlow()

  private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
  val snackbarEvents = _snackbarEvents.asSharedFlow()

  private val _activePlayer = MutableStateFlow<PlayerRequest?>(null)
  val activePlayer: StateFlow<PlayerRequest?> = _activePlayer.asStateFlow()

  @Volatile var isPlayerActivelyPlaying: Boolean = false
    private set

  fun openPlayer(request: PlayerRequest) {
    _activePlayer.value = request
  }

  fun closePlayer() {
    isPlayerActivelyPlaying = false
    _activePlayer.value = null
  }

  fun attachCommentsJsonToActivePlayer(uriString: String) {
    _activePlayer.value = _activePlayer.value?.copy(commentsJsonUri = uriString)
  }

  fun updatePlayerActivelyPlaying(playing: Boolean) {
    isPlayerActivelyPlaying = playing
  }

  fun selectTab(tab: AppTab) {
    _currentTab.value = tab
  }

  fun onUrlInputChange(value: String) {
    _fetchState.value = _fetchState.value.copy(urlInput = value, urlError = null)
  }

  fun handleSharedText(sharedText: String) {
    val parsed = UrlParser.parse(sharedText, allowOtherSites = settings.value.allowCustomUrls)
    if (parsed != null) {
      _fetchState.value = _fetchState.value.copy(urlInput = parsed.normalizedUrl, urlError = null)
      _currentTab.value = AppTab.DOWNLOAD
      emitMessage("共有された URL を入力しました")
    } else if (sharedText.isNotBlank()) {
      _fetchState.value = _fetchState.value.copy(urlInput = sharedText.trim())
      _currentTab.value = AppTab.DOWNLOAD
    }
  }

  fun runInitialSetup(installLatestYtDlp: Boolean, channel: UpdateChannel) {
    if (_setupState.value.isRunning) return
    viewModelScope.launch {
      settingsStore.updateUpdateChannel(channel)
      _setupState.value =
        SetupUiState(isRunning = true, progress = 0.05f, stepMessage = "準備を開始しています…")

      val res =
        engineManager.initializeRuntime(
          installLatestYtDlp = installLatestYtDlp,
          channel = channel,
        ) { msg, pct ->
          _setupState.value =
            _setupState.value.copy(isRunning = true, stepMessage = msg, progress = pct)
        }

      if (res.isSuccess) {
        settingsStore.markSetupCompleted(true)
        val cur = settingsStore.getCurrentSettings()
        UpdateCheckWorker.schedule(app, cur.updateFrequency, cur.wifiOnlyUpdateCheck, updateExisting = true)
        _setupState.value =
          SetupUiState(isRunning = false, progress = 1f, stepMessage = "セットアップが完了しました")
        emitMessage("コンポーネントの準備が完了しました")
      } else {
        _setupState.value =
          SetupUiState(
            isRunning = false,
            progress = 0f,
            stepMessage = "セットアップに失敗しました",
            errorMessage = res.exceptionOrNull()?.message ?: "不明なエラー",
          )
      }
    }
  }

  fun fetchVideoInfoAndShowSheet() {
    val raw = _fetchState.value.urlInput
    val curSettings = settings.value
    val parsed = UrlParser.parse(raw, allowOtherSites = curSettings.allowCustomUrls)
    if (parsed == null) {
      _fetchState.value =
        _fetchState.value.copy(
          urlError =
            if (curSettings.allowCustomUrls) "有効な HTTPS URL または動画 ID を入力してください。"
            else "有効なニコニコ動画の URL または動画 ID（sm / so / nm）を入力してください。"
        )
      return
    }
    viewModelScope.launch {
      _fetchState.value = _fetchState.value.copy(isFetching = true, urlError = null)
      engineManager.initializeRuntime(installLatestYtDlp = false, channel = curSettings.updateChannel)
      val res = downloadEngine.fetchMetadata(parsed.normalizedUrl, curSettings.allowCustomUrls)
      if (res.isSuccess) {
        _fetchState.value =
          _fetchState.value.copy(
            isFetching = false,
            urlInput = parsed.normalizedUrl,
            metadata = res.getOrNull(),
            showOptionsSheet = true,
          )
      } else {
        _fetchState.value =
          _fetchState.value.copy(
            isFetching = false,
            urlError = res.exceptionOrNull()?.message ?: "動画情報を取得できませんでした",
          )
      }
    }
  }

  fun dismissOptionsSheet() {
    _fetchState.value = _fetchState.value.copy(showOptionsSheet = false)
  }

  fun enqueueDownload(
    outputMode: OutputMode,
    qualityPreset: QualityPreset,
    useAria2c: Boolean,
    saveCommentsJson: Boolean,
    template: CommandTemplateEntity?,
  ) {
    val curSettings = settings.value
    val meta = _fetchState.value.metadata
    val parsed = UrlParser.parse(_fetchState.value.urlInput, allowOtherSites = curSettings.allowCustomUrls)
    val targetUrl = meta?.url ?: parsed?.normalizedUrl
    val targetId = meta?.videoId ?: parsed?.videoId
    if (targetUrl == null || targetId == null) {
      _fetchState.value =
        _fetchState.value.copy(urlError = "有効なニコニコ動画の URL または動画 ID を入力してください。")
      return
    }

    viewModelScope.launch {
      val task =
        DownloadTaskEntity(
          videoId = targetId,
          url = targetUrl,
          title = meta?.title ?: targetId,
          uploader = meta?.uploader.orEmpty(),
          thumbnailUrl = meta?.thumbnailUrl.orEmpty(),
          durationSec = meta?.durationSec ?: 0L,
          outputMode = outputMode,
          qualityPreset = qualityPreset,
          useAria2c = useAria2c,
          saveCommentsJson = saveCommentsJson,
          templateArgs = template?.args.orEmpty(),
          templateName = template?.name.orEmpty(),
          renderConfigJson = curSettings.commentRenderConfig.toJsonString(),
          status = TaskStatus.QUEUED,
          phaseMessage = "待機中",
          commentCount = meta?.commentCount ?: 0,
          isGuestMode = !curSettings.cookieEnabled,
        )
      repository.enqueueTask(task)
      DownloadService.startQueue(app)
      _fetchState.value =
        _fetchState.value.copy(showOptionsSheet = false, metadata = null, urlInput = "")
      _currentTab.value = AppTab.QUEUE
      emitMessage("「${task.title}」をキューに追加しました")
    }
  }

  fun cancelTask(taskId: Long) {
    DownloadService.cancelTask(app, taskId)
    emitMessage("キャンセルを要求しました")
  }

  fun retryTask(task: DownloadTaskEntity) {
    viewModelScope.launch {
      repository.updateTask(
        task.copy(
          status = TaskStatus.QUEUED,
          progressPercent = 0,
          speedText = "",
          etaText = "",
          phaseMessage = "再試行待機中",
          errorMessage = null,
        )
      )
      DownloadService.startQueue(app)
      emitMessage("再試行をキューに追加しました")
    }
  }

  fun removeTask(task: DownloadTaskEntity, deleteFiles: Boolean) {
    viewModelScope.launch {
      if (deleteFiles) {
        MediaStoreExporter.deleteExportedFile(app, task.outputContentUri)
        MediaStoreExporter.deleteExportedFile(app, task.commentsJsonUri)
      }
      repository.deleteTaskById(task.id)
      emitMessage(if (deleteFiles) "ファイルと履歴を削除しました" else "履歴から削除しました")
    }
  }

  fun clearFinishedTasks() {
    viewModelScope.launch {
      repository.clearFinishedTasks()
      emitMessage("完了・失敗・キャンセル済みの履歴を整理しました")
    }
  }

  // --- Component Updates & Plugins ---
  fun checkAllUpdates(manual: Boolean = true) {
    viewModelScope.launch {
      val channel = settings.value.updateChannel
      val res = engineManager.checkForUpdates(channel = channel, notifyUser = !manual)
      if (manual) {
        res.onSuccess { summary ->
          val parts = buildList {
            if (summary.appHasUpdate) add("アプリ v${summary.appLatest}")
            if (summary.ytDlpHasUpdate) add("yt-dlp ${summary.ytDlpLatest}")
            if (summary.runtimeHasUpdate) add("ランタイム ${summary.runtimeLatest}")
          }
          val msg =
            if (parts.isNotEmpty()) "${parts.joinToString(" / ")} の更新があります"
            else "アプリとすべてのコンポーネントは最新です"
          emitMessage(msg)
        }.onFailure {
          emitMessage("更新確認に失敗しました: ${it.message ?: "ネットワークエラー"}")
        }
      }
    }
  }

  fun skipCurrentAppUpdate() {
    val latest = appUpdateInfo.value.latestVersion ?: return
    viewModelScope.launch {
      settingsStore.updateSkippedAppVersion(latest)
      com.example.engine.NotificationHelper.cancelAppUpdateNotification(app)
      engineManager.checkAppUpdateOnly(notifyUser = false)
      emitMessage("nico-dl v$latest の通知をスキップしました")
    }
  }

  fun setAppUpdateRepo(repo: String) {
    viewModelScope.launch {
      settingsStore.updateAppUpdateRepo(repo)
      engineManager.checkAppUpdateOnly(notifyUser = false)
      emitMessage(
        if (repo.isBlank()) "更新元リポジトリを既定値に戻しました"
        else "更新元リポジトリを $repo に設定しました"
      )
    }
  }

  fun updateYtDlpNow() {
    viewModelScope.launch {
      val channel = settings.value.updateChannel
      emitMessage("yt-dlp（${channel.label}）を更新中…")
      val res = engineManager.updateYtDlp(channel)
      res.onSuccess { emitMessage(it) }
        .onFailure { emitMessage("更新失敗: ${it.message ?: "エラー"}") }
    }
  }

  fun updateCertifiNow() {
    viewModelScope.launch {
      val res = engineManager.updateCertifiBundle()
      res.onSuccess { emitMessage(it) }
        .onFailure { emitMessage("CA 証明書更新失敗: ${it.message ?: "エラー"}") }
    }
  }

  fun skipCurrentYtDlpUpdate() {
    val latest = components.value[ComponentId.YTDLP]?.latestVersion ?: return
    viewModelScope.launch {
      settingsStore.updateSkippedVersion(latest)
      engineManager.checkForUpdates(settings.value.updateChannel, notifyUser = false)
      emitMessage("yt-dlp $latest の通知をスキップしました")
    }
  }

  fun refreshPlugins() {
    viewModelScope.launch {
      engineManager.refreshPluginDiscovery()
      emitMessage("プラグイン一覧を再スキャンしました")
    }
  }

  fun selectPlugin(componentId: ComponentId, packageNameOrBundled: String) {
    viewModelScope.launch {
      engineManager.selectPluginSource(componentId, packageNameOrBundled)
      emitMessage("${componentId.displayName} のソースを変更しました")
    }
  }

  // --- Settings Updates ---
  fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsStore.updateThemeMode(mode) }

  fun setDynamicColor(enabled: Boolean) =
    viewModelScope.launch { settingsStore.updateDynamicColor(enabled) }

  fun setDefaultOutputMode(mode: OutputMode) =
    viewModelScope.launch { settingsStore.updateDefaultOutputMode(mode) }

  fun setDefaultQuality(preset: QualityPreset) =
    viewModelScope.launch { settingsStore.updateDefaultQuality(preset) }

  fun setSaveCommentsJson(enabled: Boolean) =
    viewModelScope.launch { settingsStore.updateSaveCommentsJson(enabled) }

  fun setFilenameTemplate(template: FilenameTemplate) =
    viewModelScope.launch { settingsStore.updateFilenameTemplate(template) }

  fun setAria2cSettings(enabled: Boolean, connections: Int, split: Int) =
    viewModelScope.launch { settingsStore.updateAria2cSettings(enabled, connections, split) }

  fun setUpdateChannel(channel: UpdateChannel) =
    viewModelScope.launch {
      settingsStore.updateUpdateChannel(channel)
      engineManager.checkForUpdates(channel, notifyUser = false)
    }

  fun setUpdateFrequency(frequency: UpdateFrequency) =
    viewModelScope.launch {
      settingsStore.updateUpdateFrequency(frequency)
      UpdateCheckWorker.schedule(app, frequency, settings.value.wifiOnlyUpdateCheck, updateExisting = true)
    }

  fun setCheckOnLaunch(enabled: Boolean) =
    viewModelScope.launch { settingsStore.updateCheckOnLaunch(enabled) }

  fun setWifiOnlyCheck(enabled: Boolean) =
    viewModelScope.launch {
      settingsStore.updateWifiOnlyCheck(enabled)
      UpdateCheckWorker.schedule(app, settings.value.updateFrequency, enabled, updateExisting = true)
    }

  fun setUpdateBehavior(behavior: UpdateBehavior) =
    viewModelScope.launch { settingsStore.updateUpdateBehavior(behavior) }

  fun setAllowCustomUrls(allow: Boolean) =
    viewModelScope.launch { settingsStore.updateAllowCustomUrls(allow) }

  fun setCommentRenderConfig(config: CommentRenderConfig) =
    viewModelScope.launch { settingsStore.updateCommentRenderConfig(config) }

  // --- Cookies ---
  fun saveUserSession(value: String) =
    viewModelScope.launch {
      if (value.isBlank()) return@launch
      settingsStore.saveUserSessionCookie(value)
      emitMessage("user_session を暗号化して保存しました")
    }

  fun saveNetscapeCookies(raw: String, type: CookieType = CookieType.NETSCAPE_FILE) =
    viewModelScope.launch {
      if (raw.isBlank()) return@launch
      settingsStore.saveNetscapeCookies(raw, type)
      emitMessage("cookies.txt を暗号化して保存しました")
    }

  fun setCookieEnabled(enabled: Boolean) =
    viewModelScope.launch { settingsStore.setCookieEnabled(enabled) }

  fun clearCookies() =
    viewModelScope.launch {
      settingsStore.clearCookies()
      emitMessage("Cookie を削除しました（ゲストモード）")
    }

  // --- Command Templates ---
  fun saveTemplate(name: String, args: String, existingId: Long = 0L) =
    viewModelScope.launch {
      if (name.isBlank()) return@launch
      repository.saveTemplate(name, args, existingId)
      emitMessage("テンプレート「$name」を保存しました")
    }

  fun deleteTemplate(id: Long) =
    viewModelScope.launch {
      repository.deleteTemplate(id)
      emitMessage("テンプレートを削除しました")
    }

  fun openExternalIntent(intent: Intent) {
    runCatching {
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      app.startActivity(intent)
    }.onFailure {
      emitMessage("対応するアプリが見つかりませんでした")
    }
  }

  fun emitMessage(message: String) {
    _snackbarEvents.tryEmit(message)
  }
}
