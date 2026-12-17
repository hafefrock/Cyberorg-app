package io.github.hafefrock.mcpbase.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/** Jumlah lampiran maksimum per pesan, supaya permintaan ke model tetap kecil dan cepat. */
const val AI_MAX_ATTACHMENTS = 3

private const val MAX_TEXT_ATTACHMENT_BYTES = 100 * 1024
private const val MAX_IMAGE_SIDE_PX = 1600
private const val JPEG_QUALITY = 85

private val TEXT_MIME_TYPES = setOf(
  "application/json",
  "application/xml",
  "application/javascript",
  "application/x-javascript",
  "application/x-sh",
  "application/x-yaml",
  "application/yaml",
  "application/toml",
  "application/sql",
)

private val TEXT_EXTENSIONS = setOf(
  "txt", "md", "log", "json", "csv", "tsv", "xml", "yaml", "yml", "toml", "ini", "conf", "cfg",
  "properties", "gradle", "kts", "kt", "java", "py", "js", "ts", "tsx", "jsx", "c", "h", "cpp",
  "hpp", "cc", "go", "rs", "rb", "php", "sh", "bash", "zsh", "sql", "html", "htm", "css", "scss",
  "swift", "lua", "pl", "r", "bat", "env",
)

private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")

/**
 * Menyimpan lampiran chat di folder privat aplikasi. Gambar diperkecil dan diubah ke JPEG (maksimal
 * 1600 px), file teks dibatasi 100 KB. Semua fungsi bersifat blocking: panggil dari thread IO.
 */
class AiAttachmentStore(context: Context) {
  private val appContext = context.applicationContext
  private val dir = File(appContext.filesDir, "ai_attachments")

  /**
   * Menyalin berkas pilihan pengguna ke folder privat. [allowImages] false menolak gambar (mesin yang
   * dipakai tidak bisa menerimanya) dengan pesan yang jelas.
   */
  fun importUri(uri: Uri, allowImages: Boolean): Result<AiAttachment> = runCatching {
    val displayName = queryDisplayName(uri)?.takeIf { it.isNotBlank() } ?: "lampiran"
    val mime = appContext.contentResolver.getType(uri).orEmpty().lowercase()
    val extension = displayName.substringAfterLast('.', "").lowercase()
    dir.mkdirs()
    val stamp = System.currentTimeMillis()

    when {
      isImage(mime, extension) -> {
        if (!allowImages) {
          error("Gambar hanya bisa dikirim ke mesin Cloud · Antigravity. Ganti mesin di bagian atas layar.")
        }
        importImage(uri, displayName, stamp)
      }
      isText(mime, extension) -> importText(uri, displayName, mime, stamp)
      else -> error("Jenis file ini belum didukung. Lampirkan gambar atau file teks/kode.")
    }
  }

  /** Isi file teks lampiran; null bila berkasnya sudah hilang atau tidak bisa dibaca. */
  fun readText(attachment: AiAttachment): String? {
    val file = File(attachment.path)
    if (!isOwned(file)) return null
    return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
  }

  /** Gambar lampiran dalam base64 siap kirim; null bila berkasnya sudah hilang. */
  fun readImagePart(attachment: AiAttachment): AiImagePart? {
    val file = File(attachment.path)
    if (!isOwned(file)) return null
    return runCatching {
      AiImagePart(attachment.mimeType, Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
    }.getOrNull()
  }

  fun delete(attachment: AiAttachment) {
    val file = File(attachment.path)
    if (isOwned(file)) {
      runCatching { file.delete() }
    }
  }

  fun deleteAll(attachments: List<AiAttachment>) {
    attachments.forEach { delete(it) }
  }

  /** Hanya berkas di folder lampiran yang boleh dibaca atau dihapus lewat jalur yang tersimpan di riwayat. */
  private fun isOwned(file: File): Boolean = runCatching {
    file.canonicalPath.startsWith(dir.canonicalPath + File.separator)
  }.getOrDefault(false)

  private fun isImage(mime: String, extension: String): Boolean {
    if (mime == "image/svg+xml") return false
    return mime.startsWith("image/") || extension in IMAGE_EXTENSIONS
  }

  private fun isText(mime: String, extension: String): Boolean =
    mime.startsWith("text/") || mime in TEXT_MIME_TYPES || extension in TEXT_EXTENSIONS

  private fun importImage(uri: Uri, displayName: String, stamp: Long): AiAttachment {
    val resolver = appContext.contentResolver

    // Hanya membaca ukuran: decodeStream selalu mengembalikan null pada mode ini, jadi hasilnya tidak dipakai.
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val boundsStream = resolver.openInputStream(uri) ?: error("Tidak bisa membaca gambar yang dipilih.")
    boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
      error("Gambar tidak bisa dibaca (format tidak didukung).")
    }

    // Dekode dalam ukuran kecil dulu supaya foto beresolusi tinggi tidak menghabiskan memori.
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_IMAGE_SIDE_PX) {
      sample *= 2
    }
    val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample }
    var bitmap: Bitmap = resolver.openInputStream(uri)?.use {
      BitmapFactory.decodeStream(it, null, decodeOptions)
    } ?: error("Gambar tidak bisa dibaca (format tidak didukung).")

    val longest = maxOf(bitmap.width, bitmap.height)
    if (longest > MAX_IMAGE_SIDE_PX) {
      val scale = MAX_IMAGE_SIDE_PX.toFloat() / longest.toFloat()
      val width = maxOf(1, (bitmap.width * scale).toInt())
      val height = maxOf(1, (bitmap.height * scale).toInt())
      bitmap = Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    val rotation = readRotationDegrees(uri)
    if (rotation != 0) {
      val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
      bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    // JPEG tidak punya transparansi: latar putih supaya gambar PNG transparan tidak jadi hitam.
    val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(flat)
    canvas.drawColor(Color.WHITE)
    canvas.drawBitmap(bitmap, 0f, 0f, null)

    val file = File(dir, "img_$stamp.jpg")
    FileOutputStream(file).use { out ->
      flat.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
    }
    return AiAttachment(
      name = displayName,
      mimeType = "image/jpeg",
      path = file.absolutePath,
      isImage = true,
    )
  }

  private fun readRotationDegrees(uri: Uri): Int {
    // ExifInterface(InputStream) baru ada di API 24; di versi lama gambar dipakai apa adanya.
    if (Build.VERSION.SDK_INT < 24) return 0
    return runCatching {
      appContext.contentResolver.openInputStream(uri)?.use { input ->
        val orientation = ExifInterface(input).getAttributeInt(
          ExifInterface.TAG_ORIENTATION,
          ExifInterface.ORIENTATION_NORMAL,
        )
        when (orientation) {
          ExifInterface.ORIENTATION_ROTATE_90 -> 90
          ExifInterface.ORIENTATION_ROTATE_180 -> 180
          ExifInterface.ORIENTATION_ROTATE_270 -> 270
          else -> 0
        }
      } ?: 0
    }.getOrDefault(0)
  }

  private fun importText(uri: Uri, displayName: String, mime: String, stamp: Long): AiAttachment {
    val bytes = appContext.contentResolver.openInputStream(uri)?.use { input ->
      readLimited(input, MAX_TEXT_ATTACHMENT_BYTES + 1)
    } ?: error("Tidak bisa membaca file yang dipilih.")
    if (bytes.size > MAX_TEXT_ATTACHMENT_BYTES) {
      error("File teks terlalu besar (maksimal ${MAX_TEXT_ATTACHMENT_BYTES / 1024} KB).")
    }
    if (bytes.any { it == 0.toByte() }) {
      error("File ini bukan teks (berisi data biner).")
    }
    val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_").takeLast(60)
    val file = File(dir, "txt_${stamp}_$safeName")
    file.writeBytes(bytes)
    return AiAttachment(
      name = displayName,
      mimeType = mime.ifBlank { "text/plain" },
      path = file.absolutePath,
      isImage = false,
    )
  }

  private fun readLimited(input: InputStream, limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    while (out.size() < limit) {
      val n = input.read(buffer, 0, minOf(buffer.size, limit - out.size()))
      if (n < 0) break
      out.write(buffer, 0, n)
    }
    return out.toByteArray()
  }

  private fun queryDisplayName(uri: Uri): String? {
    return runCatching {
      appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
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
