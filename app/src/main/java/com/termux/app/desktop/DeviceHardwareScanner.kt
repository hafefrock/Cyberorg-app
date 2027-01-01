package com.termux.app.desktop

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import android.text.format.Formatter
import com.termux.shared.termux.TermuxConstants
import java.io.File
import java.util.Locale

/**
 * Probes real device hardware capabilities (RAM, CPU cores/frequency, ABI, storage)
 * and selects the best-fitting [DesktopProfile] automatically.
 */
object DeviceHardwareScanner {

    private const val BYTES_PER_GB = 1024.0 * 1024.0 * 1024.0

    class HardwareReport(
        @JvmField val deviceName: String,
        @JvmField val primaryAbi: String,
        @JvmField val androidVersion: String,
        @JvmField val totalRamBytes: Long,
        @JvmField val availRamBytes: Long,
        @JvmField val isLowRamDevice: Boolean,
        @JvmField val cpuCores: Int,
        @JvmField val maxCpuMhz: Int,
        @JvmField val freeStorageBytes: Long,
        @JvmField val recommendedProfile: DesktopProfile
    ) {
        fun formatTotalRam(): String =
            if (totalRamBytes <= 0) "—" else String.format(Locale.US, "%.1f GB", totalRamBytes / BYTES_PER_GB)

        fun formatFreeStorage(context: Context): String =
            if (freeStorageBytes <= 0) "—" else Formatter.formatShortFileSize(context, freeStorageBytes)
    }

    @JvmStatic
    fun scan(context: Context): HardwareReport {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager?
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val lowRam = am?.isLowRamDevice ?: false

        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val abi = Build.SUPPORTED_ABIS?.firstOrNull() ?: "unknown"
        val manufacturer = Build.MANUFACTURER?.trim() ?: ""
        val model = Build.MODEL?.trim() ?: ""
        val deviceName = if (model.lowercase(Locale.US).startsWith(manufacturer.lowercase(Locale.US))) model
        else "$manufacturer $model".trim()
        val freeStorage = queryFreeStorageBytes(context)

        return HardwareReport(
            deviceName,
            abi,
            Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT.toString(),
            memInfo.totalMem,
            memInfo.availMem,
            lowRam,
            cores,
            readMaxCpuFreqMhz(cores),
            freeStorage,
            classifyProfile(memInfo.totalMem, lowRam, cores, freeStorage)
        )
    }

    private fun classifyProfile(
        totalRamBytes: Long,
        isLowRamDevice: Boolean,
        cpuCores: Int,
        freeStorageBytes: Long
    ): DesktopProfile {
        val ramGb = totalRamBytes / BYTES_PER_GB
        val freeGb = freeStorageBytes / BYTES_PER_GB

        // Low-RAM devices, <= 3GB actual RAM, quad-core or tight storage -> Lite (Openbox)
        if (isLowRamDevice || ramGb < 3.4 || cpuCores <= 4 || (freeStorageBytes > 0 && freeGb < 2.0)) {
            return DesktopProfile.LITE
        }

        // 8GB+ RAM phones typically report ~6.8-7.8 GB totalMem due to kernel/modem reservations
        if (ramGb >= 6.8 && cpuCores >= 8 && (freeStorageBytes <= 0 || freeGb >= 3.0)) {
            return DesktopProfile.PERFORMANCE
        }

        return DesktopProfile.BALANCED
    }

    private fun queryFreeStorageBytes(context: Context): Long = try {
        var target = File(TermuxConstants.TERMUX_FILES_DIR_PATH)
        if (!target.exists()) target = context.filesDir
        StatFs(target.absolutePath).availableBytes
    } catch (ignored: Exception) {
        0L
    }

    private fun readMaxCpuFreqMhz(cores: Int): Int {
        var maxKhz = -1
        for (i in 0 until minOf(cores, 12)) {
            val file = File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
            if (!file.exists() || !file.canRead()) continue
            try {
                val khz = file.readText().trim().toInt()
                if (khz > maxKhz) maxKhz = khz
            } catch (ignored: Exception) {
            }
        }
        return if (maxKhz > 0) Math.round(maxKhz / 1000f) else -1
    }
}
