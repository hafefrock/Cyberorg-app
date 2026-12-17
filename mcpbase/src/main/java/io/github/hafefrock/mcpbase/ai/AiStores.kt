package io.github.hafefrock.mcpbase.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import io.github.hafefrock.mcpbase.auth.AndroidEncryptedPrefsFactory
import io.github.hafefrock.mcpbase.auth.EncryptedPrefsStorage
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.GeneralSecurityException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

class AiApiKeyStore(context: Context) {
  private val factory = AndroidEncryptedPrefsFactory(context.applicationContext, PREFS_FILE)
  private val lock = Any()
  private var storage: EncryptedPrefsStorage? = null

  private fun ensureStorageLocked(): EncryptedPrefsStorage {
    storage?.let { return it }
    return try {
      factory.open().also { storage = it }
    } catch (t: Throwable) {
      if (isCryptoError(t)) {
        factory.deleteCorruptedStorage()
        factory.open().also { storage = it }
      } else {
        throw t
      }
    }
  }

  fun getApiKey(providerId: String): String {
    synchronized(lock) {
      return runCatching { ensureStorageLocked().readToken(keyFor(providerId)).orEmpty() }
        .getOrDefault("")
    }
  }

  fun setApiKey(providerId: String, apiKey: String) {
    val cleaned = apiKey.trim()
    synchronized(lock) {
      val s = ensureStorageLocked()
      if (cleaned.isEmpty()) {
        s.removeToken(keyFor(providerId))
      } else {
        s.writeToken(keyFor(providerId), cleaned)
      }
    }
  }

  fun hasApiKey(providerId: String): Boolean = getApiKey(providerId).isNotBlank()

  fun getConfiguredMap(): Map<String, Boolean> =
    AiProviderPreset.entries.associate { it.id to hasApiKey(it.id) }

  fun getMaskedMap(): Map<String, String> =
    AiProviderPreset.entries.associate { it.id to maskKey(getApiKey(it.id)) }

  private fun keyFor(providerId: String): String = "ai_key_$providerId"

  private fun isCryptoError(t: Throwable): Boolean {
    var cur: Throwable? = t
    while (cur != null) {
      if (cur is GeneralSecurityException || cur is SecurityException) return true
      cur = cur.cause
    }
    return false
  }

  companion object {
    private const val PREFS_FILE = "cyberorg_ai_secure_prefs"

    fun maskKey(raw: String): String {
      val trimmed = raw.trim()
      if (trimmed.isEmpty()) return ""
      if (trimmed.length <= 8) return "••••" + trimmed.takeLast(2)
      return trimmed.take(4) + "••••" + trimmed.takeLast(4)
    }
  }
}

class AiConfigStore(context: Context) {
  private val file = File(context.applicationContext.filesDir, "cyberorg_ai_config.json")
  private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

  fun load(): AiConfig {
    if (!file.exists()) return AiConfig()
    return runCatching {
      val root = json.parseToJsonElement(file.readText()).jsonObject
      val modelsObj = root["cloudModelsByProvider"] as? JsonObject
      val modelsMap = buildMap {
        modelsObj?.forEach { (k, v) ->
          val txt = (v as? JsonPrimitive)?.contentOrNull
          if (!txt.isNullOrBlank()) put(k, txt)
        }
      }
      AiConfig(
        engineMode = AiEngineMode.fromId((root["engineMode"] as? JsonPrimitive)?.contentOrNull),
        cloudPreset = AiProviderPreset.fromId((root["cloudPreset"] as? JsonPrimitive)?.contentOrNull),
        cloudModelsByProvider = modelsMap,
        customBaseUrl = (root["customBaseUrl"] as? JsonPrimitive)?.contentOrNull
          ?: AiProviderPreset.CUSTOM.defaultBaseUrl,
        localSelectedModelPath = (root["localSelectedModelPath"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
        localServerPort = (root["localServerPort"] as? JsonPrimitive)?.intOrNull?.coerceIn(1024, 65535) ?: 8080,
        localContextSize = (root["localContextSize"] as? JsonPrimitive)?.intOrNull?.coerceIn(512, 32768) ?: 4096,
        localThreads = (root["localThreads"] as? JsonPrimitive)?.intOrNull?.coerceIn(1, 16) ?: 4,
        mcpToolsEnabled = (root["mcpToolsEnabled"] as? JsonPrimitive)?.booleanOrNull ?: true,
        autoApproveReadOnlyTools = (root["autoApproveReadOnlyTools"] as? JsonPrimitive)?.booleanOrNull ?: true,
        customSystemPrompt = (root["customSystemPrompt"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
      )
    }.getOrElse { AiConfig() }
  }

  fun save(config: AiConfig) {
    runCatching {
      val payload = buildJsonObject {
        put("engineMode", config.engineMode.id)
        put("cloudPreset", config.cloudPreset.id)
        putJsonObject("cloudModelsByProvider") {
          config.cloudModelsByProvider.forEach { (k, v) -> put(k, v) }
        }
        put("customBaseUrl", config.customBaseUrl)
        put("localSelectedModelPath", config.localSelectedModelPath)
        put("localServerPort", config.localServerPort)
        put("localContextSize", config.localContextSize)
        put("localThreads", config.localThreads)
        put("mcpToolsEnabled", config.mcpToolsEnabled)
        put("autoApproveReadOnlyTools", config.autoApproveReadOnlyTools)
        put("customSystemPrompt", config.customSystemPrompt)
      }
      file.parentFile?.mkdirs()
      file.writeText(json.encodeToString(JsonObject.serializer(), payload))
    }
  }
}

class AiThreadStore(context: Context) {
  private val file = File(context.applicationContext.filesDir, "cyberorg_ai_threads.json")
  private val json = Json { ignoreUnknownKeys = true }

  fun load(): List<AiChatThread> {
    if (!file.exists()) return emptyList()
    return runCatching {
      val arr = json.parseToJsonElement(file.readText()).jsonArray
      arr.mapNotNull { elem ->
        val obj = elem as? JsonObject ?: return@mapNotNull null
        val id = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
        val title = (obj["title"] as? JsonPrimitive)?.contentOrNull ?: "Obrolan Baru"
        val updatedAtMs = (obj["updatedAtMs"] as? JsonPrimitive)?.longOrNull ?: 0L
        val lastInteractionId = (obj["lastInteractionId"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val antigravityEnvId = (obj["antigravityEnvId"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val messagesArr = obj["messages"] as? JsonArray ?: JsonArray(emptyList())
        val messages = messagesArr.mapNotNull { msgElem ->
          val mObj = msgElem as? JsonObject ?: return@mapNotNull null
          val msgId = (mObj["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
          val role = AiMessageRole.fromId((mObj["role"] as? JsonPrimitive)?.contentOrNull)
          val text = (mObj["text"] as? JsonPrimitive)?.contentOrNull.orEmpty()
          val ts = (mObj["timestampMs"] as? JsonPrimitive)?.longOrNull ?: 0L
          val engine = (mObj["engineLabel"] as? JsonPrimitive)?.contentOrNull.orEmpty()
          val isErr = (mObj["isError"] as? JsonPrimitive)?.booleanOrNull ?: false
          val tracesArr = mObj["toolTraces"] as? JsonArray ?: JsonArray(emptyList())
          val traces = tracesArr.mapNotNull { tElem ->
            val tObj = tElem as? JsonObject ?: return@mapNotNull null
            AiToolExecutionTrace(
              toolName = (tObj["toolName"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
              argumentsSummary = (tObj["argumentsSummary"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
              outputSummary = (tObj["outputSummary"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
              isError = (tObj["isError"] as? JsonPrimitive)?.booleanOrNull ?: false,
            )
          }
          val attachmentsArr = mObj["attachments"] as? JsonArray ?: JsonArray(emptyList())
          val attachments = attachmentsArr.mapNotNull { aElem ->
            val aObj = aElem as? JsonObject ?: return@mapNotNull null
            val path = (aObj["path"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            AiAttachment(
              name = (aObj["name"] as? JsonPrimitive)?.contentOrNull.orEmpty().ifBlank { "lampiran" },
              mimeType = (aObj["mimeType"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
              path = path,
              isImage = (aObj["isImage"] as? JsonPrimitive)?.booleanOrNull ?: false,
            )
          }
          AiMessage(
            id = msgId,
            role = role,
            text = text,
            timestampMs = ts,
            engineLabel = engine,
            toolTraces = traces,
            isError = isErr,
            attachments = attachments,
          )
        }
        AiChatThread(
          id = id,
          title = title,
          updatedAtMs = updatedAtMs,
          messages = messages,
          lastInteractionId = lastInteractionId,
          antigravityEnvId = antigravityEnvId,
        )
      }.sortedByDescending { it.updatedAtMs }
    }.getOrElse { emptyList() }
  }

  fun save(threads: List<AiChatThread>) {
    runCatching {
      val trimmed = threads.sortedByDescending { it.updatedAtMs }.take(25)
      val payload = buildJsonArray {
        trimmed.forEach { thread ->
          add(
            buildJsonObject {
              put("id", thread.id)
              put("title", thread.title)
              put("updatedAtMs", thread.updatedAtMs)
              if (thread.lastInteractionId.isNotBlank()) {
                put("lastInteractionId", thread.lastInteractionId)
              }
              if (thread.antigravityEnvId.isNotBlank()) {
                put("antigravityEnvId", thread.antigravityEnvId)
              }
              put(
                "messages",
                buildJsonArray {
                  thread.messages.takeLast(80).forEach { msg ->
                    add(
                      buildJsonObject {
                        put("id", msg.id)
                        put("role", msg.role.id)
                        put("text", msg.text)
                        put("timestampMs", msg.timestampMs)
                        put("engineLabel", msg.engineLabel)
                        put("isError", msg.isError)
                        if (msg.attachments.isNotEmpty()) {
                          put(
                            "attachments",
                            buildJsonArray {
                              msg.attachments.forEach { att ->
                                add(
                                  buildJsonObject {
                                    put("name", att.name)
                                    put("mimeType", att.mimeType)
                                    put("path", att.path)
                                    put("isImage", att.isImage)
                                  },
                                )
                              }
                            },
                          )
                        }
                        if (msg.toolTraces.isNotEmpty()) {
                          put(
                            "toolTraces",
                            buildJsonArray {
                              msg.toolTraces.forEach { trace ->
                                add(
                                  buildJsonObject {
                                    put("toolName", trace.toolName)
                                    put("argumentsSummary", trace.argumentsSummary)
                                    put("outputSummary", trace.outputSummary)
                                    put("isError", trace.isError)
                                  },
                                )
                              }
                            },
                          )
                        }
                      },
                    )
                  }
                },
              )
            },
          )
        }
      }
      file.parentFile?.mkdirs()
      file.writeText(json.encodeToString(JsonArray.serializer(), payload))
    }
  }
}

class AiModelFileManager(private val context: Context) {

  fun scanInstalledModels(modelsDirPath: String): List<AiInstalledModel> {
    val dir = File(modelsDirPath)
    if (!dir.exists() || !dir.isDirectory) return emptyList()
    return dir.listFiles()
      ?.filter { it.isFile && it.name.endsWith(".gguf", ignoreCase = true) && it.length() > 1_000_000L }
      ?.sortedBy { it.name.lowercase() }
      ?.map { file ->
        val spec = AiLocalModelCatalog.findByFileName(file.name)
        AiInstalledModel(
          filePath = file.absolutePath,
          fileName = file.name,
          displayName = spec?.displayName ?: file.name.removeSuffix(".gguf"),
          sizeBytes = file.length(),
          catalogId = spec?.id,
        )
      }
      ?: emptyList()
  }

  suspend fun importGgufUri(uri: Uri, modelsDirPath: String): Result<AiInstalledModel> =
    withContext(Dispatchers.IO) {
      runCatching {
        val resolver = context.contentResolver
        val rawName = queryDisplayName(uri) ?: "model-${System.currentTimeMillis()}.gguf"
        val safeName = rawName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val finalName = if (safeName.endsWith(".gguf", ignoreCase = true)) safeName else "$safeName.gguf"

        val dir = File(modelsDirPath).apply { mkdirs() }
        val partFile = File(dir, "$finalName.part")
        val targetFile = File(dir, finalName)

        resolver.openInputStream(uri)?.use { input ->
          FileOutputStream(partFile).use { output ->
            val buf = ByteArray(64 * 1024)
            while (true) {
              coroutineContext.ensureActive()
              val n = input.read(buf)
              if (n < 0) break
              output.write(buf, 0, n)
            }
          }
        } ?: error("Tidak bisa membaca file yang dipilih.")

        if (targetFile.exists()) targetFile.delete()
        if (!partFile.renameTo(targetFile)) {
          partFile.copyTo(targetFile, overwrite = true)
          partFile.delete()
        }

        val spec = AiLocalModelCatalog.findByFileName(finalName)
        AiInstalledModel(
          filePath = targetFile.absolutePath,
          fileName = finalName,
          displayName = spec?.displayName ?: finalName.removeSuffix(".gguf"),
          sizeBytes = targetFile.length(),
          catalogId = spec?.id,
        )
      }
    }

  suspend fun downloadCatalogModel(
    spec: AiLocalModelSpec,
    modelsDirPath: String,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
  ): Result<AiInstalledModel> = withContext(Dispatchers.IO) {
    val dir = File(modelsDirPath).apply { mkdirs() }
    val targetFile = File(dir, spec.fileName)
    val partFile = File(dir, "${spec.fileName}.part")

    try {
      var currentUrl = spec.downloadUrl
      var conn: HttpURLConnection? = null
      var redirects = 0

      while (true) {
        coroutineContext.ensureActive()
        val opened = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
          instanceFollowRedirects = false
          connectTimeout = 20_000
          readTimeout = 45_000
          requestMethod = "GET"
          setRequestProperty("User-Agent", "Cyberorg-Android/1.0")
        }
        val code = opened.responseCode
        if (code in 300..399) {
          val location = opened.getHeaderField("Location")
          opened.disconnect()
          if (location.isNullOrBlank() || redirects >= 8) {
            error("Terlalu banyak redirect saat mengunduh ${spec.displayName}.")
          }
          currentUrl = URL(URL(currentUrl), location).toString()
          redirects++
          continue
        }
        if (code !in 200..299) {
          opened.disconnect()
          error("Server mengembalikan HTTP $code saat mengunduh ${spec.displayName}.")
        }
        conn = opened
        break
      }

      val connection = conn!!
      try {
        val totalBytes = connection.contentLengthLong
          .takeIf { it > 0L }
          ?: (spec.approxSizeMb.toLong() * 1024L * 1024L)
        onProgress(0L, totalBytes)

        var downloaded = 0L
        var lastReportAt = 0L
        connection.inputStream.use { input ->
          FileOutputStream(partFile).use { output ->
            val buf = ByteArray(64 * 1024)
            while (true) {
              coroutineContext.ensureActive()
              val read = input.read(buf)
              if (read < 0) break
              output.write(buf, 0, read)
              downloaded += read
              val now = System.currentTimeMillis()
              if (now - lastReportAt >= 200L) {
                lastReportAt = now
                onProgress(downloaded, totalBytes)
              }
            }
          }
        }
        onProgress(downloaded, totalBytes)

        if (targetFile.exists()) targetFile.delete()
        if (!partFile.renameTo(targetFile)) {
          partFile.copyTo(targetFile, overwrite = true)
          partFile.delete()
        }

        Result.success(
          AiInstalledModel(
            filePath = targetFile.absolutePath,
            fileName = spec.fileName,
            displayName = spec.displayName,
            sizeBytes = targetFile.length(),
            catalogId = spec.id,
          ),
        )
      } finally {
        connection.disconnect()
      }
    } catch (ce: CancellationException) {
      runCatching { partFile.delete() }
      throw ce
    } catch (t: Throwable) {
      runCatching { partFile.delete() }
      Result.failure(t)
    }
  }

  private fun queryDisplayName(uri: Uri): String? {
    return runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) cursor.getString(idx) else null
          } else {
            null
          }
        }
    }.getOrNull()
  }
}
