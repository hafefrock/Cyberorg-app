package io.github.hafefrock.mcpbase.gateway

import io.github.hafefrock.mcpbase.auth.AuthGate
import io.github.hafefrock.mcpbase.auth.AuthResult
import io.github.hafefrock.mcpbase.server.McpHttpReply
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.utils.io.readAvailable
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext

class UpstreamResponse(
  val status: Int,
  val contentType: String?,
  val body: InputStream,
  val close: () -> Unit = {},
)

/** Model lokal di belakang gateway. Melempar exception bila server model tidak bisa dihubungi. */
fun interface LlamaUpstream {
  fun open(method: String, path: String, body: ByteArray?): UpstreamResponse
}

class HttpLlamaUpstream(private val port: () -> Int) : LlamaUpstream {
  override fun open(method: String, path: String, body: ByteArray?): UpstreamResponse {
    val connection = URL("http://127.0.0.1:${port()}$path").openConnection() as HttpURLConnection
    connection.requestMethod = method
    connection.connectTimeout = 5_000
    // HP lambat bisa butuh beberapa menit sebelum token pertama keluar.
    connection.readTimeout = 10 * 60_000
    if (body != null) {
      connection.doOutput = true
      connection.setRequestProperty("Content-Type", "application/json")
      connection.outputStream.use { it.write(body) }
    }
    val status = connection.responseCode
    val stream = if (status >= 400) connection.errorStream else connection.inputStream
    return UpstreamResponse(
      status = status,
      contentType = connection.contentType,
      body = stream ?: ByteArray(0).inputStream(),
      close = { connection.disconnect() },
    )
  }
}

private const val MAX_CHAT_BODY_BYTES = 4 * 1024 * 1024
private const val MAX_PARALLEL_GENERATIONS = 2

/**
 * Rute gateway jaringan lokal. Semua rute selain /health wajib "Authorization: Bearer <token>".
 * [mcp] bernilai null bila pengguna tidak membagikan alat MCP, sehingga rute /mcp tidak ada.
 */
fun Application.configureLanGateway(
  authGate: AuthGate,
  upstream: LlamaUpstream,
  mcp: (suspend (String) -> McpHttpReply)?,
) {
  val generations = Semaphore(MAX_PARALLEL_GENERATIONS)

  routing {
    get("/health") {
      call.respondJson(HttpStatusCode.OK, """{"ok":true,"name":"cyberorg-lan"}""")
    }
    get("/v1/models") {
      if (call.authorize(authGate)) call.forward(upstream, "GET", "/v1/models", null)
    }
    for (path in listOf("/v1/chat/completions", "/v1/completions")) {
      post(path) {
        if (!call.authorize(authGate)) return@post
        val body = call.readLimited(MAX_CHAT_BODY_BYTES) ?: return@post
        if (!generations.tryAcquire()) {
          call.respondError(HttpStatusCode.ServiceUnavailable, "Model sedang dipakai. Coba lagi sebentar.")
          return@post
        }
        try {
          call.forward(upstream, "POST", path, body)
        } finally {
          generations.release()
        }
      }
    }
    if (mcp != null) {
      post("/mcp") {
        if (!call.authorize(authGate)) return@post
        val body = call.readLimited(1024 * 1024) ?: return@post
        when (val reply = mcp(body.toString(Charsets.UTF_8))) {
          McpHttpReply.Accepted -> call.respond(HttpStatusCode.Accepted)
          is McpHttpReply.JsonReply ->
            call.respondJson(HttpStatusCode.fromValue(reply.statusCode), reply.body)
        }
      }
    }
  }
}

private suspend fun ApplicationCall.authorize(authGate: AuthGate): Boolean {
  val query = request.queryParameters.entries().associate { it.key to it.value }
  val result = authGate.authenticate(request.headers[HttpHeaders.Authorization], null, query)
  if (result is AuthResult.Unauthorized) {
    response.header(HttpHeaders.WWWAuthenticate, "Bearer realm=\"cyberorg-lan\"")
    respondError(HttpStatusCode.Unauthorized, result.reason)
    return false
  }
  return true
}

private suspend fun ApplicationCall.forward(
  upstream: LlamaUpstream,
  method: String,
  path: String,
  body: ByteArray?,
) {
  val response =
    try {
      withContext(Dispatchers.IO) { upstream.open(method, path, body) }
    } catch (_: Exception) {
      respondError(
        HttpStatusCode.BadGateway,
        "Model lokal tidak berjalan. Jalankan llama-server dari Pengaturan AI.",
      )
      return
    }
  try {
    val type = response.contentType?.let { runCatching { ContentType.parse(it) }.getOrNull() }
      ?: ContentType.Application.Json
    respondOutputStream(type, HttpStatusCode.fromValue(response.status)) {
      // Dialirkan per potongan supaya jawaban streaming langsung sampai ke klien.
      val buffer = ByteArray(4096)
      while (true) {
        val count = response.body.read(buffer)
        if (count < 0) break
        write(buffer, 0, count)
        flush()
      }
    }
  } finally {
    response.close()
  }
}

/** Null (dan sudah dijawab 413) bila isi permintaan melebihi batas. */
private suspend fun ApplicationCall.readLimited(maxBytes: Int): ByteArray? {
  val channel = receiveChannel()
  val buffer = ByteArray(8192)
  val output = ByteArrayOutputStream()
  while (true) {
    val count = channel.readAvailable(buffer, 0, buffer.size)
    if (count < 0) break
    if (output.size() + count > maxBytes) {
      respondError(HttpStatusCode.PayloadTooLarge, "Permintaan terlalu besar.")
      return null
    }
    output.write(buffer, 0, count)
  }
  return output.toByteArray()
}

private suspend fun ApplicationCall.respondJson(status: HttpStatusCode, body: String) {
  respondText(text = body, contentType = ContentType.Application.Json, status = status)
}

private suspend fun ApplicationCall.respondError(status: HttpStatusCode, message: String) {
  val escaped = message.replace("\\", "\\\\").replace("\"", "\\\"")
  respondJson(status, """{"error":{"message":"$escaped"}}""")
}
