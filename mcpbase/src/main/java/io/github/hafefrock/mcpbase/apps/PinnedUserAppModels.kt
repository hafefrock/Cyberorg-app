package io.github.hafefrock.mcpbase.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class PinnedAppAccessMode(
  val id: String,
) {
  LAUNCH_AND_INTENT("launch"),
  READ_ONLY("read_only"),
  INTERACTIVE("interactive");

  companion object {
    fun fromId(raw: String?): PinnedAppAccessMode =
      entries.firstOrNull { it.id == raw?.trim()?.lowercase(Locale.ROOT) } ?: LAUNCH_AND_INTENT
  }
}

data class PinnedUserAppRecord(
  val appId: String,
  val packageName: String,
  val displayName: String,
  val enabled: Boolean = true,
  val accessMode: PinnedAppAccessMode = PinnedAppAccessMode.LAUNCH_AND_INTENT,
  val customNote: String = "",
  val addedAtEpochMs: Long = 0L,
)

data class InstalledAppPickerItem(
  val packageName: String,
  val displayName: String,
  val versionName: String,
  val isSystemApp: Boolean,
  val isSensitive: Boolean,
  val supportsShareText: Boolean,
  val isAlreadyPinned: Boolean,
)

sealed class UserAppActionResult {
  data class Ok(val message: String) : UserAppActionResult()

  data class Err(val message: String) : UserAppActionResult()
}

data class PinnedUserAppCapabilities(
  val packageName: String,
  val versionName: String,
  val versionCode: Long,
  val hasLauncher: Boolean,
  val supportsShareText: Boolean,
  val isSensitive: Boolean,
)

interface UserAppBridge {
  suspend fun listPickerApps(includeSystem: Boolean): List<InstalledAppPickerItem>

  suspend fun inspectCapabilities(packageName: String): PinnedUserAppCapabilities?

  suspend fun openApp(packageName: String): UserAppActionResult

  suspend fun shareText(packageName: String, text: String): UserAppActionResult

  suspend fun openUri(packageName: String, uri: String): UserAppActionResult

  suspend fun readAppScreen(packageName: String, maxNodes: Int): ScreenReadResult

  suspend fun tapOnApp(
    packageName: String,
    target: String? = null,
    x: Float? = null,
    y: Float? = null,
  ): ScreenActionResult

  suspend fun inputOnApp(
    packageName: String,
    text: String,
    target: String? = null,
  ): ScreenActionResult

  suspend fun scrollOnApp(packageName: String, direction: String): ScreenActionResult
}

object PinnedUserAppIdGenerator {
  fun generate(packageName: String, displayName: String): String {
    val cleanPkg = packageName.trim().lowercase(Locale.ROOT)
    val baseSource = displayName.ifBlank { cleanPkg.substringAfterLast('.') }
    val slug =
      baseSource
        .lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')
        .take(14)
        .ifBlank { "app" }
    val hash =
      MessageDigest.getInstance("SHA-256")
        .digest(cleanPkg.toByteArray(StandardCharsets.UTF_8))
        .take(2)
        .joinToString("") { "%02x".format(it) }
    return "u-$slug-$hash"
  }
}

class AndroidUserAppBridge(
  context: Context,
  private val screenControlBridge: ScreenControlBridge,
) : UserAppBridge {
  private val appContext = context.applicationContext

  override suspend fun listPickerApps(includeSystem: Boolean): List<InstalledAppPickerItem> =
    withContext(Dispatchers.IO) {
      val pm = appContext.packageManager
      val launchablePackages = queryLaunchablePackages(pm)
      val shareCapablePackages = queryShareTextPackages(pm)
      val packages = getInstalledPackagesCompat(pm, 0)
      val selfPackage = appContext.packageName

      packages
        .asSequence()
        .mapNotNull { pkg ->
          val pkgName = pkg.packageName
          if (pkgName == selfPackage) return@mapNotNull null
          if (pkgName !in launchablePackages) return@mapNotNull null
          val appInfo = pkg.applicationInfo ?: return@mapNotNull null
          val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
          if (!includeSystem && isSystem) return@mapNotNull null
          val label = pm.getApplicationLabel(appInfo).toString().ifBlank { pkgName }
          InstalledAppPickerItem(
            packageName = pkgName,
            displayName = label,
            versionName = pkg.versionName.orEmpty(),
            isSystemApp = isSystem,
            isSensitive = SensitiveScreenGuard.isSensitiveApp(pkgName, label),
            supportsShareText = pkgName in shareCapablePackages,
            isAlreadyPinned = false,
          )
        }
        .sortedWith(compareBy<InstalledAppPickerItem> { it.displayName.lowercase(Locale.ROOT) }.thenBy { it.packageName })
        .toList()
    }

  override suspend fun inspectCapabilities(packageName: String): PinnedUserAppCapabilities? =
    withContext(Dispatchers.IO) {
      val cleanPkg = packageName.trim()
      if (cleanPkg.isEmpty()) return@withContext null
      val pm = appContext.packageManager
      val pkgInfo =
        runCatching {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(cleanPkg, PackageManager.PackageInfoFlags.of(0L))
          } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(cleanPkg, 0)
          }
        }.getOrNull() ?: return@withContext null
      val appInfo = pkgInfo.applicationInfo ?: return@withContext null
      val label = pm.getApplicationLabel(appInfo).toString()
      val hasLauncher = pm.getLaunchIntentForPackage(cleanPkg) != null
      val supportsShare = supportsSendTextIntent(pm, cleanPkg)
      PinnedUserAppCapabilities(
        packageName = cleanPkg,
        versionName = pkgInfo.versionName.orEmpty(),
        versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo),
        hasLauncher = hasLauncher,
        supportsShareText = supportsShare,
        isSensitive = SensitiveScreenGuard.isSensitiveApp(cleanPkg, label),
      )
    }

  override suspend fun openApp(packageName: String): UserAppActionResult =
    withContext(Dispatchers.IO) {
      val cleanPkg = packageName.trim()
      val pm = appContext.packageManager
      val label = getAppLabel(pm, cleanPkg)
      if (SensitiveScreenGuard.isSensitiveApp(cleanPkg, label)) {
        return@withContext UserAppActionResult.Err(SensitiveScreenGuard.SENSITIVE_APP_MESSAGE)
      }
      val launchIntent =
        pm.getLaunchIntentForPackage(cleanPkg)?.apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return@withContext UserAppActionResult.Err(
          "Aplikasi '$cleanPkg' tidak terpasang atau tidak memiliki layar utama."
        )
      runCatching {
        appContext.startActivity(launchIntent)
        UserAppActionResult.Ok("Membuka ${label ?: cleanPkg} ($cleanPkg).")
      }.getOrElse {
        UserAppActionResult.Err("Gagal membuka aplikasi '$cleanPkg'.")
      }
    }

  override suspend fun shareText(packageName: String, text: String): UserAppActionResult =
    withContext(Dispatchers.IO) {
      val cleanPkg = packageName.trim()
      val pm = appContext.packageManager
      val label = getAppLabel(pm, cleanPkg)
      if (SensitiveScreenGuard.isSensitiveApp(cleanPkg, label)) {
        return@withContext UserAppActionResult.Err(SensitiveScreenGuard.SENSITIVE_APP_MESSAGE)
      }
      val sendIntent =
        Intent(Intent.ACTION_SEND).apply {
          type = "text/plain"
          putExtra(Intent.EXTRA_TEXT, text)
          setPackage(cleanPkg)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      val resolved =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.resolveActivity(sendIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
          @Suppress("DEPRECATION")
          pm.resolveActivity(sendIntent, 0)
        }
      if (resolved == null) {
        return@withContext UserAppActionResult.Err(
          "Aplikasi '$cleanPkg' tidak mendukung penerima teks langsung (ACTION_SEND)."
        )
      }
      runCatching {
        appContext.startActivity(sendIntent)
        UserAppActionResult.Ok("Mengirim teks (${text.length} karakter) ke ${label ?: cleanPkg}.")
      }.getOrElse {
        UserAppActionResult.Err("Gagal mengirim teks ke '$cleanPkg'.")
      }
    }

  override suspend fun openUri(packageName: String, uri: String): UserAppActionResult =
    withContext(Dispatchers.IO) {
      val cleanPkg = packageName.trim()
      val pm = appContext.packageManager
      val label = getAppLabel(pm, cleanPkg)
      if (SensitiveScreenGuard.isSensitiveApp(cleanPkg, label)) {
        return@withContext UserAppActionResult.Err(SensitiveScreenGuard.SENSITIVE_APP_MESSAGE)
      }
      val parsed =
        runCatching { Uri.parse(uri.trim()) }.getOrNull()
          ?: return@withContext UserAppActionResult.Err("URI tidak valid.")
      val scheme = parsed.scheme?.lowercase(Locale.ROOT).orEmpty()
      if (scheme.isBlank() || scheme in BLOCKED_URI_SCHEMES) {
        return@withContext UserAppActionResult.Err(
          "Skema URI '$scheme' tidak diizinkan untuk keamanan."
        )
      }
      val viewIntent =
        Intent(Intent.ACTION_VIEW, parsed).apply {
          setPackage(cleanPkg)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      val resolved =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.resolveActivity(viewIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
          @Suppress("DEPRECATION")
          pm.resolveActivity(viewIntent, 0)
        }
      if (resolved == null) {
        return@withContext UserAppActionResult.Err(
          "Aplikasi '$cleanPkg' tidak menangani URI '$uri'."
        )
      }
      runCatching {
        appContext.startActivity(viewIntent)
        UserAppActionResult.Ok("Membuka URI di ${label ?: cleanPkg}.")
      }.getOrElse {
        UserAppActionResult.Err("Gagal membuka URI di '$cleanPkg'.")
      }
    }

  override suspend fun readAppScreen(packageName: String, maxNodes: Int): ScreenReadResult =
    screenControlBridge.readScreen(maxNodes = maxNodes, expectedPackage = packageName)

  override suspend fun tapOnApp(
    packageName: String,
    target: String?,
    x: Float?,
    y: Float?,
  ): ScreenActionResult =
    screenControlBridge.tap(target = target, x = x, y = y, expectedPackage = packageName)

  override suspend fun inputOnApp(
    packageName: String,
    text: String,
    target: String?,
  ): ScreenActionResult =
    screenControlBridge.inputText(text = text, target = target, expectedPackage = packageName)

  override suspend fun scrollOnApp(packageName: String, direction: String): ScreenActionResult =
    screenControlBridge.scroll(direction = direction, expectedPackage = packageName)

  private fun getAppLabel(pm: PackageManager, packageName: String): String? {
    return runCatching {
      val info =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
        } else {
          @Suppress("DEPRECATION")
          pm.getApplicationInfo(packageName, 0)
        }
      pm.getApplicationLabel(info).toString()
    }.getOrNull()
  }

  private fun queryLaunchablePackages(pm: PackageManager): Set<String> {
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val infos =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
      } else {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(launcherIntent, 0)
      }
    return infos.mapNotNull { it.activityInfo?.packageName }.toSet()
  }

  private fun queryShareTextPackages(pm: PackageManager): Set<String> {
    val sendIntent = Intent(Intent.ACTION_SEND).apply { type = "text/plain" }
    val infos =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentActivities(sendIntent, PackageManager.ResolveInfoFlags.of(0L))
      } else {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(sendIntent, 0)
      }
    return infos.mapNotNull { it.activityInfo?.packageName }.toSet()
  }

  private fun supportsSendTextIntent(pm: PackageManager, packageName: String): Boolean {
    val sendIntent =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        setPackage(packageName)
      }
    val resolved =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.resolveActivity(sendIntent, PackageManager.ResolveInfoFlags.of(0L))
      } else {
        @Suppress("DEPRECATION")
        pm.resolveActivity(sendIntent, 0)
      }
    return resolved != null
  }

  private fun getInstalledPackagesCompat(pm: PackageManager, flags: Int) =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
    } else {
      @Suppress("DEPRECATION")
      pm.getInstalledPackages(flags)
    }

  companion object {
    private val BLOCKED_URI_SCHEMES = setOf("file", "content", "android-app", "intent")
  }
}
