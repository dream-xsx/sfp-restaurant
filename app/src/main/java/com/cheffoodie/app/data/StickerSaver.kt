package com.cheffoodie.app.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 把图片 / 表情包保存到系统相册（Pictures/ChefFoodie）。
 * Android 10+ 走 MediaStore，不需要存储权限；Android 7~9 需要 WRITE_EXTERNAL_STORAGE。
 */
object StickerSaver {

    const val ALBUM = "ChefFoodie"

    /** 旧系统上是否还缺写存储权限（新系统永远 false） */
    fun needsPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED

    /** 按文件名猜 mime（给 assets 里的 webp / 本地文件用） */
    fun mimeOf(path: String): String = when (path.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "jpg", "jpeg" -> "image/jpeg"
        else -> "image/png"
    }

    /** 看字节头猜 mime（聊天图片解密后是 jpeg/png/webp 混合） */
    fun mimeOfBytes(bytes: ByteArray): String {
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        ) return "image/webp"
        if (bytes.size >= 8 && bytes[0].toInt() == 0x89 && bytes[1] == 'P'.code.toByte()) return "image/png"
        if (bytes.size >= 3 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte()) return "image/gif"
        return "image/jpeg"
    }

    private fun extOf(mime: String): String = when (mime) {
        "image/webp" -> "webp"
        "image/png" -> "png"
        "image/gif" -> "gif"
        else -> "jpg"
    }

    private fun safeName(label: String): String {
        val clean = label.trim().replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").trim('_', '.')
        return clean.take(24).ifBlank { "cheffoodie" }
    }

    /**
     * 写进系统相册。调用方在 IO 线程调用；失败返回 false（不抛异常）。
     * 文件名：<标签>_<时间戳>.<扩展名>，相册里一眼能认出来。
     */
    fun save(ctx: Context, bytes: ByteArray, label: String, mime: String): Boolean {
        if (bytes.isEmpty()) return false
        val ext = extOf(mime)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val display = "${safeName(label)}_${stamp}_${(System.nanoTime() % 1000).toString().padStart(3, '0')}.$ext"
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveModern(ctx, bytes, display, mime)
            } else {
                saveLegacy(ctx, bytes, display, mime)
            }
        }.getOrDefault(false)
    }

    private fun saveModern(ctx: Context, bytes: ByteArray, display: String, mime: String): Boolean {
        val resolver = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, display)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + ALBUM)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: run {
                resolver.delete(uri, null, null)
                return false
            }
            val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            true
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun saveLegacy(ctx: Context, bytes: ByteArray, display: String, mime: String): Boolean {
        if (needsPermission(ctx)) return false
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), ALBUM)
        if (!dir.exists() && !dir.mkdirs()) return false
        val file = File(dir, display)
        file.outputStream().use { it.write(bytes) }
        MediaScannerConnection.scanFile(ctx, arrayOf(file.absolutePath), arrayOf(mime), null)
        return true
    }

    /**
     * 聊天图片/表情包原始字节（先下载，密文则解密）。
     * 给「保存到本地」「收藏表情」和聊天看图共用。
     */
    fun fetchChatPhotoBytes(url: String, key: ByteArray?, code: String): ByteArray? = runCatching {
        val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 15000
        if (conn.responseCode !in 200..299) return@runCatching null
        val raw = conn.inputStream.use { it.readBytes() }
        if (raw.isEmpty()) return@runCatching null
        // 新图是密文，旧图是明文：解不开就按原样返回，别让历史图片存不下来
        if (key != null) ChatCrypto.openBytes(raw, key, code) ?: raw else raw
    }.getOrNull()
}
