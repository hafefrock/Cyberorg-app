package io.github.hafefrock.mcpbase.ai

import io.github.hafefrock.mcpbase.apps.McpToolDefinition
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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

private const val AG_DEFAULT_AGENT = "antigravity-preview-09-2026"

/** Revisi API yang diminta dokumentasi Google untuk permintaan streaming (header Api-Revision). */
private const val AG_STREAM_REVISION = "2026-05-20"

/** Batas total menunggu satu tugas agen. Tugas riset/analisis di sandbox bisa makan beberapa menit. */
private const val AG_MAX_WAIT_MS = 30L * 60L * 1000L

private const val AG_POLL_FAST_MS = 2_000L
private const val AG_POLL_SLOW_MS = 4_000L

/** Batas diam pada koneksi streaming. Setelah itu aplikasi beralih ke polling (agen tetap berjalan). */
private const val AG_STREAM_READ_TIMEOUT_MS = 120_000

/** Status akhir sebuah interaksi; status lain (in_progress dan sejenisnya) berarti masih berjalan. */
private val AG_TERMINAL_STATUSES = setOf(
  "completed",
  "failed",
  "cancelled",
  "incomplete",
  "requires_action",
  "requires_continuation",
)

/** Panjang maksimum ringkasan kode/hasil satu langkah agen yang disimpan di riwayat chat. */
private const val AG_STEP_TEXT_LIMIT = 600

/** Kesalahan yang bukan salah bentuk permintaan streaming, jadi mengulang tanpa streaming tidak menolong. */
private val AG_NO_RETRY_STATUSES = setOf(401, 403, 429)

/** Folder kerja agen di sandbox; berkas buatan agen biasanya ada di sini. */
private const val AG_WORKSPACE_DIR = "workspace"

/** Paling banyak berkas yang ditampilkan di daftar berkas sandbox. */
private const val AG_MAX_LISTED_FILES = 100

/** Folder bawaan alat/paket yang bukan hasil kerja agen, disembunyikan dari daftar berkas. */
private val AG_HIDDEN_DIRS = setOf("node_modules", "__pycache__", "site-packages", "venv")

private const val AG_SANDBOX_GONE =
  "Sandbox tidak ditemukan. Google menyimpan sandbox sekitar 7 hari sejak terakhir aktif, lalu menghapusnya. " +
    "Kirim pesan baru ke Antigravity untuk membuat sandbox baru."

private const val AG_FILE_GONE =
  "Berkas tidak ditemukan di sandbox. Mungkin sudah dihapus agen atau sandbox sudah dibersihkan Google. " +
    "Muat ulang daftar berkas lalu coba lagi."

private const val AG_INCOMPLETE_NOTE =
  "\n\n_(Agen berhenti sebelum selesai karena batas token atau waktu. Ketik “lanjutkan” untuk meneruskan.)_"

/**
 * Klien untuk agen terkelola Google Antigravity lewat Interactions API
 * (POST /v1beta/interactions). Sandbox cloud dipakai ulang antar pesan lewat `environment`,
 * jalannya agen dipantau lewat streaming (SSE) atau polling, dan agen dibatalkan di sisi Google
 * saat pengguna menekan Hentikan.
 */
internal class AiAntigravityClient(
  private val json: Json,
  private val formatError: (Int, String) -> String,
  private val trackConnection: (HttpURLConnection?) -> Unit,
) {

  /** Satu tingkat bentuk permintaan; makin ke bawah makin sedikit yang dikirim (cadangan bila API menolak). */
  private class AgLevel(
    val useEnvId: Boolean,
    val useSystemInstruction: Boolean,
    val useTools: Boolean,
    val usePrevious: Boolean,
  )

  private class AgParams(
    val targetId: String,
    val isManagedAgent: Boolean,
    val systemPrompt: String,
    val latestUserText: String,
    val latestImages: List<AiImagePart>,
    val toolResults: List<AiConversationTurn.ToolResult>,
    val tools: List<McpToolDefinition>,
    val previousInteractionId: String,
    val environmentId: String,
  )

  private class AgStart(
    val interactionId: String,
    val root: JsonObject?,
    val environmentId: String,
  )

  suspend fun complete(
    baseUrl: String,
    apiKey: String,
    agentOrModel: String,
    systemPrompt: String,
    turns: List<AiConversationTurn>,
    tools: List<McpToolDefinition>,
    previousInteractionId: String,
    environmentId: String,
    onStatusUpdate: (String) -> Unit,
    onStream: ((AiStreamUpdate) -> Unit)?,
  ): AiCompletionResponse {
    val cleanBase = baseUrl.trimEnd('/')
    val endpoint = "$cleanBase/interactions"
    val targetId = agentOrModel.trim().ifEmpty { AG_DEFAULT_AGENT }
    val isManagedAgent = targetId.contains("antigravity", ignoreCase = true)
    val headers: Map<String, String> = buildMap {
      if (apiKey.isNotBlank()) put("x-goog-api-key", apiKey.trim())
    }

    val toolResults = collectTrailingToolResults(turns)
    val latestUser = turns.lastOrNull { it is AiConversationTurn.User } as? AiConversationTurn.User
    val latestUserText = latestUser?.text.orEmpty()
    val params = AgParams(
      targetId = targetId,
      isManagedAgent = isManagedAgent,
      systemPrompt = systemPrompt,
      latestUserText = latestUserText,
      latestImages = latestUser?.images.orEmpty(),
      toolResults = toolResults,
      tools = tools,
      previousInteractionId = previousInteractionId,
      environmentId = environmentId,
    )

    val job = coroutineContext[Job]
    val isCancelled: () -> Boolean = { job?.isActive == false }
    var interactionId = ""

    try {
      // 1. Mulai interaksi. Streaming dicoba dulu; bila gagal, diulang tanpa streaming. Bila API menolak
      //    bentuk permintaan (400/404), dicoba bentuk yang lebih sederhana.
      val levels = buildLevels(
        hasEnvironment = environmentId.isNotBlank(),
        canDropPrevious = toolResults.isEmpty() && previousInteractionId.isNotBlank(),
      )
      var useStream = isManagedAgent && onStream != null
      var levelIndex = 0
      var started: AgStart? = null
      var failure: AiHttpException? = null
      while (started == null && levelIndex < levels.size) {
        val level = levels[levelIndex]
        val sentEnvironment = if (level.useEnvId) environmentId else ""
        try {
          started = if (useStream && onStream != null) {
            startStreaming(
              url = endpoint,
              headers = headers,
              jsonBody = encode(buildPayload(level, params, stream = true)),
              sentEnvironment = sentEnvironment,
              isCancelled = isCancelled,
              onStatusUpdate = onStatusUpdate,
              onStream = onStream,
            )
          } else {
            startPlain(
              url = endpoint,
              headers = headers,
              jsonBody = encode(buildPayload(level, params, stream = false)),
              sentEnvironment = sentEnvironment,
            )
          }
        } catch (ex: AiHttpException) {
          coroutineContext.ensureActive()
          failure = ex
          if (useStream && ex.statusCode !in AG_NO_RETRY_STATUSES) {
            useStream = false
            levelIndex = 0
          } else if (ex.statusCode == 400 || ex.statusCode == 404) {
            levelIndex++
            onStatusUpdate("Menyesuaikan permintaan ke Antigravity…")
          } else {
            throw ex
          }
        }
      }
      val begin = started ?: throw (failure ?: AiHttpException(500, "Antigravity tidak merespons."))
      interactionId = begin.interactionId

      // 2. Tunggu sampai selesai (atau butuh tindakan). Stream yang terputus pun aman: agen berjalan di
      //    latar belakang di sisi Google, jadi hasilnya tinggal diambil.
      val pollUrl = "$cleanBase/interactions/${URLEncoder.encode(interactionId, "UTF-8")}"
      var root: JsonObject? = begin.root
      var status = if (root != null) statusOf(root) else ""
      val waitStartedAt = System.currentTimeMillis()
      var pollErrors = 0
      while (root == null || status !in AG_TERMINAL_STATUSES) {
        coroutineContext.ensureActive()
        val elapsed = System.currentTimeMillis() - waitStartedAt
        if (elapsed > AG_MAX_WAIT_MS) {
          withContext(NonCancellable + Dispatchers.IO) {
            cancelRemote(cleanBase, headers, interactionId)
          }
          throw AiHttpException(
            408,
            "Antigravity belum selesai setelah ${AG_MAX_WAIT_MS / 60_000L} menit, jadi dihentikan. " +
              "Coba pecah tugasnya menjadi bagian yang lebih kecil.",
          )
        }
        if (root != null) {
          onStatusUpdate(progressText(root, elapsed))
          delay(if (elapsed < 60_000L) AG_POLL_FAST_MS else AG_POLL_SLOW_MS)
        }
        try {
          val polled = parseObject(getJson(pollUrl, headers))
          root = polled
          status = statusOf(polled)
          pollErrors = 0
        } catch (ex: AiHttpException) {
          coroutineContext.ensureActive()
          pollErrors++
          // Gangguan jaringan atau server sesaat tidak boleh menggagalkan tugas yang sedang berjalan.
          if (pollErrors > 5 || ex.statusCode == 400 || ex.statusCode == 401 || ex.statusCode == 403) throw ex
          delay(AG_POLL_FAST_MS)
        }
      }

      val finalRoot = root ?: throw AiHttpException(500, "Respons Antigravity kosong.")
      if (status == "failed") {
        throw AiHttpException(500, errorMessage(finalRoot) ?: "Interaksi Antigravity gagal.")
      }

      val resolvedEnvironment = (finalRoot["environment_id"] as? JsonPrimitive)?.contentOrNull
        ?.takeIf { it.isNotBlank() }
        ?: begin.environmentId
      val response = parseResponse(
        root = finalRoot,
        status = status,
        interactionId = interactionId,
        environmentId = resolvedEnvironment,
        declaredToolNames = tools.map { it.name }.toSet(),
      )
      if (status == "cancelled" && response.text.isBlank() && response.toolCalls.isEmpty()) {
        throw AiHttpException(499, "Interaksi Antigravity dibatalkan.")
      }
      return response
    } catch (ce: CancellationException) {
      // Hentikan agen di sisi Google juga; kalau tidak, ia tetap bekerja dan menghabiskan kuota.
      if (interactionId.isNotBlank()) {
        withContext(NonCancellable + Dispatchers.IO) {
          cancelRemote(cleanBase, headers, interactionId)
        }
      }
      throw ce
    }
  }

  /** Memeriksa API Key tanpa menjalankan agen (menjalankan agen hanya untuk uji koneksi terlalu mahal dan lama). */
  fun testKey(baseUrl: String, apiKey: String, agent: String): AiConnectionTestResult {
    if (apiKey.isBlank()) return AiConnectionTestResult(false, "API Key belum diisi.")
    return try {
      getJson("${baseUrl.trimEnd('/')}/models?pageSize=1", mapOf("x-goog-api-key" to apiKey.trim()))
      AiConnectionTestResult(
        true,
        "API Key valid. Agen ${agent.ifBlank { AG_DEFAULT_AGENT }} dijalankan di sandbox cloud Google " +
          "saat Anda mengirim pesan pertama.",
      )
    } catch (ex: AiHttpException) {
      AiConnectionTestResult(false, ex.message)
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Membangun permintaan
  // ---------------------------------------------------------------------------------------------

  private fun buildLevels(hasEnvironment: Boolean, canDropPrevious: Boolean): List<AgLevel> {
    val levels = mutableListOf(
      AgLevel(useEnvId = true, useSystemInstruction = true, useTools = true, usePrevious = true),
    )
    // Sandbox lama bisa sudah dihapus (idle 7 hari): lanjutkan percakapan di sandbox baru.
    if (hasEnvironment) {
      levels.add(AgLevel(useEnvId = false, useSystemInstruction = true, useTools = true, usePrevious = true))
    }
    levels.add(AgLevel(useEnvId = false, useSystemInstruction = false, useTools = false, usePrevious = true))
    // Terakhir: percakapan baru sama sekali (ID interaksi lama mungkin sudah tidak berlaku).
    if (canDropPrevious) {
      levels.add(AgLevel(useEnvId = false, useSystemInstruction = false, useTools = false, usePrevious = false))
    }
    return levels
  }

  private fun buildPayload(level: AgLevel, p: AgParams, stream: Boolean): JsonObject = buildJsonObject {
    if (p.isManagedAgent) {
      put("agent", p.targetId)
      // `environment` berisi "remote" (sandbox baru) atau ID sandbox yang sudah ada (file dan paket
      // dipakai ulang). Tidak ada field `environment_id` pada permintaan.
      put(
        "environment",
        if (level.useEnvId && p.environmentId.isNotBlank()) p.environmentId else "remote",
      )
      put("background", true)
    } else {
      put("model", p.targetId)
    }
    if (stream) {
      put("stream", true)
    }

    val continuing = level.usePrevious && p.previousInteractionId.isNotBlank()
    if (continuing) {
      put("previous_interaction_id", p.previousInteractionId)
    }
    if (level.useSystemInstruction && p.systemPrompt.isNotBlank()) {
      put("system_instruction", p.systemPrompt)
    }

    if (p.toolResults.isNotEmpty()) {
      put(
        "input",
        buildJsonArray {
          p.toolResults.forEach { tr ->
            add(
              buildJsonObject {
                put("type", "function_result")
                put("name", tr.toolName)
                put("call_id", tr.callId)
                put(
                  "result",
                  buildJsonArray {
                    add(
                      buildJsonObject {
                        put("type", "text")
                        put("text", tr.output)
                      },
                    )
                  },
                )
                if (tr.isError) {
                  put("is_error", true)
                }
              },
            )
          }
        },
      )
    } else {
      val embedSystem = !level.useSystemInstruction && !continuing && p.systemPrompt.isNotBlank()
      val userText = if (embedSystem) {
        "[Instruksi Sistem Cyberorg]\n${p.systemPrompt}\n\n[Permintaan Pengguna]\n${p.latestUserText}"
      } else {
        p.latestUserText
      }
      if (p.latestImages.isEmpty()) {
        put("input", userText)
      } else {
        // Pesan dengan gambar: daftar bagian konten (teks lalu gambar base64).
        put(
          "input",
          buildJsonArray {
            add(
              buildJsonObject {
                put("type", "text")
                put("text", userText)
              },
            )
            p.latestImages.forEach { image ->
              add(
                buildJsonObject {
                  put("type", "image")
                  put("data", image.base64)
                  put("mime_type", image.mimeType)
                },
              )
            }
          },
        )
      }
    }

    if (level.useTools && p.tools.isNotEmpty()) {
      put(
        "tools",
        buildJsonArray {
          if (p.isManagedAgent) {
            // Daftar `tools` yang diberikan menggantikan alat bawaan agen. Sebut ulang supaya agen tetap
            // bisa menjalankan kode, mencari web, dan membaca halaman selain memakai alat MCP Cyberorg.
            add(buildJsonObject { put("type", "code_execution") })
            add(buildJsonObject { put("type", "google_search") })
            add(buildJsonObject { put("type", "url_context") })
          }
          p.tools.forEach { tool ->
            add(
              buildJsonObject {
                put("type", "function")
                put("name", tool.name)
                put("description", tool.description)
                put("parameters", sanitizeSchemaForGemini(tool.inputSchema))
              },
            )
          }
        },
      )
    }
  }

  private fun collectTrailingToolResults(turns: List<AiConversationTurn>): List<AiConversationTurn.ToolResult> {
    val results = mutableListOf<AiConversationTurn.ToolResult>()
    for (i in turns.lastIndex downTo 0) {
      val t = turns[i]
      if (t is AiConversationTurn.ToolResult) {
        results.add(0, t)
      } else {
        break
      }
    }
    return results
  }

  // ---------------------------------------------------------------------------------------------
  // Memulai interaksi: tanpa streaming dan dengan streaming (SSE)
  // ---------------------------------------------------------------------------------------------

  private fun startPlain(
    url: String,
    headers: Map<String, String>,
    jsonBody: String,
    sentEnvironment: String,
  ): AgStart {
    val root = parseObject(postJson(url, headers, jsonBody, readTimeoutMs = 120_000))
    val id = (root["id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
    if (id.isBlank()) {
      throw AiHttpException(500, "Respons Antigravity tidak memuat ID interaksi.")
    }
    val env = (root["environment_id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
      ?: sentEnvironment
    return AgStart(id, root, env)
  }

  private fun startStreaming(
    url: String,
    headers: Map<String, String>,
    jsonBody: String,
    sentEnvironment: String,
    isCancelled: () -> Boolean,
    onStatusUpdate: (String) -> Unit,
    onStream: (AiStreamUpdate) -> Unit,
  ): AgStart {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
      requestMethod = "POST"
      connectTimeout = 20_000
      readTimeout = AG_STREAM_READ_TIMEOUT_MS
      doOutput = true
      setRequestProperty("Content-Type", "application/json; charset=utf-8")
      setRequestProperty("Accept", "text/event-stream")
      setRequestProperty("Api-Revision", AG_STREAM_REVISION)
      headers.forEach { (k, v) -> setRequestProperty(k, v) }
    }
    trackConnection(conn)

    var interactionId = ""
    var environmentId = ""
    return try {
      conn.outputStream.use { os ->
        os.write(jsonBody.toByteArray(Charsets.UTF_8))
      }
      val code = conn.responseCode
      if (code !in 200..299) {
        val errorText = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        throw AiHttpException(code, formatError(code, errorText))
      }

      val stepTypes = HashMap<Int, String>()
      val stepTexts = HashMap<Int, StringBuilder>()
      var deltas = 0
      var sseEvent = ""
      try {
        conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
          while (!isCancelled()) {
            val line = reader.readLine() ?: break
            if (line.startsWith("event:")) {
              sseEvent = line.removePrefix("event:").trim()
              continue
            }
            if (!line.startsWith("data:")) continue
            val payload = line.removePrefix("data:").trim()
            if (payload.isEmpty()) continue
            if (payload == "[DONE]") break
            val event = try {
              json.parseToJsonElement(payload).jsonObject
            } catch (e: IllegalArgumentException) {
              continue
            }
            val type = (event["event_type"] as? JsonPrimitive)?.contentOrNull ?: sseEvent

            when (type) {
              "interaction.created", "interaction.status_update", "interaction.completed" -> {
                val inter = event["interaction"] as? JsonObject ?: event
                val id = (inter["id"] as? JsonPrimitive)?.contentOrNull
                  ?: (event["interaction_id"] as? JsonPrimitive)?.contentOrNull
                if (!id.isNullOrBlank()) interactionId = id
                val env = (inter["environment_id"] as? JsonPrimitive)?.contentOrNull
                if (!env.isNullOrBlank()) environmentId = env
              }
              "step.start" -> {
                val index = (event["index"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: -1
                val step = event["step"] as? JsonObject
                val stepType = (step?.get("type") as? JsonPrimitive)?.contentOrNull.orEmpty()
                stepTypes[index] = stepType
                onStatusUpdate("Antigravity: ${stepLabel(stepType)}…")
              }
              "step.delta" -> {
                val index = (event["index"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: -1
                val delta = event["delta"] as? JsonObject
                val deltaType = (delta?.get("type") as? JsonPrimitive)?.contentOrNull
                val piece = (delta?.get("text") as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (deltaType == "text" && piece.isNotEmpty()) {
                  val buffer = stepTexts.getOrPut(index) { StringBuilder() }
                  buffer.append(piece)
                  deltas++
                  // Layar menampilkan pesan yang sedang ditulis agen (langkah teks terbaru).
                  onStream(AiStreamUpdate(buffer.toString(), deltas))
                }
              }
              "error" -> {
                val err = event["error"] as? JsonObject
                val message = (err?.get("message") as? JsonPrimitive)?.contentOrNull
                  ?: "Antigravity mengirim error."
                // Sebelum ID diketahui permintaan benar-benar gagal; sesudahnya agen mungkin masih jalan.
                if (interactionId.isBlank()) throw AiHttpException(500, message)
              }
            }
          }
        }
      } catch (timeout: SocketTimeoutException) {
        if (interactionId.isBlank()) {
          throw AiHttpException(0, "Antigravity tidak mengirim data. Periksa koneksi internet.")
        }
      } catch (ioe: IOException) {
        if (interactionId.isBlank() && !isCancelled()) {
          throw AiHttpException(0, "Gagal terhubung ke Antigravity: ${ioe.message ?: "jaringan tidak tersedia"}")
        }
      }

      if (interactionId.isBlank() && !isCancelled()) {
        throw AiHttpException(500, "Stream Antigravity berakhir tanpa ID interaksi.")
      }
      AgStart(interactionId, null, environmentId.ifBlank { sentEnvironment })
    } catch (timeout: SocketTimeoutException) {
      throw AiHttpException(0, "Antigravity tidak merespons. Periksa koneksi internet.")
    } catch (ioe: IOException) {
      throw AiHttpException(0, "Gagal terhubung ke Antigravity: ${ioe.message ?: "jaringan tidak tersedia"}")
    } finally {
      trackConnection(null)
      conn.disconnect()
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Membaca hasil
  // ---------------------------------------------------------------------------------------------

  private fun parseResponse(
    root: JsonObject,
    status: String,
    interactionId: String,
    environmentId: String,
    declaredToolNames: Set<String>,
  ): AiCompletionResponse {
    val steps = (root["steps"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    var text = ""
    val toolCalls = mutableListOf<AiToolRequest>()
    var agentSteps: List<AiAgentStep> = emptyList()

    if (steps.isNotEmpty()) {
      // Panggilan fungsi yang belum dijawab (tidak ada function_result dengan call_id yang sama).
      val answered = HashSet<String>()
      steps.forEach { step ->
        if (stepType(step) == "function_result") {
          (step["call_id"] as? JsonPrimitive)?.contentOrNull?.let { answered.add(it) }
        }
      }
      steps.forEachIndexed { index, step ->
        if (stepType(step) == "function_call") {
          val callId = (step["id"] as? JsonPrimitive)?.contentOrNull
            ?: (step["call_id"] as? JsonPrimitive)?.contentOrNull
            ?: "ag_call_${System.currentTimeMillis()}_$index"
          val name = (step["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
          // Hanya alat yang kita deklarasikan yang dijalankan di HP. Panggilan fungsi lain (misalnya alat
          // berkas milik sandbox) dikerjakan agen sendiri dan hanya ditampilkan sebagai langkah.
          if (name.isNotEmpty() && callId !in answered && name in declaredToolNames) {
            val args = argumentsOf(step)
            toolCalls.add(
              AiToolRequest(
                callId = callId,
                toolName = name,
                argumentsJson = json.encodeToString(JsonObject.serializer(), args),
                argumentsObject = args,
              ),
            )
          }
        }
      }

      agentSteps = buildAgentSteps(steps, declaredToolNames)

      // Jawaban = pesan terakhir agen: langkah teks berurutan di ujung daftar, melewati panggilan alat
      // yang menunggu dan pikiran. Catatan perantara agen (sebelum menjalankan kode dan sebagainya)
      // tidak ikut menjadi jawaban.
      var i = steps.lastIndex
      while (i >= 0 && stepType(steps[i]).let { it == "function_call" || it == "thought" }) i--
      val parts = ArrayDeque<String>()
      while (i >= 0) {
        val type = stepType(steps[i])
        if (type == "model_output") {
          val piece = stepText(steps[i])
          if (piece.isNotBlank()) parts.addFirst(piece)
        } else if (type != "thought") {
          break
        }
        i--
      }
      text = parts.joinToString("\n\n")
      if (text.isBlank()) {
        // Tidak ada pesan di ujung (misalnya berhenti di tengah kerja): pakai pesan teks terakhir yang ada.
        text = steps.asReversed().asSequence()
          .filter { stepType(it) == "model_output" }
          .map { stepText(it) }
          .firstOrNull { it.isNotBlank() }
          .orEmpty()
      }
    } else {
      // Format lama: field `outputs`.
      val outputs = (root["outputs"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
      val pieces = mutableListOf<String>()
      outputs.forEachIndexed { index, item ->
        when (stepType(item)) {
          "text" -> (item["text"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { pieces.add(it.trim()) }
          "model_output" -> stepText(item).takeIf { it.isNotBlank() }?.let { pieces.add(it) }
          "function_call" -> {
            val callId = (item["id"] as? JsonPrimitive)?.contentOrNull
              ?: (item["call_id"] as? JsonPrimitive)?.contentOrNull
              ?: "ag_call_${System.currentTimeMillis()}_$index"
            val name = (item["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (name.isNotEmpty() && name in declaredToolNames) {
              val args = argumentsOf(item)
              toolCalls.add(
                AiToolRequest(
                  callId = callId,
                  toolName = name,
                  argumentsJson = json.encodeToString(JsonObject.serializer(), args),
                  argumentsObject = args,
                ),
              )
            }
          }
        }
      }
      text = pieces.joinToString("\n\n")
    }

    if (text.isBlank()) {
      text = (root["output_text"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    }
    if (status == "incomplete" && toolCalls.isEmpty()) {
      text = text.trimEnd() + AG_INCOMPLETE_NOTE
    }
    return AiCompletionResponse(
      text = text.trim(),
      toolCalls = toolCalls,
      interactionId = interactionId,
      environmentId = environmentId,
      agentSteps = agentSteps,
    )
  }

  /**
   * Meringkas langkah agen di sandbox (kode, pencarian web, baca halaman, alat berkas) menjadi jejak
   * yang bisa ditampilkan. Panggilan ke alat HP yang kita deklarasikan tidak ikut: itu sudah dicatat
   * saat dijalankan. Hasil dicocokkan dengan panggilannya lewat `call_id`.
   */
  private fun buildAgentSteps(steps: List<JsonObject>, declaredToolNames: Set<String>): List<AiAgentStep> {
    val resultsByCallId = HashMap<String, JsonObject>()
    steps.forEach { step ->
      if (stepType(step).endsWith("_result")) {
        (step["call_id"] as? JsonPrimitive)?.contentOrNull?.let { resultsByCallId[it] = step }
      }
    }
    val out = mutableListOf<AiAgentStep>()
    steps.forEachIndexed { index, step ->
      val type = stepType(step)
      if (!type.endsWith("_call")) return@forEachIndexed
      val name = (step["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
      if (type == "function_call" && name in declaredToolNames) return@forEachIndexed

      val arguments = step["arguments"]
      val title: String
      val argsText: String
      when (type) {
        "code_execution_call" -> {
          val language = ((arguments as? JsonObject)?.get("language") as? JsonPrimitive)?.contentOrNull
            ?.takeIf { it.isNotBlank() } ?: "python"
          title = "Kode di sandbox ($language)"
          argsText = ((arguments as? JsonObject)?.get("code") as? JsonPrimitive)?.contentOrNull
            ?: compactText(arguments)
        }
        "google_search_call" -> {
          title = "Cari di web"
          argsText = compactText((arguments as? JsonObject)?.get("queries") ?: arguments)
        }
        "url_context_call" -> {
          title = "Baca halaman web"
          argsText = compactText((arguments as? JsonObject)?.get("urls") ?: arguments)
        }
        "function_call" -> {
          title = "Sandbox: ${name.ifBlank { "alat" }}"
          argsText = compactText(arguments)
        }
        "mcp_server_tool_call" -> {
          title = "Alat MCP: ${name.ifBlank { "server" }}"
          argsText = compactText(arguments)
        }
        else -> {
          title = type.removeSuffix("_call").replace('_', ' ')
          argsText = compactText(arguments)
        }
      }

      val callId = (step["id"] as? JsonPrimitive)?.contentOrNull
        ?: (step["call_id"] as? JsonPrimitive)?.contentOrNull
      val result = if (callId != null) resultsByCallId[callId] else null
      val outputText = if (result != null) compactText(result["result"]) else ""
      val isError = (result?.get("is_error") as? JsonPrimitive)?.contentOrNull == "true"
      out.add(
        AiAgentStep(
          key = callId ?: "step_$index",
          trace = AiToolExecutionTrace(
            toolName = title,
            argumentsSummary = argsText.trim().take(AG_STEP_TEXT_LIMIT),
            outputSummary = outputText.trim().take(AG_STEP_TEXT_LIMIT),
            isError = isError,
          ),
        ),
      )
    }
    return out
  }

  /** Mengubah nilai JSON apa pun (teks, daftar, objek) menjadi teks ringkas untuk tampilan. */
  private fun compactText(element: JsonElement?): String = when (element) {
    null -> ""
    is JsonPrimitive -> element.contentOrNull.orEmpty()
    is JsonArray -> element.joinToString("\n") { compactText(it) }.trim()
    is JsonObject -> {
      val direct = (element["text"] as? JsonPrimitive)?.contentOrNull
      if (!direct.isNullOrBlank()) direct else json.encodeToString(JsonObject.serializer(), element)
    }
  }

  private fun argumentsOf(step: JsonObject): JsonObject {
    val raw = step["arguments"]
    if (raw is JsonObject) return raw
    val asString = (raw as? JsonPrimitive)?.contentOrNull
    if (!asString.isNullOrBlank()) {
      try {
        return json.parseToJsonElement(asString).jsonObject
      } catch (e: IllegalArgumentException) {
        // Argumen bukan JSON yang valid: anggap kosong.
      }
    }
    return JsonObject(emptyMap())
  }

  private fun stepType(step: JsonObject): String =
    (step["type"] as? JsonPrimitive)?.contentOrNull.orEmpty()

  private fun stepText(step: JsonObject): String {
    val pieces = mutableListOf<String>()
    val content = step["content"]
    if (content is JsonArray) {
      content.forEach { element ->
        val part = element as? JsonObject ?: return@forEach
        if ((part["type"] as? JsonPrimitive)?.contentOrNull == "text") {
          val value = (part["text"] as? JsonPrimitive)?.contentOrNull
          if (!value.isNullOrBlank()) pieces.add(value.trim())
        }
      }
    } else if (content is JsonPrimitive) {
      val value = content.contentOrNull
      if (!value.isNullOrBlank()) pieces.add(value.trim())
    }
    if (pieces.isEmpty()) {
      val direct = (step["text"] as? JsonPrimitive)?.contentOrNull
      if (!direct.isNullOrBlank()) pieces.add(direct.trim())
    }
    return pieces.joinToString("\n\n")
  }

  private fun statusOf(root: JsonObject): String {
    val raw = (root["status"] as? JsonPrimitive)?.contentOrNull.orEmpty().lowercase()
    if (raw.isNotEmpty()) return raw
    // Respons tanpa field status tetapi sudah berisi hasil dianggap selesai (jangan menunggu sia-sia).
    val hasContent = (root["steps"] as? JsonArray)?.isNotEmpty() == true ||
      (root["outputs"] as? JsonArray)?.isNotEmpty() == true ||
      (root["output_text"] as? JsonPrimitive)?.contentOrNull?.isNotBlank() == true
    return if (hasContent) "completed" else ""
  }

  private fun errorMessage(root: JsonObject): String? {
    val list = root["errors"] as? JsonArray
    val first = list?.firstOrNull() as? JsonObject
    val fromList = (first?.get("message") as? JsonPrimitive)?.contentOrNull
    if (!fromList.isNullOrBlank()) return fromList
    val single = root["error"] as? JsonObject
    val fromSingle = (single?.get("message") as? JsonPrimitive)?.contentOrNull
    if (!fromSingle.isNullOrBlank()) return fromSingle
    return (root["message"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
  }

  private fun stepLabel(type: String): String = when (type) {
    "thought" -> "berpikir"
    "model_output" -> "menulis jawaban"
    "code_execution_call", "code_execution_result" -> "menjalankan kode di sandbox"
    "google_search_call", "google_search_result" -> "mencari di web"
    "url_context_call", "url_context_result" -> "membaca halaman web"
    "function_call" -> "menyiapkan alat di HP"
    "mcp_server_tool_call", "mcp_server_tool_result" -> "memakai alat MCP"
    else -> "bekerja di sandbox"
  }

  private fun progressText(root: JsonObject, elapsedMs: Long): String {
    val steps = root["steps"] as? JsonArray
    val last = steps?.lastOrNull() as? JsonObject
    val label = if (last == null) "menyiapkan sandbox" else stepLabel(stepType(last))
    val count = steps?.size ?: 0
    return "Antigravity: $label… ($count langkah, ${elapsedMs / 1000L} dtk)"
  }

  // ---------------------------------------------------------------------------------------------
  // Berkas di sandbox
  // ---------------------------------------------------------------------------------------------

  /**
   * Daftar berkas milik agen di sandbox [environmentId]. Folder kerja agen (`workspace`) dibaca dulu;
   * bila tidak ada atau kosong, seluruh sandbox dibaca. Folder tersembunyi (.git, node_modules, dan
   * sejenisnya) dibuang, hasil diurutkan dari yang terbaru dan dibatasi [AG_MAX_LISTED_FILES].
   */
  fun listEnvironmentFiles(baseUrl: String, apiKey: String, environmentId: String): AiSandboxListing {
    val headers = sandboxHeaders(apiKey)
    val envBase = sandboxBase(baseUrl, environmentId)
    val workspace = fetchSandboxListing("$envBase/files/$AG_WORKSPACE_DIR?recursive=true", headers)
    val listed: List<AiSandboxFile> = if (workspace != null && workspace.isNotEmpty()) {
      workspace
    } else {
      fetchSandboxListing("$envBase/files?recursive=true", headers)
        ?: workspace
        ?: throw AiHttpException(404, AG_SANDBOX_GONE)
    }
    val sorted = listed.sortedWith(
      compareByDescending<AiSandboxFile> { it.modified }.thenBy { it.path },
    )
    return AiSandboxListing(
      files = sorted.take(AG_MAX_LISTED_FILES),
      omitted = (sorted.size - AG_MAX_LISTED_FILES).coerceAtLeast(0),
    )
  }

  /**
   * Mengunduh satu berkas sandbox ke [out] (tidak menutupnya) dan mengembalikan jumlah byte yang ditulis.
   * Gagal dengan [AiHttpException] bila berkas lebih besar dari [maxBytes], sandbox sudah tidak ada,
   * atau jaringan putus. Bisa dibatalkan lewat coroutine.
   */
  suspend fun downloadEnvironmentFile(
    baseUrl: String,
    apiKey: String,
    environmentId: String,
    path: String,
    out: OutputStream,
    maxBytes: Long,
  ): Long {
    val headers = sandboxHeaders(apiKey)
    val encodedPath = encodeSandboxPath(path)
    if (encodedPath.isEmpty()) throw AiHttpException(400, "Nama berkas tidak valid.")
    val url = "${sandboxBase(baseUrl, environmentId)}/files/$encodedPath?alt=media"
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
      requestMethod = "GET"
      connectTimeout = 20_000
      readTimeout = 60_000
      headers.forEach { (k, v) -> setRequestProperty(k, v) }
    }
    try {
      val code = conn.responseCode
      if (code !in 200..299) {
        val body = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        throw if (code == 404) AiHttpException(404, AG_FILE_GONE) else AiHttpException(code, formatError(code, body))
      }
      val declared = conn.getHeaderField("Content-Length")?.trim()?.toLongOrNull() ?: -1L
      if (declared > maxBytes) throw AiHttpException(413, tooLargeMessage(maxBytes))
      var total = 0L
      conn.inputStream.use { input ->
        val buffer = ByteArray(16 * 1024)
        while (true) {
          coroutineContext.ensureActive()
          val n = input.read(buffer)
          if (n < 0) break
          total += n
          if (total > maxBytes) throw AiHttpException(413, tooLargeMessage(maxBytes))
          out.write(buffer, 0, n)
        }
      }
      out.flush()
      return total
    } catch (ioe: IOException) {
      throw AiHttpException(0, "Gagal mengunduh berkas: ${ioe.message ?: "koneksi terputus"}")
    } finally {
      conn.disconnect()
    }
  }

  /** Daftar berkas dari satu alamat; null bila alamatnya tidak ada (404). */
  private fun fetchSandboxListing(url: String, headers: Map<String, String>): List<AiSandboxFile>? {
    val raw = try {
      getJson(url, headers)
    } catch (ex: AiHttpException) {
      if (ex.statusCode == 404) return null
      throw ex
    }
    val entries = parseObject(raw)["files"] as? JsonArray ?: return emptyList()
    return entries.mapNotNull { element ->
      val entry = element as? JsonObject ?: return@mapNotNull null
      val type = (entry["type"] as? JsonPrimitive)?.contentOrNull.orEmpty()
      if (!type.equals("FILE", ignoreCase = true)) return@mapNotNull null
      val path = (entry["path"] as? JsonPrimitive)?.contentOrNull.orEmpty().trim().trim('/')
      if (path.isEmpty() || isHiddenSandboxPath(path)) return@mapNotNull null
      AiSandboxFile(
        path = path,
        name = path.substringAfterLast('/'),
        // size_bytes datang sebagai string ("15"); angka biasa pun diterima.
        sizeBytes = (entry["size_bytes"] as? JsonPrimitive)?.contentOrNull?.trim()?.toLongOrNull() ?: 0L,
        mimeType = (entry["mime_type"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
        modified = (entry["modified"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
      )
    }
  }

  private fun isHiddenSandboxPath(path: String): Boolean =
    path.split('/').any { it.startsWith(".") || it in AG_HIDDEN_DIRS }

  private fun sandboxHeaders(apiKey: String): Map<String, String> {
    if (apiKey.isBlank()) throw AiHttpException(401, "API Key Antigravity belum diisi.")
    return mapOf("x-goog-api-key" to apiKey.trim())
  }

  private fun sandboxBase(baseUrl: String, environmentId: String): String {
    val id = environmentId.trim().removePrefix("environments/").trim('/')
    if (id.isEmpty()) throw AiHttpException(404, "Percakapan ini belum punya sandbox.")
    return "${baseUrl.trimEnd('/')}/environments/${URLEncoder.encode(id, "UTF-8")}"
  }

  /** Tiap segmen path di-encode sendiri supaya spasi dan karakter khusus aman, sedangkan `/` tetap pemisah. */
  private fun encodeSandboxPath(path: String): String =
    path.split('/')
      .filter { it.isNotEmpty() && it != "." && it != ".." }
      .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

  private fun tooLargeMessage(maxBytes: Long): String =
    "Berkas lebih besar dari batas unduhan ${maxBytes / (1024L * 1024L)} MB."

  // ---------------------------------------------------------------------------------------------
  // HTTP
  // ---------------------------------------------------------------------------------------------

  private fun encode(body: JsonObject): String = json.encodeToString(JsonObject.serializer(), body)

  private fun parseObject(raw: String): JsonObject = try {
    json.parseToJsonElement(raw).jsonObject
  } catch (e: IllegalArgumentException) {
    throw AiHttpException(500, "Respons Antigravity bukan JSON yang valid.")
  }

  /** Membatalkan agen di sisi Google. Kegagalannya diabaikan: dipanggil saat pembatalan atau waktu habis. */
  private fun cancelRemote(cleanBase: String, headers: Map<String, String>, interactionId: String) {
    val conn = try {
      (URL("$cleanBase/interactions/${URLEncoder.encode(interactionId, "UTF-8")}/cancel").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 10_000
        readTimeout = 15_000
        doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
        headers.forEach { (k, v) -> setRequestProperty(k, v) }
      }
    } catch (e: IOException) {
      return
    }
    try {
      conn.outputStream.use { os -> os.write("{}".toByteArray(Charsets.UTF_8)) }
      conn.responseCode
    } catch (e: IOException) {
      // Dibiarkan: agen akan berhenti sendiri setelah selesai.
    } finally {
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
        throw AiHttpException(code, formatError(code, responseText))
      }
      responseText
    } catch (ioe: IOException) {
      throw AiHttpException(0, "Gagal terhubung ke Antigravity: ${ioe.message ?: "jaringan tidak tersedia"}")
    } finally {
      conn.disconnect()
    }
  }

  private fun postJson(
    url: String,
    headers: Map<String, String>,
    jsonBody: String,
    readTimeoutMs: Int,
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
        throw AiHttpException(code, formatError(code, responseText))
      }
      responseText
    } catch (ioe: IOException) {
      throw AiHttpException(0, "Gagal terhubung ke Antigravity: ${ioe.message ?: "jaringan tidak tersedia"}")
    } finally {
      conn.disconnect()
    }
  }
}
