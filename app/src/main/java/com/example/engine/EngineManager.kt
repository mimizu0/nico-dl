package com.example.engine

import android.content.Context
import com.example.BuildConfig
import com.example.data.model.AppUpdateInfo
import com.example.data.model.AvailablePluginOption
import com.example.data.model.ComponentId
import com.example.data.model.ComponentInfo
import com.example.data.model.ComponentSource
import com.example.data.model.UpdateChannel
import com.example.data.prefs.SettingsStore
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class EngineManager(
  private val context: Context,
  private val settingsStore: SettingsStore,
  private val httpClient: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .writeTimeout(15, TimeUnit.SECONDS)
      .followRedirects(true)
      .retryOnConnectionFailure(true)
      .build(),
) {
  companion object {
    const val BUNDLED_YTDL_ANDROID_VERSION = "0.18.1"
    const val YTDLP_STABLE_API = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
    const val YTDLP_NIGHTLY_API =
      "https://api.github.com/repos/yt-dlp/yt-dlp-nightly-builds/releases/latest"
    const val YTDLP_MASTER_API =
      "https://api.github.com/repos/yt-dlp/yt-dlp-master-builds/releases/latest"
    const val RUNTIME_MAVEN_METADATA_URL =
      "https://repo1.maven.org/maven2/io/github/junkfood02/youtubedl-android/library/maven-metadata.xml"
    const val RUNTIME_MAVEN_PAGE_URL =
      "https://central.sonatype.com/artifact/io.github.junkfood02.youtubedl-android/library"
    private val MAVEN_RELEASE_REGEX = Regex("<release>([^<]+)</release>")
    private val REPO_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    private val VERSION_NUMBER_REGEX = Regex("[0-9]+")
  }

  val pluginLoader = ComponentPluginLoader(context)
  private val initMutex = Mutex()
  @Volatile private var runtimeInitialized = false
  @Volatile private var runtimeRefreshCompleted = false
  @Volatile private var cachedInstalledYtDlpVersion: String? = null

  private val _isInitialized = MutableStateFlow(false)
  val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

  private val _setupLog = MutableStateFlow("")
  val setupLog: StateFlow<String> = _setupLog.asStateFlow()

  private val _components =
    MutableStateFlow(
      mapOf(
        ComponentId.YTDLP to
          ComponentInfo(
            id = ComponentId.YTDLP,
            installedVersion = "未準備",
            source = ComponentSource.BUNDLED,
            canDirectUpdate = true,
          ),
        ComponentId.PYTHON to
          ComponentInfo(
            id = ComponentId.PYTHON,
            installedVersion = "3.x（$BUNDLED_YTDL_ANDROID_VERSION 同梱）",
            source = ComponentSource.BUNDLED,
            canDirectUpdate = false,
          ),
        ComponentId.FFMPEG to
          ComponentInfo(
            id = ComponentId.FFMPEG,
            installedVersion = "同梱（$BUNDLED_YTDL_ANDROID_VERSION）",
            source = ComponentSource.BUNDLED,
            canDirectUpdate = false,
          ),
        ComponentId.ARIA2C to
          ComponentInfo(
            id = ComponentId.ARIA2C,
            installedVersion = "同梱（$BUNDLED_YTDL_ANDROID_VERSION）",
            source = ComponentSource.BUNDLED,
            canDirectUpdate = false,
          ),
      )
    )
  val components: StateFlow<Map<ComponentId, ComponentInfo>> = _components.asStateFlow()

  private val _availablePlugins =
    MutableStateFlow<Map<ComponentId, List<AvailablePluginOption>>>(emptyMap())
  val availablePlugins: StateFlow<Map<ComponentId, List<AvailablePluginOption>>> =
    _availablePlugins.asStateFlow()

  private val _isCheckingUpdates = MutableStateFlow(false)
  val isCheckingUpdates: StateFlow<Boolean> = _isCheckingUpdates.asStateFlow()

  private val _certifiVersion = MutableStateFlow("同梱 / 標準")
  val certifiVersion: StateFlow<String> = _certifiVersion.asStateFlow()

  private val _appUpdateInfo =
    MutableStateFlow(
      AppUpdateInfo(
        installedVersion = BuildConfig.VERSION_NAME,
        installedVersionCode = BuildConfig.VERSION_CODE,
        repo = BuildConfig.GITHUB_REPO,
      )
    )
  val appUpdateInfo: StateFlow<AppUpdateInfo> = _appUpdateInfo.asStateFlow()

  suspend fun initializeRuntime(
    installLatestYtDlp: Boolean = false,
    channel: UpdateChannel = UpdateChannel.STABLE,
    onStepProgress: (String, Float) -> Unit = { _, _ -> },
  ): Result<Unit> =
    withContext(Dispatchers.IO) {
      // Hot path: called before every queued download. Skip all discovery/IO once ready.
      if (runtimeRefreshCompleted && !installLatestYtDlp) return@withContext Result.success(Unit)
      initMutex.withLock {
        if (runtimeRefreshCompleted && !installLatestYtDlp) return@withLock Result.success(Unit)
        try {
          if (!runtimeInitialized) {
            onStepProgress("Python / yt-dlp ランタイムを展開中…", 0.2f)
            appendLog("Initializing YoutubeDL (Python) runtime...")
            YoutubeDL.getInstance().init(context)

            onStepProgress("FFmpeg バイナリを展開中…", 0.45f)
            appendLog("Initializing FFmpeg...")
            FFmpeg.getInstance().init(context)

            onStepProgress("aria2c 並列ダウンローダを展開中…", 0.65f)
            appendLog("Initializing aria2c...")
            Aria2c.getInstance().init(context)

            runtimeInitialized = true
            _isInitialized.value = true
          }

          onStepProgress("プラグインを検出中…", 0.78f)
          refreshPluginDiscovery()

          val installedYtDlp = readInstalledYtDlpVersion()
          updateComponent(ComponentId.YTDLP) {
            it.copy(
              installedVersion = installedYtDlp.ifBlank { "同梱版" },
              source =
                if (installedYtDlp.isNotBlank() && isYtDlpUpdatedMarkerPresent()) {
                  ComponentSource.DIRECT_UPDATE
                } else {
                  ComponentSource.BUNDLED
                },
            )
          }

          if (installLatestYtDlp) {
            onStepProgress("最新の yt-dlp（${channel.label}）を確認・取得中…", 0.9f)
            val updateRes = updateYtDlp(channel)
            if (updateRes.isFailure) {
              appendLog("Online yt-dlp update skipped: ${updateRes.exceptionOrNull()?.message}")
            }
          }

          refreshComponentMetadataFromCache()
          runtimeRefreshCompleted = true
          onStepProgress("セットアップ完了", 1.0f)
          Result.success(Unit)
        } catch (e: Throwable) {
          val detail = buildString {
            append(e::class.java.simpleName)
            if (!e.message.isNullOrBlank()) append(": ").append(e.message)
            var c = e.cause
            var depth = 0
            while (c != null && depth < 3) {
              append(" <- ").append(c::class.java.simpleName)
              if (!c.message.isNullOrBlank()) append(": ").append(c.message)
              c = c.cause
              depth++
            }
          }
          appendLog("Init failed: $detail")
          updateComponent(ComponentId.YTDLP) { it.copy(lastError = detail) }
          Result.failure(IllegalStateException(detail, e))
        }
      }
    }

  suspend fun refreshPluginDiscovery() =
    withContext(Dispatchers.IO) {
      val settings = settingsStore.getCurrentSettings()
      val discovered =
        mapOf(
          ComponentId.PYTHON to pluginLoader.discoverPlugins(ComponentId.PYTHON),
          ComponentId.FFMPEG to pluginLoader.discoverPlugins(ComponentId.FFMPEG),
          ComponentId.ARIA2C to pluginLoader.discoverPlugins(ComponentId.ARIA2C),
        )
      _availablePlugins.value = discovered

      applyPluginInfo(
        ComponentId.PYTHON,
        settings.preferredPythonPlugin,
        fallbackLabel = "3.x",
        fallbackUrl = RUNTIME_MAVEN_PAGE_URL,
        discovered = discovered[ComponentId.PYTHON].orEmpty(),
      )
      applyPluginInfo(
        ComponentId.FFMPEG,
        settings.preferredFfmpegPlugin,
        fallbackLabel = "同梱",
        fallbackUrl = null,
        discovered = discovered[ComponentId.FFMPEG].orEmpty(),
      )
      applyPluginInfo(
        ComponentId.ARIA2C,
        settings.preferredAria2cPlugin,
        fallbackLabel = "同梱",
        fallbackUrl = null,
        discovered = discovered[ComponentId.ARIA2C].orEmpty(),
      )
    }

  private fun applyPluginInfo(
    id: ComponentId,
    preferredPkg: String,
    fallbackLabel: String,
    fallbackUrl: String?,
    discovered: List<AvailablePluginOption>,
  ) {
    val selected = pluginLoader.resolveSelectedPlugin(id, preferredPkg, discovered)
    updateComponent(id) { current ->
      if (selected != null && preferredPkg != "__bundled__") {
        current.copy(
          installedVersion = "${selected.versionName}（${selected.label}）",
          source = ComponentSource.PLUGIN_APK,
          pluginPackageName = selected.packageName,
          pluginNativeLibDir = selected.nativeLibDir,
          updateUrl = fallbackUrl,
        )
      } else {
        current.copy(
          installedVersion = "$fallbackLabel（$BUNDLED_YTDL_ANDROID_VERSION 同梱）",
          source = ComponentSource.BUNDLED,
          pluginPackageName = null,
          pluginNativeLibDir = null,
          updateUrl = fallbackUrl,
        )
      }
    }
  }

  fun getPluginBinaryPath(componentId: ComponentId): String? {
    val binaryNames =
      when (componentId) {
        ComponentId.FFMPEG -> listOf("libffmpeg.so")
        ComponentId.ARIA2C -> listOf("libaria2c.so")
        ComponentId.PYTHON -> listOf("libpython.so", "libpython3.so")
        ComponentId.YTDLP -> return null
      }
    val dir = _components.value[componentId]?.pluginNativeLibDir ?: return null
    return binaryNames
      .map { File(dir, it) }
      .firstOrNull { it.exists() }
      ?.absolutePath
  }

  suspend fun selectPluginSource(componentId: ComponentId, packageNameOrBundled: String) {
    when (componentId) {
      ComponentId.PYTHON -> settingsStore.updatePreferredPlugins(pythonPkg = packageNameOrBundled)
      ComponentId.FFMPEG -> settingsStore.updatePreferredPlugins(ffmpegPkg = packageNameOrBundled)
      ComponentId.ARIA2C -> settingsStore.updatePreferredPlugins(aria2cPkg = packageNameOrBundled)
      ComponentId.YTDLP -> Unit
    }
    refreshPluginDiscovery()
  }

  private suspend fun refreshComponentMetadataFromCache() {
    val (cachedCurrent, cachedLatestYtDlp, cachedLatestRuntime) = settingsStore.getCachedVersions()
    val effectiveCurrent = readInstalledYtDlpVersion().ifBlank { cachedCurrent }
    if (effectiveCurrent.isNotBlank()) {
      updateComponent(ComponentId.YTDLP) {
        it.copy(
          installedVersion = effectiveCurrent,
          latestVersion = cachedLatestYtDlp.ifBlank { null },
          updateAvailable =
            cachedLatestYtDlp.isNotBlank() && isNewerVersion(cachedLatestYtDlp, effectiveCurrent),
        )
      }
    }
    if (cachedLatestRuntime.isNotBlank()) {
      val hasRuntimeUpdate = isNewerVersion(cachedLatestRuntime, BUNDLED_YTDL_ANDROID_VERSION)
      updateComponent(ComponentId.PYTHON) {
        it.copy(latestVersion = cachedLatestRuntime, updateAvailable = hasRuntimeUpdate)
      }
    }

    val settings = settingsStore.getCurrentSettings()
    val effectiveRepo = resolveAppRepo(settings.appUpdateRepo)
    val cachedApp = settingsStore.getCachedAppUpdate()
    val hasAppUpdate =
      cachedApp.latestVersion.isNotBlank() &&
        isNewerVersion(cachedApp.latestVersion, BuildConfig.VERSION_NAME) &&
        cachedApp.latestVersion != settings.skippedAppVersion
    _appUpdateInfo.value =
      AppUpdateInfo(
        installedVersion = BuildConfig.VERSION_NAME,
        installedVersionCode = BuildConfig.VERSION_CODE,
        repo = effectiveRepo,
        latestVersion = cachedApp.latestVersion.ifBlank { null },
        releaseNotes = cachedApp.notes,
        releaseUrl = cachedApp.releaseUrl.ifBlank { null },
        apkDownloadUrl = cachedApp.apkUrl.ifBlank { null },
        apkFileName = cachedApp.apkName.ifBlank { null },
        updateAvailable = hasAppUpdate,
      )
  }

  private fun resolveAppRepo(configuredRepo: String): String {
    val clean = configuredRepo.trim()
    if (REPO_REGEX.matches(clean)) return clean
    val builtIn = BuildConfig.GITHUB_REPO.trim()
    return if (REPO_REGEX.matches(builtIn)) builtIn else ""
  }

  fun readInstalledYtDlpVersion(): String {
    if (!runtimeInitialized) return ""
    cachedInstalledYtDlpVersion?.let { return it }
    val version = runCatching { YoutubeDL.getInstance().version(context) ?: "" }.getOrDefault("")
    if (version.isNotBlank()) cachedInstalledYtDlpVersion = version
    return version
  }

  private fun isYtDlpUpdatedMarkerPresent(): Boolean {
    val dir = File(context.noBackupFilesDir, "youtubedl-android")
    return File(dir, "yt-dlp").exists() || File(context.filesDir, "yt-dlp_updated.marker").exists()
  }

  suspend fun updateYtDlp(channel: UpdateChannel): Result<String> =
    withContext(Dispatchers.IO) {
      if (!runtimeInitialized) {
        val initRes = initializeRuntime(installLatestYtDlp = false, channel = channel)
        if (initRes.isFailure) {
          return@withContext Result.failure(
            initRes.exceptionOrNull() ?: IllegalStateException("ランタイム初期化に失敗しました")
          )
        }
      }
      updateComponent(ComponentId.YTDLP) { it.copy(isBusy = true, lastError = null) }
      try {
        val ytChannel =
          when (channel) {
            UpdateChannel.STABLE -> YoutubeDL.UpdateChannel._STABLE
            UpdateChannel.NIGHTLY -> YoutubeDL.UpdateChannel._NIGHTLY
            UpdateChannel.MASTER -> YoutubeDL.UpdateChannel._MASTER
          }
        val status = YoutubeDL.getInstance().updateYoutubeDL(context, ytChannel)
        cachedInstalledYtDlpVersion = null
        val versionAfter = readInstalledYtDlpVersion().ifBlank { "更新済み" }
        File(context.filesDir, "yt-dlp_updated.marker").writeText(versionAfter)
        settingsStore.saveUpdateMetadata(
          lastCheckMs = System.currentTimeMillis(),
          currentYtDlp = versionAfter,
          latestYtDlp = versionAfter,
        )
        settingsStore.updateSkippedVersion("")
        NotificationHelper.cancelUpdateNotification(context)

        updateComponent(ComponentId.YTDLP) {
          it.copy(
            installedVersion = versionAfter,
            latestVersion = versionAfter,
            source = ComponentSource.DIRECT_UPDATE,
            updateAvailable = false,
            isBusy = false,
            lastError = null,
          )
        }
        val msg =
          when (status) {
            YoutubeDL.UpdateStatus.DONE -> "yt-dlp を $versionAfter に更新しました"
            YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "yt-dlp は最新（$versionAfter）です"
            null -> "yt-dlp を確認しました（$versionAfter）"
          }
        appendLog(msg)
        Result.success(msg)
      } catch (e: Throwable) {
        val msg = e.message ?: "yt-dlp の更新に失敗しました"
        appendLog("yt-dlp update error: $msg")
        updateComponent(ComponentId.YTDLP) { it.copy(isBusy = false, lastError = msg) }
        Result.failure(e)
      }
    }

  /**
   * Pure-Python module standalone update example (CA bundle certifi.pem into writable app storage),
   * proving pure Python dependencies can be refreshed individually on Android 10+.
   */
  suspend fun updateCertifiBundle(): Result<String> =
    withContext(Dispatchers.IO) {
      try {
        val req =
          Request.Builder().url("https://curl.se/ca/cacert.pem").header("User-Agent", "nico-dl/1.0").build()
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) error("HTTP ${resp.code}")
          val body = resp.body?.string() ?: error("Empty response")
          val targetDir = File(context.filesDir, "python_extras").apply { mkdirs() }
          val pem = File(targetDir, "cacert.pem")
          pem.writeText(body, Charsets.UTF_8)
          val dateStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.JAPAN).format(java.util.Date())
          _certifiVersion.value = "個別更新 ($dateStr)"
          appendLog("Updated CA bundle (certifi) to $dateStr")
          Result.success("CA 証明書（certifi）を更新しました（$dateStr）")
        }
      } catch (e: Throwable) {
        Result.failure(e)
      }
    }

  data class UpdateCheckSummary(
    val ytDlpCurrent: String,
    val ytDlpLatest: String?,
    val ytDlpHasUpdate: Boolean,
    val runtimeLatest: String?,
    val runtimeHasUpdate: Boolean,
    val appLatest: String? = null,
    val appHasUpdate: Boolean = false,
  )

  suspend fun checkForUpdates(
    channel: UpdateChannel,
    notifyUser: Boolean = false,
  ): Result<UpdateCheckSummary> =
    withContext(Dispatchers.IO) {
      _isCheckingUpdates.value = true
      try {
        val settings = settingsStore.getCurrentSettings()
        val ytUrl =
          when (channel) {
            UpdateChannel.STABLE -> YTDLP_STABLE_API
            UpdateChannel.NIGHTLY -> YTDLP_NIGHTLY_API
            UpdateChannel.MASTER -> YTDLP_MASTER_API
          }

        coroutineScope {
          // Fetch all three update sources concurrently; an individual failure is isolated.
          val ytDeferred =
            async { runCatching { fetchLatestRelease(ytUrl) }.getOrElse { null to null } }
          val runtimeDeferred =
            async {
              runCatching {
                  fetchLatestMavenRelease(RUNTIME_MAVEN_METADATA_URL, RUNTIME_MAVEN_PAGE_URL)
                }
                .getOrElse { null to RUNTIME_MAVEN_PAGE_URL }
            }
          val appDeferred = async { checkAppUpdateInternal(settings, notifyUser) }

          val (ytLatest, ytHtmlUrl) = ytDeferred.await()
          val (runtimeLatest, runtimeHtmlUrl) = runtimeDeferred.await()

          val currentYtDlp =
            readInstalledYtDlpVersion().ifBlank { settingsStore.getCachedVersions().first }
          val ytHasUpdate =
            ytLatest != null &&
              (currentYtDlp.isBlank() || isNewerVersion(ytLatest, currentYtDlp)) &&
              ytLatest != settings.skippedYtDlpVersion

          val runtimeHasUpdate =
            runtimeLatest != null && isNewerVersion(runtimeLatest, BUNDLED_YTDL_ANDROID_VERSION)

          updateComponent(ComponentId.YTDLP) {
            it.copy(
              installedVersion = currentYtDlp.ifBlank { it.installedVersion },
              latestVersion = ytLatest,
              updateAvailable = ytHasUpdate,
              updateUrl = ytHtmlUrl,
              lastError = null,
            )
          }

          updateComponent(ComponentId.PYTHON) {
            it.copy(
              latestVersion = runtimeLatest,
              updateAvailable = runtimeHasUpdate,
              updateUrl = runtimeHtmlUrl,
              lastError = null,
            )
          }

          val appResult = appDeferred.await()

          settingsStore.saveUpdateMetadata(
            lastCheckMs = System.currentTimeMillis(),
            currentYtDlp = currentYtDlp.ifBlank { null },
            latestYtDlp = ytLatest,
            latestRuntime = runtimeLatest,
          )

          if (notifyUser && (ytHasUpdate || runtimeHasUpdate)) {
            val msg = buildString {
              if (ytHasUpdate) append("yt-dlp $ytLatest が利用可能です。")
              if (runtimeHasUpdate) {
                if (isNotEmpty()) append(" ")
                append("Python ランタイム $runtimeLatest も更新があります。")
              }
            }
            NotificationHelper.showUpdateNotification(
              context = context,
              title = "nico-dl コンポーネント更新",
              message = msg,
              canDirectUpdateYtDlp = ytHasUpdate,
            )
          }

          Result.success(
            UpdateCheckSummary(
              ytDlpCurrent = currentYtDlp,
              ytDlpLatest = ytLatest,
              ytDlpHasUpdate = ytHasUpdate,
              runtimeLatest = runtimeLatest,
              runtimeHasUpdate = runtimeHasUpdate,
              appLatest = appResult.latestVersion,
              appHasUpdate = appResult.updateAvailable,
            )
          )
        }
      } catch (e: Throwable) {
        appendLog("Update check failed: ${e.message}")
        Result.failure(e)
      } finally {
        _isCheckingUpdates.value = false
      }
    }

  suspend fun checkAppUpdateOnly(notifyUser: Boolean = false): AppUpdateInfo =
    withContext(Dispatchers.IO) {
      val settings = settingsStore.getCurrentSettings()
      checkAppUpdateInternal(settings, notifyUser)
    }

  private suspend fun checkAppUpdateInternal(
    settings: com.example.data.model.AppSettings,
    notifyUser: Boolean,
  ): AppUpdateInfo {
    val repo = resolveAppRepo(settings.appUpdateRepo)
    if (repo.isEmpty()) {
      val info =
        AppUpdateInfo(
          installedVersion = BuildConfig.VERSION_NAME,
          installedVersionCode = BuildConfig.VERSION_CODE,
          repo = "",
          updateAvailable = false,
          lastError = "GitHub リポジトリ未設定",
        )
      _appUpdateInfo.value = info
      return info
    }

    val details =
      runCatching { fetchReleaseDetails("https://api.github.com/repos/$repo/releases/latest") }
        .getOrElse { err ->
          val info =
            _appUpdateInfo.value.copy(
              installedVersion = BuildConfig.VERSION_NAME,
              installedVersionCode = BuildConfig.VERSION_CODE,
              repo = repo,
              updateAvailable = false,
              lastError = err.message ?: "取得エラー",
            )
          _appUpdateInfo.value = info
          return info
        }

    if (details == null) {
      val info =
        AppUpdateInfo(
          installedVersion = BuildConfig.VERSION_NAME,
          installedVersionCode = BuildConfig.VERSION_CODE,
          repo = repo,
          updateAvailable = false,
          lastError = "公開リリースが見つかりません（Public リポジトリか確認）",
        )
      _appUpdateInfo.value = info
      return info
    }

    val hasUpdate =
      details.tag != null &&
        isNewerVersion(details.tag, BuildConfig.VERSION_NAME) &&
        details.tag != settings.skippedAppVersion

    settingsStore.saveAppUpdateCache(
      latestVersion = details.tag,
      releaseUrl = details.htmlUrl,
      apkUrl = details.apkUrl,
      apkName = details.apkName,
      notes = details.notes,
    )

    val info =
      AppUpdateInfo(
        installedVersion = BuildConfig.VERSION_NAME,
        installedVersionCode = BuildConfig.VERSION_CODE,
        repo = repo,
        latestVersion = details.tag,
        releaseNotes = details.notes,
        releaseUrl = details.htmlUrl,
        apkDownloadUrl = details.apkUrl,
        apkFileName = details.apkName,
        updateAvailable = hasUpdate,
        lastError = null,
      )
    _appUpdateInfo.value = info

    if (notifyUser && hasUpdate && details.tag != null) {
      NotificationHelper.showAppUpdateNotification(
        context = context,
        version = details.tag,
        downloadUrl = details.apkUrl ?: details.htmlUrl,
      )
    }
    return info
  }

  private data class ReleaseDetails(
    val tag: String?,
    val htmlUrl: String?,
    val apkUrl: String?,
    val apkName: String?,
    val notes: String,
  )

  private fun fetchReleaseDetails(apiUrl: String): ReleaseDetails? {
    val request =
      Request.Builder()
        .url(apiUrl)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "nico-dl/${BuildConfig.VERSION_NAME}")
        .build()
    httpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) return null
      val body = response.body?.string() ?: return null
      val obj = JSONObject(body)
      val tag = obj.optString("tag_name", "").trim().removePrefix("v").ifBlank { null }
      val rawHtmlUrl = obj.optString("html_url", "").trim().ifBlank { null }
      val safeHtmlUrl = rawHtmlUrl?.takeIf { it.startsWith("https://github.com/") }
      val notes = obj.optString("body", "").trim()

      var apkUrl: String? = null
      var apkName: String? = null
      val assets = obj.optJSONArray("assets")
      if (assets != null) {
        for (i in 0 until assets.length()) {
          val asset = assets.optJSONObject(i) ?: continue
          val name = asset.optString("name", "")
          val dl = asset.optString("browser_download_url", "")
          if (name.endsWith(".apk", ignoreCase = true) && dl.startsWith("https://github.com/")) {
            apkUrl = dl
            apkName = name
            break
          }
        }
      }
      return ReleaseDetails(
        tag = tag,
        htmlUrl = safeHtmlUrl,
        apkUrl = apkUrl,
        apkName = apkName,
        notes = notes,
      )
    }
  }

  private fun fetchLatestRelease(apiUrl: String): Pair<String?, String?> {
    val d = fetchReleaseDetails(apiUrl) ?: return null to null
    return d.tag to d.htmlUrl
  }

  private fun fetchLatestMavenRelease(
    metadataUrl: String,
    pageUrl: String,
  ): Pair<String?, String?> {
    val request =
      Request.Builder()
        .url(metadataUrl)
        .header("User-Agent", "nico-dl/${BuildConfig.VERSION_NAME}")
        .build()
    httpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) return null to pageUrl
      val body = response.body?.string() ?: return null to pageUrl
      val version = MAVEN_RELEASE_REGEX.find(body)?.groupValues?.getOrNull(1)?.trim()
      return version?.ifBlank { null } to pageUrl
    }
  }

  private fun updateComponent(id: ComponentId, transform: (ComponentInfo) -> ComponentInfo) {
    _components.update { map ->
      val current = map[id] ?: return@update map
      map + (id to transform(current))
    }
  }

  private fun appendLog(line: String) {
    _setupLog.update { old ->
      val next = if (old.isEmpty()) line else "$old\n$line"
      next.lines().takeLast(60).joinToString("\n")
    }
  }

  fun isNewerVersion(candidate: String, current: String): Boolean {
    val cClean = candidate.trim().removePrefix("v")
    val curClean = current.trim().removePrefix("v")
    if (cClean.isEmpty() || curClean.isEmpty() || cClean == curClean) return false
    val cParts = VERSION_NUMBER_REGEX.findAll(cClean).mapNotNull { it.value.toLongOrNull() }.toList()
    val curParts = VERSION_NUMBER_REGEX.findAll(curClean).mapNotNull { it.value.toLongOrNull() }.toList()
    val max = maxOf(cParts.size, curParts.size)
    for (i in 0 until max) {
      val a = cParts.getOrElse(i) { 0L }
      val b = curParts.getOrElse(i) { 0L }
      if (a != b) return a > b
    }
    return false
  }
}
