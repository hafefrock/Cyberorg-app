package io.github.hafefrock.mcpbase.ai

import java.io.File

/**
 * Perkiraan profil CPU perangkat untuk memilih jumlah thread llama.cpp. Memakai semua inti tidak
 * selalu paling cepat: pada CPU big.LITTLE inti lambat justru memperlambat, dan pada CPU dengan inti
 * sama semua, Android sendiri masih butuh sebagian inti.
 */
object AiDeviceProfile {
  data class CpuInfo(val totalCores: Int, val fastCores: Int)

  /** Inti dianggap cepat bila frekuensi maksimumnya minimal 80% dari frekuensi inti tercepat. */
  private const val FAST_CORE_RATIO = 0.8

  fun detectCpu(): CpuInfo {
    val total = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    val maxFrequencies = (0 until total).mapNotNull { index ->
      runCatching {
        File("/sys/devices/system/cpu/cpu$index/cpufreq/cpuinfo_max_freq").readText().trim().toLong()
      }.getOrNull()
    }
    // Frekuensi tidak terbaca (izin sistem): anggap semua inti sama.
    if (maxFrequencies.size < total) return CpuInfo(total, total)
    val fastest = maxFrequencies.max()
    val fast = maxFrequencies.count { it >= fastest * FAST_CORE_RATIO }
    return CpuInfo(total, fast)
  }

  /**
   * Inti campuran: pakai inti cepat saja. Inti sama semua: pakai sekitar tiga perempatnya. Hasil ini
   * perkiraan (heuristik), bukan hasil pengukuran, dan selalu antara 2 dan jumlah inti (1 bila satu inti).
   */
  fun recommendedThreads(cpu: CpuInfo = detectCpu()): Int {
    val raw = if (cpu.fastCores < cpu.totalCores) cpu.fastCores else cpu.totalCores * 3 / 4
    return raw.coerceAtLeast(2).coerceAtMost(cpu.totalCores).coerceAtLeast(1)
  }
}
