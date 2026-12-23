package io.github.hafefrock.mcpbase

import io.github.hafefrock.mcpbase.auth.BearerAndPathAuthGate
import io.github.hafefrock.mcpbase.auth.InMemoryTokenStore
import io.github.hafefrock.mcpbase.gateway.LanAddress
import io.github.hafefrock.mcpbase.gateway.LlamaUpstream
import io.github.hafefrock.mcpbase.gateway.UpstreamResponse
import io.github.hafefrock.mcpbase.gateway.configureLanGateway
import io.github.hafefrock.mcpbase.server.McpHttpReply
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanGatewayTest {

  private val token = "mb_" + "a".repeat(64)
  private val calls = mutableListOf<String>()

  private val echo = LlamaUpstream { method, path, body ->
    calls.add("$method $path")
    val reply = body?.toString(Charsets.UTF_8) ?: """{"data":[]}"""
    UpstreamResponse(200, "application/json", reply.byteInputStream())
  }

  private fun gateway() = BearerAndPathAuthGate(InMemoryTokenStore(token))

  @Test
  fun healthIsOpenButModelsNeedTheToken() = testApplication {
    application { configureLanGateway(gateway(), echo, null) }

    assertEquals(HttpStatusCode.OK, client.get("/health").status)
    assertEquals(HttpStatusCode.Unauthorized, client.get("/v1/models").status)
    assertEquals(
      HttpStatusCode.Unauthorized,
      client.get("/v1/models") { header(HttpHeaders.Authorization, "Bearer mb_salah") }.status,
    )
    assertEquals(HttpStatusCode.Unauthorized, client.get("/v1/models?token=$token").status)
    assertTrue(calls.isEmpty())
  }

  @Test
  fun chatRequestsAreForwardedUnchanged() = testApplication {
    application { configureLanGateway(gateway(), echo, null) }

    val response = client.post("/v1/chat/completions") {
      header(HttpHeaders.Authorization, "Bearer $token")
      setBody("""{"messages":[]}""")
    }

    assertEquals(HttpStatusCode.OK, response.status)
    assertEquals("""{"messages":[]}""", response.bodyAsText())
    assertEquals(listOf("POST /v1/chat/completions"), calls)
  }

  @Test
  fun stoppedModelServerGivesBadGateway() = testApplication {
    application { configureLanGateway(gateway(), { _, _, _ -> throw IOException("refused") }, null) }

    val response = client.get("/v1/models") { header(HttpHeaders.Authorization, "Bearer $token") }

    assertEquals(HttpStatusCode.BadGateway, response.status)
    assertTrue(response.bodyAsText().contains("llama-server"))
  }

  @Test
  fun mcpRouteExistsOnlyWhenShared() = testApplication {
    application { configureLanGateway(gateway(), echo, null) }

    val response = client.post("/mcp") {
      header(HttpHeaders.Authorization, "Bearer $token")
      setBody("{}")
    }

    assertEquals(HttpStatusCode.NotFound, response.status)
  }

  @Test
  fun sharedMcpStillNeedsTheToken() = testApplication {
    application {
      configureLanGateway(gateway(), echo) { McpHttpReply.JsonReply(200, """{"ok":1}""") }
    }

    assertEquals(HttpStatusCode.Unauthorized, client.post("/mcp") { setBody("{}") }.status)
    val response = client.post("/mcp") {
      header(HttpHeaders.Authorization, "Bearer $token")
      setBody("{}")
    }
    assertEquals("""{"ok":1}""", response.bodyAsText())
  }

  @Test
  fun onlyPrivateLocalInterfacesAreChosen() {
    assertEquals(
      "192.168.1.5",
      LanAddress.pick(
        listOf("rmnet0" to "10.20.30.40", "eth0" to "10.0.0.2", "wlan0" to "192.168.1.5"),
      ),
    )
    assertNull(LanAddress.pick(listOf("rmnet0" to "10.20.30.40", "tun0" to "10.8.0.2")))
    assertNull(LanAddress.pick(listOf("wlan0" to "8.8.8.8", "wlan0" to "172.32.0.1")))
    assertEquals("172.16.0.9", LanAddress.pick(listOf("ap0" to "172.16.0.9")))
  }
}
