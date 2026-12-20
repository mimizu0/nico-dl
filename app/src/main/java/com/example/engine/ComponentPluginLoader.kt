package com.example.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.example.data.model.AvailablePluginOption
import com.example.data.model.ComponentId
import java.io.File

/**
 * Discovers optional signed plugin APKs supplying updated native binaries inside
 * their read-only /data/app/.../lib/<abi>/ directory so Android 10+ (targetSdk >= 29)
 * can execute updated Python/FFmpeg/aria2c without violating SELinux W^X / noexec.
 */
class ComponentPluginLoader(private val context: Context) {
  private val actionMap =
    mapOf(
      ComponentId.PYTHON to "com.nicodlp.plugin.PYTHON",
      ComponentId.FFMPEG to "com.nicodlp.plugin.FFMPEG",
      ComponentId.ARIA2C to "com.nicodlp.plugin.ARIA2C",
    )

  private val binaryNameMap =
    mapOf(
      ComponentId.PYTHON to listOf("libpython.so", "libpython3.so"),
      ComponentId.FFMPEG to listOf("libffmpeg.so"),
      ComponentId.ARIA2C to listOf("libaria2c.so"),
    )

  fun discoverPlugins(componentId: ComponentId): List<AvailablePluginOption> {
    val action = actionMap[componentId] ?: return emptyList()
    val pm = context.packageManager
    val intent = Intent(action)
    val resolved =
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0)) +
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
          @Suppress("DEPRECATION")
          pm.queryIntentServices(intent, 0) + pm.queryIntentActivities(intent, 0)
        }
      } catch (_: Exception) {
        emptyList()
      }

    val candidates = mutableListOf<AvailablePluginOption>()
    val seen = mutableSetOf<String>()
    val expectedBins = binaryNameMap[componentId].orEmpty()

    for (info in resolved) {
      val appInfo = info.serviceInfo?.applicationInfo ?: info.activityInfo?.applicationInfo ?: continue
      val pkg = appInfo.packageName ?: continue
      if (!seen.add(pkg)) continue
      val nativeDir = appInfo.nativeLibraryDir ?: continue
      val hasBinary = expectedBins.any { File(nativeDir, it).exists() }
      if (!hasBinary) continue

      val versionName =
        runCatching {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0)).versionName
          } else {
            @Suppress("DEPRECATION") pm.getPackageInfo(pkg, 0).versionName
          }
        }.getOrNull() ?: "plugin"

      val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg)
      candidates.add(
        AvailablePluginOption(
          componentId = componentId,
          packageName = pkg,
          label = label,
          versionName = versionName,
          nativeLibDir = nativeDir,
        )
      )
    }
    return candidates
  }

  fun resolveSelectedPlugin(
    componentId: ComponentId,
    preferredPackage: String,
    discovered: List<AvailablePluginOption> = discoverPlugins(componentId),
  ): AvailablePluginOption? {
    val all = discovered
    if (all.isEmpty()) return null
    if (preferredPackage.isNotBlank()) {
      all.firstOrNull { it.packageName == preferredPackage }?.let { return it }
    }
    return all.firstOrNull()
  }

  fun getBundledNativeLibDir(): String = context.applicationInfo.nativeLibraryDir ?: ""
}
