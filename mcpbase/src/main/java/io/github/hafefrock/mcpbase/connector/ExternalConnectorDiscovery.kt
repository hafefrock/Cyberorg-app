package io.github.hafefrock.mcpbase.connector

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.pm.Signature
import android.os.Build
import io.github.hafefrock.mcpbase.McpBaseRuntime
import io.github.hafefrock.mcpbase.R
import io.github.hafefrock.mcpbase.connector.McpConnectorContract.MAX_APP_NAME_UTF8_BYTES
import io.github.hafefrock.mcpbase.connector.McpConnectorContract.MAX_DISPLAY_NAME_UTF8_BYTES
import java.security.MessageDigest

fun interface ExternalConnectorSource {
  fun discover(): ExternalConnectorDiscoveryResult
}

/** Discovers untrusted manifest declarations; callers must still obtain user approval before bind. */
class ExternalConnectorDiscovery(
  private val packageManager: PackageManager,
  context: Context? = null,
) : ExternalConnectorSource {
  private val appContext = context?.applicationContext

  private fun msg(resId: Int, fallback: String, vararg args: Any): String {
    val ctx = appContext?.let { McpBaseRuntime.wrapLocaleContext(it) }
    return if (ctx != null) {
      ctx.getString(resId, *args)
    } else if (args.isEmpty()) {
      fallback
    } else {
      String.format(fallback, *args)
    }
  }
  override fun discover(): ExternalConnectorDiscoveryResult {
    val candidates = mutableListOf<ExternalConnectorCandidate>()
    val issues = mutableListOf<ExternalConnectorIssue>()
    val services =
      try {
        queryServices()
      } catch (_: SecurityException) {
        return ExternalConnectorDiscoveryResult(
          candidates = emptyList(),
          issues = listOf(
            ExternalConnectorIssue(
              "",
              null,
              msg(
                R.string.connector_issue_query_denied,
                "Android tidak mengizinkan pencarian service connector.",
              ),
            ),
          ),
        )
      }

    for (resolveInfo in services) {
      val service = resolveInfo.serviceInfo ?: continue
      val packageName = service.packageName.orEmpty()
      try {
        candidates += parseCandidate(resolveInfo)
      } catch (failure: InvalidConnectorDeclaration) {
        issues += ExternalConnectorIssue(packageName, failure.connectorId, failure.safeReason)
      } catch (_: PackageManager.NameNotFoundException) {
        issues += ExternalConnectorIssue(
          packageName,
          null,
          msg(
            R.string.connector_issue_package_changed,
            "Package berubah atau telah dihapus saat discovery.",
          ),
        )
      } catch (_: SecurityException) {
        issues += ExternalConnectorIssue(
          packageName,
          null,
          msg(
            R.string.connector_issue_package_unverified,
            "Identitas package tidak dapat diverifikasi oleh Android.",
          ),
        )
      } catch (_: RuntimeException) {
        issues += ExternalConnectorIssue(
          packageName,
          null,
          msg(
            R.string.connector_issue_declaration_unreadable,
            "Deklarasi service connector tidak dapat dibaca.",
          ),
        )
      }
    }

    val duplicates = candidates.groupBy { it.connectorId }.filterValues { it.size > 1 }
    for ((connectorId, group) in duplicates) {
      group.forEach { candidate ->
        issues += ExternalConnectorIssue(
          packageName = candidate.packageName,
          connectorId = connectorId,
          reason = msg(
            R.string.connector_issue_duplicate_id_format,
            "ID connector '%1\$s' dipakai lebih dari satu service; semuanya ditolak.",
            connectorId,
          ),
        )
      }
    }
    val duplicateIds = duplicates.keys
    return ExternalConnectorDiscoveryResult(
      candidates = candidates.filterNot { it.connectorId in duplicateIds },
      issues = issues,
    )
  }

  private fun queryServices(): List<ResolveInfo> {
    val intent = Intent(McpConnectorContract.ACTION)
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      packageManager.queryIntentServices(
        intent,
        PackageManager.ResolveInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
      )
    } else {
      @Suppress("DEPRECATION")
      packageManager.queryIntentServices(intent, PackageManager.GET_META_DATA)
    }
  }

  @Throws(PackageManager.NameNotFoundException::class)
  private fun parseCandidate(resolveInfo: ResolveInfo): ExternalConnectorCandidate {
    val service = resolveInfo.serviceInfo ?: invalid(
      null,
      msg(R.string.connector_issue_missing_service_info, "Service info tidak tersedia."),
    )
    val packageName = service.packageName.orEmpty()
    var declaredId: String? = null
    if (!McpConnectorContract.isValidAndroidPackageName(packageName)) {
      invalid(
        null,
        msg(R.string.connector_issue_invalid_package, "Nama package service tidak valid."),
      )
    }
    if (!service.exported) {
      invalid(
        null,
        msg(
          R.string.connector_issue_not_exported,
          "Service connector tidak diekspor untuk binding lintas aplikasi.",
        ),
      )
    }
    if (!service.enabled || !service.applicationInfo.enabled) {
      invalid(
        null,
        msg(
          R.string.connector_issue_component_disabled,
          "Aplikasi atau service connector sedang dinonaktifkan Android.",
        ),
      )
    }

    val metadata = service.metaData ?: invalid(
      null,
      msg(R.string.connector_issue_missing_metadata, "Metadata connector wajib tidak tersedia."),
    )
    declaredId = metadata.get(McpConnectorContract.META_DATA_CONNECTOR_ID) as? String
    if (!McpConnectorContract.isValidConnectorId(declaredId.orEmpty())) {
      invalid(
        declaredId,
        msg(
          R.string.connector_issue_invalid_connector_id,
          "ID connector tidak valid atau metadata ID tidak tersedia.",
        ),
      )
    }

    val connectorId = declaredId ?: invalid(
      null,
      msg(R.string.connector_issue_missing_connector_id, "ID connector tidak tersedia."),
    )
    val appName = metadata.get(McpConnectorContract.META_DATA_APP_NAME) as? String
      ?: invalid(
        connectorId,
        msg(R.string.connector_issue_missing_app_name, "Metadata nama aplikasi tidak tersedia."),
      )
    if (appName.isBlank() || McpConnectorContract.utf8ByteSize(appName) > MAX_APP_NAME_UTF8_BYTES) {
      invalid(
        connectorId,
        msg(
          R.string.connector_issue_invalid_app_name,
          "Metadata nama aplikasi kosong atau melampaui batas ukuran.",
        ),
      )
    }
    val displayName = metadata.get(McpConnectorContract.META_DATA_DISPLAY_NAME) as? String
      ?: invalid(
        connectorId,
        msg(
          R.string.connector_issue_missing_display_name,
          "Metadata nama tampilan tidak tersedia.",
        ),
      )
    if (displayName.isBlank() || McpConnectorContract.utf8ByteSize(displayName) > MAX_DISPLAY_NAME_UTF8_BYTES) {
      invalid(
        connectorId,
        msg(
          R.string.connector_issue_invalid_display_name,
          "Metadata nama tampilan kosong atau melampaui batas ukuran.",
        ),
      )
    }
    val contractVersion = parseContractVersion(metadata.get(McpConnectorContract.META_DATA_CONTRACT_VERSION))
      ?: invalid(
        connectorId,
        msg(
          R.string.connector_issue_invalid_contract_version,
          "Versi kontrak tidak tersedia atau bukan bilangan bulat.",
        ),
      )
    if (!McpConnectorContract.isSupportedContractVersion(contractVersion)) {
      invalid(
        connectorId,
        msg(
          R.string.connector_issue_unsupported_contract_version_format,
          "Versi kontrak %1\$d tidak didukung.",
          contractVersion,
        ),
      )
    }
    val capabilitiesValue = metadata.get(McpConnectorContract.META_DATA_CAPABILITIES) as? String
      ?: invalid(
        connectorId,
        msg(
          R.string.connector_issue_missing_capabilities,
          "Metadata capability tidak tersedia.",
        ),
      )
    val capabilities = capabilitiesValue.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    if (capabilities.isEmpty() || "tools" !in capabilities) {
      invalid(
        connectorId,
        msg(
          R.string.connector_issue_missing_tools_capability,
          "Connector wajib menyatakan capability tools.",
        ),
      )
    }
    val approvalValue = metadata.get(McpConnectorContract.META_DATA_REQUIRES_APPROVAL)
    if (approvalValue !is Boolean) {
      invalid(
        connectorId,
        msg(
          R.string.connector_issue_invalid_approval_metadata,
          "Metadata persetujuan wajib berupa boolean.",
        ),
      )
    }

    val packageInfo = packageInfo(packageName)
    val fingerprint = signerFingerprint(packageInfo, connectorId)
    val versionName = packageInfo.versionName?.takeIf { it.isNotBlank() } ?: "unknown"
    val versionCode =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        packageInfo.longVersionCode
      } else {
        @Suppress("DEPRECATION")
        packageInfo.versionCode.toLong()
      }

    return ExternalConnectorCandidate(
      componentName = ComponentName(packageName, service.name),
      packageName = packageName,
      connectorId = connectorId,
      appName = appName,
      displayName = displayName,
      contractVersion = contractVersion,
      capabilities = capabilities,
      requiresApproval = approvalValue,
      versionName = versionName,
      versionCode = versionCode,
      signerSha256 = fingerprint,
    )
  }

  private fun parseContractVersion(value: Any?): Int? =
    when (value) {
      is Int -> value
      is String -> value.toIntOrNull()
      else -> null
    }

  @Throws(PackageManager.NameNotFoundException::class)
  private fun packageInfo(packageName: String): PackageInfo {
    val flags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        PackageManager.GET_SIGNING_CERTIFICATES
      } else {
        @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
      }
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
    } else {
      @Suppress("DEPRECATION") packageManager.getPackageInfo(packageName, flags)
    }
  }

  private fun signerFingerprint(packageInfo: PackageInfo, connectorId: String): String {
    val signers: Array<Signature>? =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val signingInfo = packageInfo.signingInfo ?: invalid(
          connectorId,
          msg(
            R.string.connector_issue_missing_signer_info,
            "Informasi sertifikat signer tidak tersedia.",
          ),
        )
        if (signingInfo.hasMultipleSigners()) {
          invalid(
            connectorId,
            msg(
              R.string.connector_issue_multiple_signers,
              "Connector dengan lebih dari satu signer belum didukung.",
            ),
          )
        }
        signingInfo.apkContentsSigners
      } else {
        @Suppress("DEPRECATION") packageInfo.signatures
      }
    val signer = signers?.singleOrNull() ?: invalid(
      connectorId,
      msg(
        R.string.connector_issue_invalid_signer,
        "Sertifikat signer tidak tunggal atau tidak tersedia.",
      ),
    )
    return MessageDigest.getInstance("SHA-256")
      .digest(signer.toByteArray())
      .joinToString(separator = "") { byte -> "%02x".format(byte) }
  }

  private fun invalid(connectorId: String?, reason: String): Nothing =
    throw InvalidConnectorDeclaration(connectorId, reason)

  private class InvalidConnectorDeclaration(
    val connectorId: String?,
    val safeReason: String,
  ) : RuntimeException()
}
