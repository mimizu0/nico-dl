package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppSettings
import com.example.data.model.CommentRenderConfig
import com.example.data.model.CookieType
import com.example.data.model.FilenameTemplate
import com.example.data.model.OutputMode
import com.example.data.model.QualityPreset
import com.example.data.model.ThemeMode
import com.example.data.model.UpdateBehavior
import com.example.data.model.UpdateChannel
import com.example.data.model.UpdateFrequency
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.nicoDlpDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "nico_dlp_settings")

class SettingsStore(private val context: Context) {
  private object Keys {
    val SETUP_COMPLETED = booleanPreferencesKey("setup_completed")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    val DEFAULT_OUTPUT_MODE = stringPreferencesKey("default_output_mode")
    val DEFAULT_QUALITY = stringPreferencesKey("default_quality")
    val SAVE_COMMENTS_JSON = booleanPreferencesKey("save_comments_json")
    val FILENAME_TEMPLATE = stringPreferencesKey("filename_template")
    val USE_ARIA2C = booleanPreferencesKey("use_aria2c")
    val ARIA2C_CONNECTIONS = intPreferencesKey("aria2c_connections")
    val ARIA2C_SPLIT = intPreferencesKey("aria2c_split")
    val UPDATE_CHANNEL = stringPreferencesKey("update_channel")
    val UPDATE_FREQUENCY = stringPreferencesKey("update_frequency")
    val CHECK_ON_LAUNCH = booleanPreferencesKey("check_update_on_launch")
    val WIFI_ONLY_CHECK = booleanPreferencesKey("wifi_only_update_check")
    val UPDATE_BEHAVIOR = stringPreferencesKey("update_behavior")
    val LAST_CHECK_MS = longPreferencesKey("last_update_check_ms")
    val SKIPPED_YTDLP_VERSION = stringPreferencesKey("skipped_ytdlp_version")
    val APP_UPDATE_REPO = stringPreferencesKey("app_update_repo")
    val SKIPPED_APP_VERSION = stringPreferencesKey("skipped_app_version")
    val CACHED_LATEST_APP_VERSION = stringPreferencesKey("cached_latest_app_version")
    val CACHED_LATEST_APP_RELEASE_URL = stringPreferencesKey("cached_latest_app_release_url")
    val CACHED_LATEST_APP_APK_URL = stringPreferencesKey("cached_latest_app_apk_url")
    val CACHED_LATEST_APP_APK_NAME = stringPreferencesKey("cached_latest_app_apk_name")
    val CACHED_LATEST_APP_NOTES = stringPreferencesKey("cached_latest_app_notes")
    val COOKIE_ENABLED = booleanPreferencesKey("cookie_enabled")
    val COOKIE_TYPE = stringPreferencesKey("cookie_type")
    val COOKIE_ENCRYPTED = stringPreferencesKey("cookie_encrypted_payload")
    val ALLOW_CUSTOM_URLS = booleanPreferencesKey("allow_custom_urls")
    val PREFERRED_PYTHON_PLUGIN = stringPreferencesKey("preferred_python_plugin")
    val PREFERRED_FFMPEG_PLUGIN = stringPreferencesKey("preferred_ffmpeg_plugin")
    val PREFERRED_ARIA2C_PLUGIN = stringPreferencesKey("preferred_aria2c_plugin")
    val RENDER_CONFIG_JSON = stringPreferencesKey("render_config_json")
    val CACHED_LATEST_YTDLP = stringPreferencesKey("cached_latest_ytdlp")
    val CACHED_LATEST_RUNTIME = stringPreferencesKey("cached_latest_runtime")
    val CACHED_YTDLP_VERSION = stringPreferencesKey("cached_ytdlp_version")
  }

  val settings: Flow<AppSettings> =
    context.nicoDlpDataStore.data.map { prefs ->
      AppSettings(
        setupCompleted = prefs[Keys.SETUP_COMPLETED] ?: false,
        themeMode =
          runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: "") }
            .getOrDefault(ThemeMode.SYSTEM),
        dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
        defaultOutputMode =
          runCatching { OutputMode.valueOf(prefs[Keys.DEFAULT_OUTPUT_MODE] ?: "") }
            .getOrDefault(OutputMode.WITH_COMMENTS),
        defaultQuality =
          runCatching { QualityPreset.valueOf(prefs[Keys.DEFAULT_QUALITY] ?: "") }
            .getOrDefault(QualityPreset.P720),
        saveCommentsJson = prefs[Keys.SAVE_COMMENTS_JSON] ?: false,
        filenameTemplate =
          runCatching { FilenameTemplate.valueOf(prefs[Keys.FILENAME_TEMPLATE] ?: "") }
            .getOrDefault(FilenameTemplate.SHORT_ID),
        useAria2c = prefs[Keys.USE_ARIA2C] ?: true,
        aria2cConnections = (prefs[Keys.ARIA2C_CONNECTIONS] ?: 4).coerceIn(1, 16),
        aria2cSplit = (prefs[Keys.ARIA2C_SPLIT] ?: 4).coerceIn(1, 16),
        updateChannel =
          runCatching { UpdateChannel.valueOf(prefs[Keys.UPDATE_CHANNEL] ?: "") }
            .getOrDefault(UpdateChannel.STABLE),
        updateFrequency =
          runCatching { UpdateFrequency.valueOf(prefs[Keys.UPDATE_FREQUENCY] ?: "") }
            .getOrDefault(UpdateFrequency.DAILY),
        checkUpdateOnLaunch = prefs[Keys.CHECK_ON_LAUNCH] ?: true,
        wifiOnlyUpdateCheck = prefs[Keys.WIFI_ONLY_CHECK] ?: false,
        updateBehavior =
          runCatching { UpdateBehavior.valueOf(prefs[Keys.UPDATE_BEHAVIOR] ?: "") }
            .getOrDefault(UpdateBehavior.NOTIFY_ONLY),
        lastUpdateCheckEpochMs = prefs[Keys.LAST_CHECK_MS] ?: 0L,
        skippedYtDlpVersion = prefs[Keys.SKIPPED_YTDLP_VERSION] ?: "",
        appUpdateRepo = prefs[Keys.APP_UPDATE_REPO] ?: "",
        skippedAppVersion = prefs[Keys.SKIPPED_APP_VERSION] ?: "",
        cookieEnabled = prefs[Keys.COOKIE_ENABLED] ?: false,
        cookieType =
          runCatching { CookieType.valueOf(prefs[Keys.COOKIE_TYPE] ?: "") }
            .getOrDefault(CookieType.NONE),
        allowCustomUrls = prefs[Keys.ALLOW_CUSTOM_URLS] ?: false,
        preferredPythonPlugin = prefs[Keys.PREFERRED_PYTHON_PLUGIN] ?: "",
        preferredFfmpegPlugin = prefs[Keys.PREFERRED_FFMPEG_PLUGIN] ?: "",
        preferredAria2cPlugin = prefs[Keys.PREFERRED_ARIA2C_PLUGIN] ?: "",
        commentRenderConfig =
          prefs[Keys.RENDER_CONFIG_JSON]?.let { CommentRenderConfig.fromJsonString(it) }
            ?: CommentRenderConfig(),
      )
    }

  suspend fun getCurrentSettings(): AppSettings = settings.first()

  suspend fun markSetupCompleted(completed: Boolean) =
    context.nicoDlpDataStore.edit { it[Keys.SETUP_COMPLETED] = completed }

  suspend fun updateThemeMode(mode: ThemeMode) =
    context.nicoDlpDataStore.edit { it[Keys.THEME_MODE] = mode.name }

  suspend fun updateDynamicColor(enabled: Boolean) =
    context.nicoDlpDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }

  suspend fun updateDefaultOutputMode(mode: OutputMode) =
    context.nicoDlpDataStore.edit { it[Keys.DEFAULT_OUTPUT_MODE] = mode.name }

  suspend fun updateDefaultQuality(preset: QualityPreset) =
    context.nicoDlpDataStore.edit { it[Keys.DEFAULT_QUALITY] = preset.name }

  suspend fun updateSaveCommentsJson(enabled: Boolean) =
    context.nicoDlpDataStore.edit { it[Keys.SAVE_COMMENTS_JSON] = enabled }

  suspend fun updateFilenameTemplate(template: FilenameTemplate) =
    context.nicoDlpDataStore.edit { it[Keys.FILENAME_TEMPLATE] = template.name }

  suspend fun updateAria2cSettings(enabled: Boolean, connections: Int, split: Int) =
    context.nicoDlpDataStore.edit {
      it[Keys.USE_ARIA2C] = enabled
      it[Keys.ARIA2C_CONNECTIONS] = connections.coerceIn(1, 16)
      it[Keys.ARIA2C_SPLIT] = split.coerceIn(1, 16)
    }

  suspend fun updateUpdateChannel(channel: UpdateChannel) =
    context.nicoDlpDataStore.edit { it[Keys.UPDATE_CHANNEL] = channel.name }

  suspend fun updateUpdateFrequency(frequency: UpdateFrequency) =
    context.nicoDlpDataStore.edit { it[Keys.UPDATE_FREQUENCY] = frequency.name }

  suspend fun updateCheckOnLaunch(enabled: Boolean) =
    context.nicoDlpDataStore.edit { it[Keys.CHECK_ON_LAUNCH] = enabled }

  suspend fun updateWifiOnlyCheck(enabled: Boolean) =
    context.nicoDlpDataStore.edit { it[Keys.WIFI_ONLY_CHECK] = enabled }

  suspend fun updateUpdateBehavior(behavior: UpdateBehavior) =
    context.nicoDlpDataStore.edit { it[Keys.UPDATE_BEHAVIOR] = behavior.name }

  suspend fun updateSkippedVersion(version: String) =
    context.nicoDlpDataStore.edit { it[Keys.SKIPPED_YTDLP_VERSION] = version }

  suspend fun updateAppUpdateRepo(repo: String) =
    context.nicoDlpDataStore.edit { it[Keys.APP_UPDATE_REPO] = repo.trim() }

  suspend fun updateSkippedAppVersion(version: String) =
    context.nicoDlpDataStore.edit { it[Keys.SKIPPED_APP_VERSION] = version }

  suspend fun saveAppUpdateCache(
    latestVersion: String?,
    releaseUrl: String?,
    apkUrl: String?,
    apkName: String?,
    notes: String?,
  ) =
    context.nicoDlpDataStore.edit {
      if (latestVersion != null) it[Keys.CACHED_LATEST_APP_VERSION] = latestVersion
      if (releaseUrl != null) it[Keys.CACHED_LATEST_APP_RELEASE_URL] = releaseUrl
      if (apkUrl != null) it[Keys.CACHED_LATEST_APP_APK_URL] = apkUrl
      else it.remove(Keys.CACHED_LATEST_APP_APK_URL)
      if (apkName != null) it[Keys.CACHED_LATEST_APP_APK_NAME] = apkName
      else it.remove(Keys.CACHED_LATEST_APP_APK_NAME)
      if (notes != null) it[Keys.CACHED_LATEST_APP_NOTES] = notes
    }

  suspend fun getCachedAppUpdate(): CachedAppUpdate {
    val prefs = context.nicoDlpDataStore.data.first()
    return CachedAppUpdate(
      latestVersion = prefs[Keys.CACHED_LATEST_APP_VERSION] ?: "",
      releaseUrl = prefs[Keys.CACHED_LATEST_APP_RELEASE_URL] ?: "",
      apkUrl = prefs[Keys.CACHED_LATEST_APP_APK_URL] ?: "",
      apkName = prefs[Keys.CACHED_LATEST_APP_APK_NAME] ?: "",
      notes = prefs[Keys.CACHED_LATEST_APP_NOTES] ?: "",
    )
  }

  data class CachedAppUpdate(
    val latestVersion: String,
    val releaseUrl: String,
    val apkUrl: String,
    val apkName: String,
    val notes: String,
  )

  suspend fun updateAllowCustomUrls(allow: Boolean) =
    context.nicoDlpDataStore.edit { it[Keys.ALLOW_CUSTOM_URLS] = allow }

  suspend fun updatePreferredPlugins(pythonPkg: String? = null, ffmpegPkg: String? = null, aria2cPkg: String? = null) =
    context.nicoDlpDataStore.edit {
      if (pythonPkg != null) it[Keys.PREFERRED_PYTHON_PLUGIN] = pythonPkg
      if (ffmpegPkg != null) it[Keys.PREFERRED_FFMPEG_PLUGIN] = ffmpegPkg
      if (aria2cPkg != null) it[Keys.PREFERRED_ARIA2C_PLUGIN] = aria2cPkg
    }

  suspend fun updateCommentRenderConfig(config: CommentRenderConfig) =
    context.nicoDlpDataStore.edit { it[Keys.RENDER_CONFIG_JSON] = config.toJsonString() }

  suspend fun saveUpdateMetadata(
    lastCheckMs: Long,
    currentYtDlp: String? = null,
    latestYtDlp: String? = null,
    latestRuntime: String? = null,
  ) =
    context.nicoDlpDataStore.edit {
      it[Keys.LAST_CHECK_MS] = lastCheckMs
      if (currentYtDlp != null) it[Keys.CACHED_YTDLP_VERSION] = currentYtDlp
      if (latestYtDlp != null) it[Keys.CACHED_LATEST_YTDLP] = latestYtDlp
      if (latestRuntime != null) it[Keys.CACHED_LATEST_RUNTIME] = latestRuntime
    }

  suspend fun getCachedVersions(): Triple<String, String, String> {
    val prefs = context.nicoDlpDataStore.data.first()
    return Triple(
      prefs[Keys.CACHED_YTDLP_VERSION] ?: "",
      prefs[Keys.CACHED_LATEST_YTDLP] ?: "",
      prefs[Keys.CACHED_LATEST_RUNTIME] ?: "",
    )
  }

  suspend fun saveUserSessionCookie(sessionValue: String) {
    val clean = sessionValue.trim().removePrefix("user_session=").trim()
    if (clean.isEmpty()) return
    val netscape = buildNetscapeFromSession(clean)
    val encrypted = CryptoManager.encrypt(netscape)
    context.nicoDlpDataStore.edit {
      it[Keys.COOKIE_ENCRYPTED] = encrypted
      it[Keys.COOKIE_TYPE] = CookieType.USER_SESSION.name
      it[Keys.COOKIE_ENABLED] = true
    }
  }

  suspend fun saveNetscapeCookies(rawNetscape: String, type: CookieType = CookieType.NETSCAPE_FILE) {
    val clean = rawNetscape.trim()
    if (clean.isEmpty()) return
    val normalized =
      if (clean.startsWith("# Netscape HTTP Cookie File")) clean
      else "# Netscape HTTP Cookie File\n$clean"
    val encrypted = CryptoManager.encrypt(normalized)
    context.nicoDlpDataStore.edit {
      it[Keys.COOKIE_ENCRYPTED] = encrypted
      it[Keys.COOKIE_TYPE] = type.name
      it[Keys.COOKIE_ENABLED] = true
    }
  }

  suspend fun setCookieEnabled(enabled: Boolean) =
    context.nicoDlpDataStore.edit { it[Keys.COOKIE_ENABLED] = enabled }

  suspend fun clearCookies() =
    context.nicoDlpDataStore.edit {
      it.remove(Keys.COOKIE_ENCRYPTED)
      it[Keys.COOKIE_TYPE] = CookieType.NONE.name
      it[Keys.COOKIE_ENABLED] = false
    }

  /**
   * Materializes decrypted cookies into a temporary file inside app-private cache ONLY for
   * the duration of a yt-dlp invocation. Callers MUST delete the returned file in a finally block.
   */
  suspend fun withTempCookiesFile(block: suspend (File?) -> Unit) {
    val prefs = context.nicoDlpDataStore.data.first()
    val enabled = prefs[Keys.COOKIE_ENABLED] ?: false
    val encrypted = prefs[Keys.COOKIE_ENCRYPTED] ?: ""
    if (!enabled || encrypted.isEmpty()) {
      block(null)
      return
    }
    val plain = CryptoManager.decrypt(encrypted)
    if (plain.isBlank()) {
      block(null)
      return
    }
    val dir = File(context.cacheDir, "cookie_tmp").apply { mkdirs() }
    val tempFile = File(dir, "cookies_${System.nanoTime()}.txt")
    try {
      tempFile.writeText(plain, Charsets.UTF_8)
      block(tempFile)
    } finally {
      runCatching {
        if (tempFile.exists()) {
          tempFile.writeText("")
          tempFile.delete()
        }
      }
    }
  }

  private fun buildNetscapeFromSession(userSession: String): String {
    val expiry = (System.currentTimeMillis() / 1000L) + 60L * 60L * 24L * 365L
    return buildString {
      appendLine("# Netscape HTTP Cookie File")
      appendLine(".nicovideo.jp\tTRUE\t/\tTRUE\t$expiry\tuser_session\t$userSession")
    }
  }
}
