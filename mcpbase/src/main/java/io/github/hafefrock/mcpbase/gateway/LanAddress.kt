package io.github.hafefrock.mcpbase.gateway

import java.net.Inet4Address
import java.net.NetworkInterface

/** Memilih alamat IPv4 jaringan lokal; antarmuka seluler dan VPN sengaja tidak pernah dipakai. */
object LanAddress {
  // Urutan menentukan prioritas: Wi-Fi, hotspot, lalu kabel/tethering USB.
  private val INTERFACE_PREFIXES = listOf("wlan", "ap", "swlan", "softap", "eth", "rndis", "usb")

  fun isPrivateIpv4(address: String): Boolean {
    val parts = address.split('.').map { it.toIntOrNull() ?: return false }
    if (parts.size != 4 || parts.any { it !in 0..255 }) return false
    return parts[0] == 10 ||
      (parts[0] == 172 && parts[1] in 16..31) ||
      (parts[0] == 192 && parts[1] == 168)
  }

  /** [candidates] berisi pasangan (nama antarmuka, alamat). */
  fun pick(candidates: List<Pair<String, String>>): String? =
    candidates
      .filter { isPrivateIpv4(it.second) }
      .mapNotNull { (name, address) ->
        val rank = INTERFACE_PREFIXES.indexOfFirst { name.lowercase().startsWith(it) }
        if (rank < 0) null else rank to address
      }
      .minByOrNull { it.first }
      ?.second

  fun current(): String? =
    runCatching {
      val candidates = mutableListOf<Pair<String, String>>()
      for (network in NetworkInterface.getNetworkInterfaces()) {
        if (!network.isUp || network.isLoopback) continue
        for (address in network.inetAddresses) {
          if (address is Inet4Address) candidates.add(network.name to address.hostAddress.orEmpty())
        }
      }
      pick(candidates)
    }.getOrNull()
}
