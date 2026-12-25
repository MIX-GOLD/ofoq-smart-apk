package com.ofoq.imagedownloader

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.webkit.MimeTypeMap
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.Key
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

object ImgBBUploader {

    private const val API_URL = "https://api.imgbb.com/1/upload"

    data class UploadResult(
        val success: Boolean,
        val directUrl: String = "",
        val viewerUrl: String = "",
        val displayUrl: String = "",
        val deleteUrl: String = "",
        val fileName: String = "",
        val errorMessage: String = ""
    )

    fun isConfigured(context: Context): Boolean =
        ImgBBKeyStore.get(context).isNotBlank()

    fun uploadFile(context: Context, file: File): UploadResult {
        if (!file.exists() || !file.isFile) {
            return UploadResult(false, errorMessage = "الملف غير موجود")
        }
        val bytes = try {
            file.readBytes()
        } catch (e: Exception) {
            return UploadResult(false, errorMessage = e.message ?: "تعذر قراءة الملف")
        }
        return uploadBytes(context, bytes, file.name)
    }

    fun uploadUri(context: Context, uri: Uri): UploadResult {
        val fileName = resolveFileName(context, uri)
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { readAllBytes(it) }
                ?: return UploadResult(false, fileName = fileName, errorMessage = "تعذر فتح الملف المختار")
        } catch (e: Exception) {
            return UploadResult(false, fileName = fileName, errorMessage = e.message ?: "تعذر قراءة الملف المختار")
        }
        return uploadBytes(context, bytes, fileName)
    }

    fun uploadBytes(
        context: Context,
        bytes: ByteArray,
        fileName: String,
        expirationSeconds: Int = 0
    ): UploadResult {
        val apiKey = ImgBBKeyStore.get(context)
        if (apiKey.isBlank()) {
            return UploadResult(false, fileName = fileName, errorMessage = "أضف مفتاح ImgBB من الإعدادات أولاً")
        }
        if (bytes.isEmpty()) {
            return UploadResult(false, fileName = fileName, errorMessage = "الملف فارغ")
        }
        if (bytes.size > 32 * 1024 * 1024) {
            return UploadResult(false, fileName = fileName, errorMessage = "الحجم أكبر من 32 ميجابايت")
        }

        val cleanName = fileName.ifBlank { "image_${System.currentTimeMillis()}.jpg" }
            .replace("\"", "_")
            .replace("\r", "")
            .replace("\n", "")

        val mime = guessMime(cleanName)
        val boundary = "----OfoqImgBB${UUID.randomUUID().toString().replace("-", "")}"
        var conn: HttpURLConnection? = null

        return try {
            val endpoint = buildString {
                append(API_URL)
                append("?key=").append(Uri.encode(apiKey))
                if (expirationSeconds > 0) append("&expiration=").append(expirationSeconds)
            }

            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 30_000
                readTimeout = 90_000
                doOutput = true
                doInput = true
                useCaches = false
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "OfoqSmart/3.0.0")
            }

            DataOutputStream(conn.outputStream).use { out ->
                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"name\"\r\n\r\n")
                out.write(cleanName.substringBeforeLast('.').toByteArray(Charsets.UTF_8))
                out.writeBytes("\r\n")

                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"image\"; filename=\"$cleanName\"\r\n")
                out.writeBytes("Content-Type: $mime\r\n\r\n")
                out.write(bytes)
                out.writeBytes("\r\n")

                out.writeBytes("--$boundary--\r\n")
                out.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = try {
                JSONObject(raw)
            } catch (_: Exception) {
                null
            }

            if (code !in 200..299 || json == null || !json.optBoolean("success", false)) {
                val err = json?.optJSONObject("error")?.optString("message")
                    ?.takeIf { it.isNotBlank() }
                    ?: json?.optString("status_txt")?.takeIf { it.isNotBlank() }
                    ?: "فشل الرفع إلى ImgBB (HTTP $code)"
                return UploadResult(false, fileName = cleanName, errorMessage = err)
            }

            val data = json.optJSONObject("data") ?: JSONObject()
            val direct = data.optJSONObject("image")?.optString("url").orEmpty()
                .ifBlank { data.optString("url") }
            val display = data.optString("display_url").ifBlank { direct }
            val viewer = data.optString("url_viewer").ifBlank { display }
            val delete = data.optString("delete_url")

            if (direct.isBlank() && viewer.isBlank()) {
                return UploadResult(false, fileName = cleanName, errorMessage = "استجابة ImgBB لا تحتوي على رابط الصورة")
            }

            UploadResult(
                success = true,
                directUrl = direct.ifBlank { display },
                viewerUrl = viewer,
                displayUrl = display,
                deleteUrl = delete,
                fileName = cleanName
            )
        } catch (e: Exception) {
            UploadResult(
                false,
                fileName = cleanName,
                errorMessage = e.message?.take(180) ?: "تعذر الاتصال بخادم ImgBB"
            )
        } finally {
            conn?.disconnect()
        }
    }

    private fun resolveFileName(context: Context, uri: Uri): String {
        if ("content".equals(uri.scheme, ignoreCase = true)) {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = c.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "image_${System.currentTimeMillis()}.jpg"
    }

    private fun guessMime(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val detected = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        return if (!detected.isNullOrBlank() && detected.startsWith("image/")) detected else "image/jpeg"
    }

    private fun readAllBytes(input: InputStream): ByteArray {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        var n: Int
        while (input.read(chunk).also { n = it } != -1) {
            buffer.write(chunk, 0, n)
        }
        return buffer.toByteArray()
    }
}

object ImgBBKeyStore {
    private const val PREFS = "ofoq_imgbb_secure"
    private const val KEY_NAME = "ofoq_imgbb_aes_key"
    private const val VALUE_NAME = "api_key_ciphertext"

    fun save(context: Context, value: String) {
        val key = getOrCreateKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.doFinal(value.trim().toByteArray(Charsets.UTF_8))
        val packed = cipher.iv + encrypted
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(VALUE_NAME, Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
    }

    fun get(context: Context): String {
        val packed = Base64.decode(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(VALUE_NAME, "") ?: "",
            Base64.DEFAULT
        )
        if (packed.size <= 12) return ""
        return try {
            val iv = packed.copyOfRange(0, 12)
            val encrypted = packed.copyOfRange(12, packed.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(VALUE_NAME).apply()
    }

    private fun getOrCreateKey(): Key {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(KEY_NAME, null)
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_NAME,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
