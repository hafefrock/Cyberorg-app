package com.termux.app.desktop;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.os.StatFs;
import android.text.format.Formatter;

import androidx.annotation.NonNull;

import com.termux.shared.termux.TermuxConstants;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.Locale;

/**
 * Probes real device hardware capabilities (RAM, CPU cores/frequency, ABI, storage)
 * and selects the best-fitting {@link DesktopProfile} automatically.
 */
public final class DeviceHardwareScanner {

    public static final class HardwareReport {
        public final String deviceName;
        public final String primaryAbi;
        public final String androidVersion;
        public final long totalRamBytes;
        public final long availRamBytes;
        public final boolean isLowRamDevice;
        public final int cpuCores;
        public final int maxCpuMhz;
        public final long freeStorageBytes;
        public final DesktopProfile recommendedProfile;

        public HardwareReport(String deviceName, String primaryAbi, String androidVersion,
                              long totalRamBytes, long availRamBytes, boolean isLowRamDevice,
                              int cpuCores, int maxCpuMhz, long freeStorageBytes,
                              DesktopProfile recommendedProfile) {
            this.deviceName = deviceName;
            this.primaryAbi = primaryAbi;
            this.androidVersion = androidVersion;
            this.totalRamBytes = totalRamBytes;
            this.availRamBytes = availRamBytes;
            this.isLowRamDevice = isLowRamDevice;
            this.cpuCores = cpuCores;
            this.maxCpuMhz = maxCpuMhz;
            this.freeStorageBytes = freeStorageBytes;
            this.recommendedProfile = recommendedProfile;
        }

        public String formatTotalRam() {
            if (totalRamBytes <= 0) return "—";
            double gb = totalRamBytes / (1024.0 * 1024.0 * 1024.0);
            return String.format(Locale.US, "%.1f GB", gb);
        }

        public String formatFreeStorage(@NonNull Context context) {
            if (freeStorageBytes <= 0) return "—";
            return Formatter.formatShortFileSize(context, freeStorageBytes);
        }
    }

    private DeviceHardwareScanner() {
    }

    @NonNull
    public static HardwareReport scan(@NonNull Context context) {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo memInfo = new ActivityManager.MemoryInfo();
        long totalRam = 0;
        long availRam = 0;
        boolean lowRam = false;

        if (am != null) {
            am.getMemoryInfo(memInfo);
            totalRam = memInfo.totalMem;
            availRam = memInfo.availMem;
            lowRam = am.isLowRamDevice();
        }

        int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
        int maxMhz = readMaxCpuFreqMhz(cores);

        String abi = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0)
            ? Build.SUPPORTED_ABIS[0] : "unknown";

        String manufacturer = Build.MANUFACTURER != null ? Build.MANUFACTURER.trim() : "";
        String model = Build.MODEL != null ? Build.MODEL.trim() : "";
        String deviceName = model.toLowerCase(Locale.US).startsWith(manufacturer.toLowerCase(Locale.US))
            ? model : (manufacturer + " " + model).trim();

        long freeStorage = queryFreeStorageBytes(context);

        DesktopProfile profile = classifyProfile(totalRam, lowRam, cores, freeStorage);

        return new HardwareReport(
            deviceName,
            abi,
            Build.VERSION.RELEASE != null ? Build.VERSION.RELEASE : String.valueOf(Build.VERSION.SDK_INT),
            totalRam,
            availRam,
            lowRam,
            cores,
            maxMhz,
            freeStorage,
            profile
        );
    }

    @NonNull
    private static DesktopProfile classifyProfile(long totalRamBytes, boolean isLowRamDevice,
                                                  int cpuCores, long freeStorageBytes) {
        double ramGb = totalRamBytes / (1024.0 * 1024.0 * 1024.0);
        double freeGb = freeStorageBytes / (1024.0 * 1024.0 * 1024.0);

        // Low-RAM devices, <= 3GB actual RAM, quad-core or tight storage -> Lite (Openbox)
        if (isLowRamDevice || ramGb < 3.4 || cpuCores <= 4 || (freeStorageBytes > 0 && freeGb < 2.0)) {
            return DesktopProfile.LITE;
        }

        // 8GB+ RAM phones typically report ~6.8-7.8 GB totalMem due to kernel/modem reservations
        if (ramGb >= 6.8 && cpuCores >= 8 && (freeStorageBytes <= 0 || freeGb >= 3.0)) {
            return DesktopProfile.PERFORMANCE;
        }

        return DesktopProfile.BALANCED;
    }

    private static long queryFreeStorageBytes(@NonNull Context context) {
        try {
            File target = new File(TermuxConstants.TERMUX_FILES_DIR_PATH);
            if (!target.exists()) {
                target = context.getFilesDir();
            }
            StatFs statFs = new StatFs(target.getAbsolutePath());
            return statFs.getAvailableBytes();
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static int readMaxCpuFreqMhz(int cores) {
        int maxKhz = -1;
        int probeLimit = Math.min(cores, 12);
        for (int i = 0; i < probeLimit; i++) {
            File f = new File("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq");
            if (!f.exists() || !f.canRead()) continue;
            try (BufferedReader reader = new BufferedReader(new FileReader(f))) {
                String line = reader.readLine();
                if (line != null) {
                    int khz = Integer.parseInt(line.trim());
                    if (khz > maxKhz) maxKhz = khz;
                }
            } catch (Exception ignored) {
            }
        }
        return maxKhz > 0 ? Math.round(maxKhz / 1000f) : -1;
    }
}
