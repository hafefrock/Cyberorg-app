package io.github.hafefrock.mcpbase.ai

import io.github.hafefrock.mcpbase.apps.McpToolDefinition
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Gambar yang ikut dikirim bersama pesan pengguna (isi dalam base64, tanpa awalan data:). */
data class AiImagePart(val mimeType: String, val base64: String)

sealed class AiConversationTurn {
  data class User(
    val text: String,
    val images: List<AiImagePart> = emptyList(),
  ) : AiConversationTurn()

  data class Assistant(
    val text: String,
    val toolCalls: List<AiToolRequest> = emptyList(),
  ) : AiConversationTurn()

  data class ToolResult(
    val callId: String,
    val toolName: String,
    val output: String,
    val isError: Boolean,
  ) : AiConversationTurn()
}

data class AiToolRequest(
  val callId: String,
  val toolName: String,
  val argumentsJson: String,
  val argumentsObject: JsonObject,
)

/**
 * Satu langkah yang dikerjakan agen di sandbox cloud (menjalankan kode, mencari web, membaca halaman,
 * memakai berkas), diringkas untuk ditampilkan. [key] dipakai untuk membuang langkah ganda bila
 * langkah yang sama muncul lagi pada respons berikutnya.
 */
data class AiAgentStep(val key: String, val trace: AiToolExecutionTrace)

data class AiCompletionResponse(
  val text: String,
  val toolCalls: List<AiToolRequest>,
  val interactionId: String = "",
  val environmentId: String = "",
  /** Kecepatan menulis jawaban menurut server lokal (token per detik); 0 bila tidak dilaporkan. */
  val tokensPerSecond: Double = 0.0,
  /** Jumlah token jawaban yang dihasilkan server lokal; 0 bila tidak diketahui. */
  val generatedTokens: Int = 0,
  /** Langkah agen Antigravity di sandbox pada respons ini; kosong untuk mesin lain. */
  val agentSteps: List<AiAgentStep> = emptyList(),
)

/** Satu berkas di sandbox Antigravity. [path] relatif terhadap akar sandbox; [modified] berformat waktu ISO. */
data class AiSandboxFile(
  val path: String,
  val name: String,
  val sizeBytes: Long,
  val mimeType: String,
  val modified: String,
)

/** Daftar berkas sandbox; [omitted] adalah jumlah berkas lain yang tidak ditampilkan karena melewati batas daftar. */
data class AiSandboxListing(val files: List<AiSandboxFile>, val omitted: Int = 0)

/** Ukuran berkas yang mudah dibaca, misalnya "512 B", "1,5 KB", "2,0 MB". */
fun formatSandboxFileSize(bytes: Long): String = when {
  bytes < 1024L -> "$bytes B"
  bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
  else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
}

/** Batas ukuran satu berkas sandbox yang diunduh ke HP. */
const val AI_SANDBOX_MAX_DOWNLOAD_BYTES = 50L * 1024L * 1024L

/** Kemajuan jawaban yang sedang ditulis server lokal (streaming): teks sejauh ini dan jumlah token. */
data class AiStreamUpdate(val text: String, val tokens: Int)

/** Catatan yang ditambahkan ke jawaban lokal yang terpotong oleh batas panjang. */
private const val LOCAL_TRUNCATED_NOTE =
  "\n\n_(Jawaban dipotong karena batas panjang untuk model lokal. Ketik “lanjutkan” untuk meneruskan.)_"

/**
 * Batas token jawaban untuk server lokal. Di HP lambat (sekitar 2–3 token per detik) 512 token masih
 * selesai di bawah [LOCAL_READ_TIMEOUT_MS]; jawaban yang lebih panjang dipotong dan diberi catatan.
 */
private const val LOCAL_MAX_TOKENS = 512

/**
 * Batas tunggu data dari server lokal. Pada streaming batas ini berlaku per potongan data, tetapi
 * potongan pertama baru datang setelah prompt selesai dibaca (lambat di CPU HP kelas bawah).
 */
private const val LOCAL_READ_TIMEOUT_MS = 300_000

class AiHttpClient {
  private val json = Json { ignoreUnknownKeys = true }

  /** Koneksi streaming yang sedang berjalan, supaya bisa diputus dari thread lain. */
  @Volatile
  private var activeConnection: HttpURLConnection? = null

  /** Klien agen terkelola Antigravity (Interactions API). Koneksi streaming-nya ikut bisa diputus lewat [cancelActiveRequest]. */
  private val antigravity = AiAntigravityClient(
    json = json,
    formatError = { status, body -> formatHttpError(status, body) },
    trackConnection = { activeConnection = it },
  )

  /**
   * Memutus permintaan streaming yang sedang berjalan. Saat koneksi putus, llama-server berhenti
   * menghitung jawaban, jadi tombol Hentikan benar-benar melepas CPU. Panggil dari thread latar belakang.
   */
  fun cancelActiveRequest() {
    activeConnection?.disconnect()
  }

  suspend fun generateCompletion(
    style: AiApiStyle,
    baseUrl: String,
    apiKey: String,
    model: String,
    systemPrompt: String,
    turns: List<AiConversationTurn>,
    tools: List<McpToolDefinition>,
    isLocalServer: Boolean = false,
    previousInteractionId: String = "",
    environmentId: String = "",
    onStatusUpdate: (String) -> Unit = {},
    onStream: ((AiStreamUpdate) -> Unit)? = null,
  ): AiCompletionResponse = withContext(Dispatchers.IO) {
    when (style) {
      AiApiStyle.ANTIGRAVITY -> antigravity.complete(
        baseUrl = baseUrl,
        apiKey = apiKey,
        agentOrModel = model,
        systemPrompt = systemPrompt,
        turns = turns,
        tools = tools,
        previousInteractionId = previousInteractionId,
        environmentId = environmentId,
        onStatusUpdate = onStatusUpdate,
        onStream = onStream,
      )
      AiApiStyle.GEMINI -> callGemini(baseUrl, apiKey, model, systemPrompt, turns, tools)
      AiApiStyle.OPENAI_COMPAT -> {
        val cancelled = { !isActive }
        try {
          callOpenAiCompat(baseUrl, apiKey, model, systemPrompt, turns, tools, isLocalServer, cancelled, onStream)
        } catch (ex: AiHttpException) {
          if (isLocalServer && tools.isNotEmpty() && ex.statusCode in listOf(400, 422, 500, 501)) {
            callOpenAiCompat(baseUrl, apiKey, model, systemPrompt, turns, emptyList(), isLocalServer, cancelled, onStream)
          } else {
            throw ex
          }
        }
      }
    }
  }

  /** Daftar berkas hasil kerja agen di sandbox Antigravity [environmentId]. */
  suspend fun listSandboxFiles(baseUrl: String, apiKey: String, environmentId: String): AiSandboxListing =
    withContext(Dispatchers.IO) { antigravity.listEnvironmentFiles(baseUrl, apiKey, environmentId) }

  /** Mengunduh satu berkas sandbox ke [out] (tidak ditutup); mengembalikan jumlah byte yang ditulis. */
  suspend fun downloadSandboxFile(
    baseUrl: String,
    apiKey: String,
    environmentId: String,
    path: String,
    out: OutputStream,
    maxBytes: Long = AI_SANDBOX_MAX_DOWNLOAD_BYTES,
  ): Long = withContext(Dispatchers.IO) {
    antigravity.downloadEnvironmentFile(baseUrl, apiKey, environmentId, path, out, maxBytes)
  }

  suspend fun testConnection(
    style: AiApiStyle,
    baseUrl: String,
    apiKey: String,
    model: String,
    isLocalServer: Boolean = false,
  ): AiConnectionTestResult {
    if (style == AiApiStyle.ANTIGRAVITY) {
      return withContext(Dispatchers.IO) { antigravity.testKey(baseUrl, apiKey, model) }
    }
    return try {
      val response = generateCompletion(
        style = style,
        baseUrl = baseUrl,
        apiKey = apiKey,
        model = model,
        systemPrompt = "Balas sangat singkat hanya dengan 'OK'.",
        turns = listOf(AiConversationTurn.User("Balas OK saja.")),
        tools = emptyList(),
        isLocalServer = isLocalServer,
      )
      val preview = response.text.trim().take(80).ifEmpty { "Terhubung" }
      AiConnectionTestResult(true, "Berhasil terhubung ($model): $preview")
    } catch (t: Throwable) {
      AiConnectionTestResult(false, t.message ?: "Gagal terhubung ke server AI.")
    }
  }

  private fun callGemini(
    baseUrl: String,
    apiKey: String,
    model: String,
    systemPrompt: String,
    turns: List<AiConversationTurn>,
    tools: List<McpToolDefinition>,
  ): AiCompletionResponse {
    val cleanBase = baseUrl.trimEnd('/')
    val encodedModel = URLEncoder.encode(model.trim(), "UTF-8")
    val endpoint = "$cleanBase/models/$encodedModel:generateContent"

    val contentsArray = buildJsonArray {
      turns.forEach { turn ->
        when (turn) {
          is AiConversationTurn.User -> {
            add(
              buildJsonObject {
                put("role", "user")
                put("parts", buildJsonArray { add(buildJsonObject { put("text", turn.text) }) })
              },
            )
          }
          is AiConversationTurn.Assistant -> {
            val parts = buildJsonArray {
              if (turn.text.isNotBlank()) {
                add(buildJsonObject { put("text", turn.text) })
              }
              turn.toolCalls.forEach { call ->
                add(
                  buildJsonObject {
                    putJsonObject("functionCall") {
                      put("name", call.toolName)
                      put("args", call.argumentsObject)
                    }
                  },
                )
              }
            }
            if (parts.isNotEmpty()) {
              add(
                buildJsonObject {
                  put("role", "model")
                  put("parts", parts)
                },
              )
            }
          }
          is AiConversationTurn.ToolResult -> {
            add(
              buildJsonObject {
                put("role", "user")
                put(
                  "parts",
                  buildJsonArray {
                    add(
                      buildJsonObject {
                        putJsonObject("functionResponse") {
                          put("name", turn.toolName)
                          putJsonObject("response") {
                            put("isError", turn.isError)
                            put("output", turn.output)
                          }
                        }
                      },
                    )
                  },
                )
              },
            )
          }
        }
      }
    }

    val bodyObj = buildJsonObject {
      put("contents", contentsArray)
      if (systemPrompt.isNotBlank()) {
        putJsonObject("systemInstruction") {
          put("parts", buildJsonArray { add(buildJsonObject { put("text", systemPrompt) }) })
        }
      }
      if (tools.isNotEmpty()) {
        put(
          "tools",
          buildJsonArray {
            add(
              buildJsonObject {
                put(
                  "functionDeclarations",
                  buildJsonArray {
                    tools.forEach { tool ->
                      add(
                        buildJsonObject {
                          put("name", tool.name)
                          put("description", tool.description)
                          put("parameters", sanitizeSchemaForGemini(tool.inputSchema))
                        },
                      )
                    }
                  },
                )
              },
            )
          },
        )
      }
    }

    val headers = buildMap {
      if (apiKey.isNotBlank()) put("x-goog-api-key", apiKey.trim())
    }
    val raw = postJson(endpoint, headers, json.encodeToString(JsonObject.serializer(), bodyObj))
    val root = json.parseToJsonElement(raw).jsonObject
    val candidates = root["candidates"] as? JsonArray
    val first = candidates?.firstOrNull() as? JsonObject
      ?: throw AiHttpException(500, "Respons Gemini kosong: $raw")
    val content = first["content"] as? JsonObject
    val parts = content?.get("parts") as? JsonArray ?: JsonArray(emptyList())

    val textBuilder = StringBuilder()
    val calls = mutableListOf<AiToolRequest>()
    parts.forEachIndexed { idx, partElem ->
      val partObj = partElem as? JsonObject ?: return@forEachIndexed
      val partText = (partObj["text"] as? JsonPrimitive)?.contentOrNull
      if (!partText.isNullOrEmpty()) {
        if (textBuilder.isNotEmpty()) textBuilder.append("\n")
        textBuilder.append(partText)
      }
      val fnCall = partObj["functionCall"] as? JsonObject
      if (fnCall != null) {
        val name = (fnCall["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val argsObj = (fnCall["args"] as? JsonObject) ?: JsonObject(emptyMap())
        if (name.isNotEmpty()) {
          calls.add(
            AiToolRequest(
              callId = "gemini_${System.currentTimeMillis()}_$idx",
              toolName = name,
              argumentsJson = json.encodeToString(JsonObject.serializer(), argsObj),
              argumentsObject = argsObj,
            ),
          )
        }
      }
    }
    return AiCompletionResponse(textBuilder.toString(), calls)
  }

  private fun callOpenAiCompat(
    baseUrl: String,
    apiKey: String,
    model: String,
    systemPrompt: String,
    turns: List<AiConversationTurn>,
    tools: List<McpToolDefinition>,
    isLocalServer: Boolean,
    isCancelled: () -> Boolean = { false },
    onStream: ((AiStreamUpdate) -> Unit)? = null,
  ): AiCompletionResponse {
    val cleanBase = baseUrl.trimEnd('/')
    val endpoint = if (cleanBase.endsWith("/chat/completions")) cleanBase else "$cleanBase/chat/completions"
    // Streaming hanya untuk server lokal tanpa alat: delta pemanggilan alat tidak dirakit di sini.
    val useStream = isLocalServer && tools.isEmpty()

    val messagesArray = buildJsonArray {
      if (systemPrompt.isNotBlank()) {
        add(
          buildJsonObject {
            put("role", "system")
            put("content", systemPrompt)
          },
        )
      }
      turns.forEach { turn ->
        when (turn) {
          is AiConversationTurn.User -> {
            add(
              buildJsonObject {
                put("role", "user")
                put("content", turn.text)
              },
            )
          }
          is AiConversationTurn.Assistant -> {
            add(
              buildJsonObject {
                put("role", "assistant")
                put("content", turn.text)
                if (turn.toolCalls.isNotEmpty()) {
                  put(
                    "tool_calls",
                    buildJsonArray {
                      turn.toolCalls.forEach { call ->
                        add(
                          buildJsonObject {
                            put("id", call.callId)
                            put("type", "function")
                            putJsonObject("function") {
                              put("name", call.toolName)
                              put("arguments", call.argumentsJson)
                            }
                          },
                        )
                      }
                    },
                  )
                }
              },
            )
          }
          is AiConversationTurn.ToolResult -> {
            add(
              buildJsonObject {
                put("role", "tool")
                put("tool_call_id", turn.callId)
                put("content", turn.output)
              },
            )
          }
        }
      }
    }

    val bodyObj = buildJsonObject {
      put("model", model.ifBlank { "local-model" })
      put("messages", messagesArray)
      put("temperature", if (isLocalServer) 0.4 else 0.3)
      if (isLocalServer) {
        put("max_tokens", LOCAL_MAX_TOKENS)
        // Model yang "berpikir" dulu (misalnya Qwen3) membuang token dan waktu di HP; matikan.
        // Model tanpa pengaturan ini mengabaikannya.
        putJsonObject("chat_template_kwargs") {
          put("enable_thinking", false)
        }
      }
      if (useStream) {
        put("stream", true)
      }
      if (tools.isNotEmpty()) {
        put(
          "tools",
          buildJsonArray {
            tools.forEach { tool ->
              add(
                buildJsonObject {
                  put("type", "function")
                  putJsonObject("function") {
                    put("name", tool.name)
                    put("description", tool.description)
                    put("parameters", tool.inputSchema)
                  }
                },
              )
            }
          },
        )
      }
    }

    val headers = buildMap {
      if (apiKey.isNotBlank()) {
        put("Authorization", "Bearer ${apiKey.trim()}")
      }
      if (cleanBase.contains("openrouter.ai")) {
        put("HTTP-Referer", "https://cyberorg.local")
        put("X-Title", "Cyberorg AI")
      }
    }
    if (useStream) {
      return streamChatCompletion(
        url = endpoint,
        headers = headers,
        jsonBody = json.encodeToString(JsonObject.serializer(), bodyObj),
        readTimeoutMs = LOCAL_READ_TIMEOUT_MS,
        isCancelled = isCancelled,
        onUpdate = onStream,
      )
    }
    val raw = postJson(
      url = endpoint,
      headers = headers,
      jsonBody = json.encodeToString(JsonObject.serializer(), bodyObj),
      readTimeoutMs = if (isLocalServer) LOCAL_READ_TIMEOUT_MS else 90_000,
    )
    val root = json.parseToJsonElement(raw).jsonObject
    val choices = root["choices"] as? JsonArray
    val firstChoice = choices?.firstOrNull() as? JsonObject
      ?: throw AiHttpException(500, "Respons API tidak memiliki choices.")
    val msg = firstChoice["message"] as? JsonObject ?: JsonObject(emptyMap())
    val rawContentText = (msg["content"] as? JsonPrimitive)?.contentOrNull.orEmpty()
    val finishReason = (firstChoice["finish_reason"] as? JsonPrimitive)?.contentOrNull
    val contentText = if (isLocalServer && finishReason == "length") {
      rawContentText.trimEnd() + LOCAL_TRUNCATED_NOTE
    } else {
      rawContentText
    }
    val rawCalls = msg["tool_calls"] as? JsonArray ?: JsonArray(emptyList())

    val calls = rawCalls.mapIndexedNotNull { idx, callElem ->
      val callObj = callElem as? JsonObject ?: return@mapIndexedNotNull null
      val callId = (callObj["id"] as? JsonPrimitive)?.contentOrNull ?: "call_${System.currentTimeMillis()}_$idx"
      val fnObj = callObj["function"] as? JsonObject ?: return@mapIndexedNotNull null
      val name = (fnObj["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
      if (name.isEmpty()) return@mapIndexedNotNull null
      val argsStr = (fnObj["arguments"] as? JsonPrimitive)?.contentOrNull ?: "{}"
      val parsedArgs = runCatching { json.parseToJsonElement(argsStr).jsonObject }
        .getOrElse { JsonObject(emptyMap()) }
      AiToolRequest(
        callId = callId,
        toolName = name,
        argumentsJson = argsStr,
        argumentsObject = parsedArgs,
      )
    }

    return AiCompletionResponse(contentText, calls)
  }

  /**
   * Memanggil /chat/completions dengan stream=true (SSE) dan merangkai jawabannya. Batas tunggu
   * berlaku per potongan data, jadi jawaban panjang yang terus mengalir tidak terpotong. Koneksi
   * disimpan di [activeConnection] supaya [cancelActiveRequest] bisa memutusnya.
   */
  private fun streamChatCompletion(
    url: String,
    headers: Map<String, String>,
    jsonBody: String,
    readTimeoutMs: Int,
    isCancelled: () -> Boolean,
    onUpdate: ((AiStreamUpdate) -> Unit)?,
  ): AiCompletionResponse {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
      requestMethod = "POST"
      connectTimeout = 20_000
      readTimeout = readTimeoutMs
      doOutput = true
      setRequestProperty("Content-Type", "application/json; charset=utf-8")
      setRequestProperty("Accept", "text/event-stream")
      headers.forEach { (k, v) -> setRequestProperty(k, v) }
    }
    activeConnection = conn
    return try {
      conn.outputStream.use { os ->
        os.write(jsonBody.toByteArray(Charsets.UTF_8))
      }
      val code = conn.responseCode
      if (code !in 200..299) {
        val errorText = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        throw AiHttpException(code, formatHttpError(code, errorText))
      }

      val text = StringBuilder()
      var events = 0
      var finishReason: String? = null
      var serverTokensPerSecond = 0.0
      var serverTokens = 0
      conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
        while (!isCancelled()) {
          val line = reader.readLine() ?: break
          if (!line.startsWith("data:")) continue
          val payload = line.removePrefix("data:").trim()
          if (payload.isEmpty()) continue
          if (payload == "[DONE]") break
          val event = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: continue

          val errorObj = event["error"] as? JsonObject
          if (errorObj != null) {
            throw AiHttpException(
              500,
              (errorObj["message"] as? JsonPrimitive)?.contentOrNull ?: "Server lokal mengirim error.",
            )
          }

          val choice = (event["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
          if (choice != null) {
            val delta = choice["delta"] as? JsonObject
            val piece = (delta?.get("content") as? JsonPrimitive)?.contentOrNull.orEmpty()
            val thought = (delta?.get("reasoning_content") as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (piece.isNotEmpty() || thought.isNotEmpty()) {
              events++
              text.append(piece)
              onUpdate?.invoke(AiStreamUpdate(text.toString(), events))
            }
            val reason = (choice["finish_reason"] as? JsonPrimitive)?.contentOrNull
            if (!reason.isNullOrBlank()) finishReason = reason
          }

          val timings = event["timings"] as? JsonObject
          if (timings != null) {
            serverTokensPerSecond =
              (timings["predicted_per_second"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
                ?: serverTokensPerSecond
            serverTokens =
              (timings["predicted_n"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: serverTokens
          }
        }
      }

      val rawText = text.toString()
      AiCompletionResponse(
        text = if (finishReason == "length") rawText.trimEnd() + LOCAL_TRUNCATED_NOTE else rawText,
        toolCalls = emptyList(),
        tokensPerSecond = serverTokensPerSecond,
        generatedTokens = if (serverTokens > 0) serverTokens else events,
      )
    } catch (timeout: java.net.SocketTimeoutException) {
      throw AiHttpException(
        0,
        "Server lokal tidak mengirim data selama ${readTimeoutMs / 60_000} menit. " +
          "Model mungkin terlalu berat untuk perangkat ini; coba model yang lebih kecil.",
      )
    } catch (ioe: IOException) {
      throw AiHttpException(0, "Gagal terhubung ke server AI: ${ioe.message ?: "jaringan tidak tersedia"}")
    } finally {
      if (activeConnection === conn) activeConnection = null
      conn.disconnect()
    }
  }

  private fun getJson(url: String, headers: Map<String, String>): String {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
      requestMethod = "GET"
      connectTimeout = 20_000
      readTimeout = 30_000
      setRequestProperty("Accept", "application/json")
      headers.forEach { (k, v) -> setRequestProperty(k, v) }
    }
    return try {
      val code = conn.responseCode
      val stream = if (code in 200..299) conn.inputStream else conn.errorStream
      val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
      if (code !in 200..299) {
        throw AiHttpException(code, formatHttpError(code, responseText))
      }
      responseText
    } catch (ioe: IOException) {
      throw AiHttpException(0, "Gagal terhubung ke server AI: ${ioe.message ?: "jaringan tidak tersedia"}")
    } finally {
      conn.disconnect()
    }
  }

  private fun postJson(
    url: String,
    headers: Map<String, String>,
    jsonBody: String,
    readTimeoutMs: Int = 90_000,
  ): String {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
      requestMethod = "POST"
      connectTimeout = 20_000
      readTimeout = readTimeoutMs
      doOutput = true
      setRequestProperty("Content-Type", "application/json; charset=utf-8")
      setRequestProperty("Accept", "application/json")
      headers.forEach { (k, v) -> setRequestProperty(k, v) }
    }
    return try {
      conn.outputStream.use { os ->
        os.write(jsonBody.toByteArray(Charsets.UTF_8))
      }
      val code = conn.responseCode
      val stream = if (code in 200..299) conn.inputStream else conn.errorStream
      val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
      if (code !in 200..299) {
        throw AiHttpException(code, formatHttpError(code, responseText))
      }
      responseText
    } catch (ioe: IOException) {
      throw AiHttpException(0, "Gagal terhubung ke server AI: ${ioe.message ?: "jaringan tidak tersedia"}")
    } finally {
      conn.disconnect()
    }
  }

  private fun formatHttpError(statusCode: Int, body: String): String {
    val parsedMessage = runCatching {
      val root = json.parseToJsonElement(body).jsonObject
      val errObj = root["error"] as? JsonObject
      (errObj?.get("message") as? JsonPrimitive)?.contentOrNull
        ?: (root["message"] as? JsonPrimitive)?.contentOrNull
    }.getOrNull()

    return when (statusCode) {
      401, 403 -> "Autentikasi ditolak ($statusCode). Periksa API Key Anda.${if (!parsedMessage.isNullOrBlank()) "\n$parsedMessage" else ""}"
      404 -> "Model atau endpoint tidak ditemukan (404).${if (!parsedMessage.isNullOrBlank()) "\n$parsedMessage" else ""}"
      429 -> "Rate limit / kuota API tercapai (429). Tunggu sebentar atau ganti model/provider.${if (!parsedMessage.isNullOrBlank()) "\n$parsedMessage" else ""}"
      else -> "HTTP $statusCode: ${parsedMessage ?: body.take(260)}"
    }
  }
}

class AiHttpException(
  val statusCode: Int,
  override val message: String,
) : Exception(message)

/** Membuang kata kunci skema yang ditolak Gemini/Antigravity (additionalProperties, $schema). */
internal fun sanitizeSchemaForGemini(element: JsonElement): JsonElement {
  return when (element) {
    is JsonObject -> buildJsonObject {
      element.forEach { (key, value) ->
        if (key != "additionalProperties" && key != "\$schema") {
          put(key, sanitizeSchemaForGemini(value))
        }
      }
    }
    is JsonArray -> buildJsonArray {
      element.forEach { add(sanitizeSchemaForGemini(it)) }
    }
    else -> element
  }
}
