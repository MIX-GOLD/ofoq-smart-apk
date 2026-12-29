package com.ofoq.imagedownloader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.Key
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

data class OpenRouterImageAnalysis(
    val imageIndex: Int,
    val adultStatus: String,
    val description: String,
    val tags: List<String>
)

data class OpenRouterTagResult(
    val tags: List<String>,
    val analyzedImages: Int,
    val failedImages: Int,
    val errorMessage: String? = null,
    val modelUsed: String = "",
    val imageAnalyses: List<OpenRouterImageAnalysis> = emptyList(),
    val savedTrainingSamples: Int = 0
)

object OpenRouterVisionAnalyzer {
    private const val ENDPOINT = "https://openrouter.ai/api/v1/chat/completions"
    const val DEFAULT_MODEL = "openrouter/free"
    val PRESET_MODELS = listOf(
        "openrouter/free",
        "google/gemini-2.0-flash-exp:free",
        "meta-llama/llama-3.2-11b-vision-instruct:free",
        "qwen/qwen2.5-vl-72b-instruct:free"
    )
    private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
    private const val BATCH_SIZE = 3
    private const val PROMPT_VERSION = "ofoq-anime-tags-v2"

    private data class PreparedImage(val tempFile: File?)

    fun isConfigured(context: Context): Boolean =
        OpenRouterKeyStore.get(context).isNotBlank()

    fun testConnection(context: Context): Pair<Boolean, String> {
        val apiKey = OpenRouterKeyStore.get(context)
        if (apiKey.isBlank()) {
            return Pair(false, "أضف مفتاح OpenRouter أولاً قبل اختبار الاتصال.")
        }
        val activeModel = OpenRouterKeyStore.getModel(context)
        return try {
            val body = JSONObject()
                .put("model", activeModel)
                .put("max_tokens", 16)
                .put(
                    "messages",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("content", "Reply with OK only.")
                    )
                )
            val response = postJson(apiKey, body)
            val resolved = response.optString("model").ifBlank { activeModel }
            val reply = response.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                .orEmpty()
                .trim()
            if (reply.isBlank() && response.optJSONArray("choices") == null) {
                Pair(false, "استجاب الخادم دون مخرجات صالحة من النموذج ($resolved).")
            } else {
                Pair(true, "الاتصال ناجح ✓\nالنموذج المستخدم: $resolved")
            }
        } catch (e: Exception) {
            Pair(false, e.message?.take(220) ?: "تعذر الاتصال بخادم OpenRouter")
        }
    }

    fun analyzeUris(
        context: Context,
        imageUris: List<Uri>,
        sourceTitle: String = "",
        pixivTags: List<String> = emptyList(),
        onProgress: (finished: Int, total: Int) -> Unit
    ): OpenRouterTagResult {
        val apiKey = OpenRouterKeyStore.get(context)
        if (apiKey.isBlank()) {
            return OpenRouterTagResult(emptyList(), 0, imageUris.size, "أضف مفتاح OpenRouter من الإعدادات أولاً")
        }
        val distinctUris = imageUris.distinct()
        if (distinctUris.isEmpty()) {
            return OpenRouterTagResult(emptyList(), 0, 0, "لا توجد صور محلية صالحة للتحليل")
        }
        val sources = distinctUris.map { uri ->
            uri.toString() to {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
        }
        return analyzeByteSources(
            context = context,
            apiKey = apiKey,
            sources = sources,
            sourcePageUrl = "",
            sourceTitle = sourceTitle,
            pixivTags = pixivTags,
            onProgress = onProgress
        )
    }

    fun analyze(
        context: Context,
        imageUrls: List<String>,
        sourcePageUrl: String,
        sourceTitle: String = "",
        pixivTags: List<String> = emptyList(),
        onProgress: (finished: Int, total: Int) -> Unit
    ): OpenRouterTagResult {
        val apiKey = OpenRouterKeyStore.get(context)
        if (apiKey.isBlank()) {
            return OpenRouterTagResult(emptyList(), 0, imageUrls.size, "أضف مفتاح OpenRouter من الإعدادات أولاً")
        }

        val urls = imageUrls.filter {
            it.startsWith("https://") || it.startsWith("http://")
        }.distinct()
        if (urls.isEmpty()) {
            return OpenRouterTagResult(emptyList(), 0, 0, "لا توجد صور صالحة للتحليل")
        }

        val sources = urls.map { url ->
            url to { ImageNetworkHelper.fetchBytes(url, sourcePageUrl)?.first }
        }
        return analyzeByteSources(
            context = context,
            apiKey = apiKey,
            sources = sources,
            sourcePageUrl = sourcePageUrl,
            sourceTitle = sourceTitle,
            pixivTags = pixivTags,
            onProgress = onProgress
        )
    }

    private fun analyzeByteSources(
        context: Context,
        apiKey: String,
        sources: List<Pair<String, () -> ByteArray?>>,
        sourcePageUrl: String,
        sourceTitle: String,
        pixivTags: List<String>,
        onProgress: (finished: Int, total: Int) -> Unit
    ): OpenRouterTagResult {
        val activeModel = OpenRouterKeyStore.getModel(context)
        val collectTrainingData = TrainingDatasetStore.isCollectionEnabled(context)
        val allTags = linkedSetOf<String>()
        val allAnalyses = mutableListOf<OpenRouterImageAnalysis>()
        val selectedModels = linkedSetOf<String>()
        var analyzed = 0
        var failed = 0
        var savedSamples = 0
        var lastErrorMessage: String? = null

        sources.chunked(BATCH_SIZE).forEachIndexed { batchIndex, batch ->
            val prepared = mutableListOf<PreparedImage>()
            var successfulInBatch = 0
            try {
                val content = JSONArray()
                content.put(JSONObject().put("type", "text").put("text", buildPrompt(batch.size)))

                batch.forEach { (_, loader) ->
                    val bytes = loader()
                        ?: throw IllegalStateException("تعذر قراءة أو تنزيل إحدى الصور")
                    if (bytes.isEmpty() || bytes.size > MAX_IMAGE_BYTES) {
                        throw IllegalStateException("حجم الصورة أكبر من الحد المسموح")
                    }

                    val bitmap = decodeForVision(bytes)
                    val jpegBytes = try {
                        val output = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, output)
                        output.toByteArray()
                    } finally {
                        bitmap.recycle()
                    }
                    if (jpegBytes.isEmpty()) throw IllegalStateException("تعذر تجهيز الصورة للتحليل")

                    val tempFile = if (collectTrainingData) {
                        File.createTempFile("ofoq-teacher-", ".jpg", context.cacheDir).also { file ->
                            FileOutputStream(file).use { it.write(jpegBytes) }
                        }
                    } else null

                    prepared.add(PreparedImage(tempFile))
                    val encoded = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                    content.put(
                        JSONObject()
                            .put("type", "image_url")
                            .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$encoded"))
                    )
                }

                val requestBody = JSONObject()
                    .put("model", activeModel)
                    .put("temperature", 0.1)
                    .put("max_tokens", 2200)
                    .put("response_format", JSONObject().put("type", "json_object"))
                    .put(
                        "messages",
                        JSONArray().put(
                            JSONObject()
                                .put("role", "user")
                                .put("content", content)
                        )
                    )

                val response = postJson(apiKey, requestBody)
                val modelUsed = response.optString("model").ifBlank { activeModel }
                selectedModels.add(modelUsed)

                val choices = response.optJSONArray("choices")
                    ?: throw IllegalStateException(
                        response.optJSONObject("error")?.optString("message")
                            ?: "لم يرجع النموذج نتيجة"
                    )
                val message = choices.optJSONObject(0)?.optJSONObject("message")
                val raw = message?.optString("content").orEmpty()
                if (raw.isBlank()) throw IllegalStateException("استجابة النموذج فارغة")

                val parsed = parseResponse(raw, batch.size)
                if (parsed.isEmpty()) throw IllegalStateException("لم يتم العثور على وصف أو وسوم صالحة لكل الصور")

                val byIndex = parsed.associateBy { it.imageIndex - 1 }
                batch.indices.forEach { imageIndex ->
                    val analysis = byIndex[imageIndex]
                    if (analysis != null && (analysis.tags.isNotEmpty() || analysis.description.isNotBlank())) {
                        successfulInBatch++
                        allTags.addAll(analysis.tags)
                        allAnalyses.add(analysis.copy(imageIndex = allAnalyses.size + 1))

                        if (collectTrainingData) {
                            val tempImage = prepared.getOrNull(imageIndex)?.tempFile
                            if (tempImage != null && tempImage.isFile) {
                                val saved = TrainingDatasetStore.saveSampleFromPreparedFile(
                                    context = context,
                                    preparedImage = tempImage,
                                    sourceImageUrl = batch[imageIndex].first,
                                    sourcePageUrl = sourcePageUrl,
                                    artworkTitle = sourceTitle,
                                    teacherModel = modelUsed,
                                    teacherPromptVersion = PROMPT_VERSION,
                                    teacherDescription = analysis.description,
                                    teacherTags = analysis.tags,
                                    pixivTags = pixivTags,
                                    adultStatus = analysis.adultStatus
                                )
                                if (saved != null) savedSamples++
                            }
                        }
                    }
                }

                if (successfulInBatch == 0) {
                    throw IllegalStateException("لم يرجع النموذج بيانات قابلة للاستخدام")
                }
                analyzed += successfulInBatch
                failed += (batch.size - successfulInBatch).coerceAtLeast(0)
                if (successfulInBatch < batch.size) {
                    lastErrorMessage = "لم يرجع النموذج وصفًا ووسومًا صالحة لبعض صور الدفعة"
                }
            } catch (e: Exception) {
                failed += (batch.size - successfulInBatch).coerceAtLeast(0)
                lastErrorMessage = e.message?.take(240) ?: "حدث خطأ غير معروف أثناء تحليل الصور"
            } finally {
                prepared.forEach { it.tempFile?.delete() }
                onProgress(minOf((batchIndex + 1) * BATCH_SIZE, sources.size), sources.size)
            }
        }

        return OpenRouterTagResult(
            tags = allTags.take(40),
            analyzedImages = analyzed,
            failedImages = failed.coerceAtMost(sources.size),
            errorMessage = when {
                analyzed == 0 -> lastErrorMessage ?: "لم ينجح أي طلب. تحقق من المفتاح والاتصال والحد المجاني."
                failed > 0 -> "تم تحليل $analyzed صورة وفشل تحليل $failed صورة. آخر خطأ: " +
                    (lastErrorMessage ?: "غير معروف")
                else -> null
            },
            modelUsed = selectedModels.joinToString(", "),
            imageAnalyses = allAnalyses,
            savedTrainingSamples = savedSamples
        )
    }

    private fun decodeForVision(bytes: ByteArray): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "صيغة صورة غير مدعومة" }
        var sample = 1
        while (bounds.outWidth / sample > 1024 || bounds.outHeight / sample > 1024) sample *= 2
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
        ) ?: throw IllegalStateException("تعذر تجهيز الصورة")
    }

    private fun postJson(apiKey: String, body: JSONObject): JSONObject {
        val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 25000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("HTTP-Referer", "https://github.com/MIX-GOLD/ofoq-smart-apk")
            setRequestProperty("X-Title", "OfoqSmart Android")
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = try {
                JSONObject(responseText)
            } catch (_: Exception) {
                throw IllegalStateException("استجابة الخادم غير صالحة (HTTP $code)")
            }
            if (code !in 200..299) {
                val message = json.optJSONObject("error")?.optString("message") ?: "HTTP $code"
                throw IllegalStateException(message)
            }
            return json
        } finally {
            connection.disconnect()
        }
    }

    private fun buildPrompt(imageCount: Int): String = """
        You are an expert anime illustration and Danbooru-style image tagger.
        Analyze all $imageCount attached images directly. Treat them as separate images.

        Return ONLY one valid JSON object with this schema:
        {
          "images": [
            {
              "image_index": 1,
              "adult_status": "clearly_adult | age_ambiguous_or_underage | not_applicable",
              "description": "A concise factual description of only the visible image content.",
              "tags": ["tag_one", "tag_two"]
            }
          ],
          "common_tags": ["tag_shared_by_every_image"]
        }

        DESCRIPTION QUALITY:
        - Write 1-3 concise English sentences for EACH image, preferably 25-70 words when detail permits.
        - Identify the character and franchise only when visually reliable.
        - Describe the main subject, visible action or pose, expression, camera framing/angle, appearance, clothing and setting when visible.
        - Mention uncertainty instead of guessing. Do not invent names, relationships, hidden actions, story events, exact locations or off-screen details.
        - The description must match that image only, not the whole batch.
        - For age-ambiguous or underage characters, use neutral, non-sexual descriptions.

        TAG QUALITY:
        - Use concise, established English Danbooru-style tags; use lowercase_with_underscores.
        - Aim for 12-35 useful tags PER IMAGE when the visible details support that many.
        - Put the most identifying tags first: known character, franchise/source, main subject, then scene/action, pose, camera angle, expression, appearance, clothing, background and art style.
        - Prefer precise recognized tags over vague prose, duplicates, synonyms and filler.

        ADULT / NSFW RULES:
        - Adult NSFW tagging IS supported; do not omit adult content merely because it is sexual.
        - For clearly adult depicted people/characters, tag visible nudity, sexual activity, sexual position and explicitness using accurate English tags.
        - If any depicted person in a particular image is underage, childlike, or age-ambiguous, that image must receive NO sexual, erotic, nude, fetish or explicit tags.
        - Evaluate age safety separately for each image. If unsure, use age_ambiguous_or_underage.

        COMMON TAGS:
        - "common_tags" must contain only tags visibly true in EVERY image in this batch.
        - Do not add commentary, markdown fences or any text outside the JSON object.
    """.trimIndent()

    private fun parseResponse(raw: String, imageCount: Int): List<OpenRouterImageAnalysis> {
        val cleaned = raw.trim()
            .removePrefix("\u0060\u0060\u0060json")
            .removePrefix("\u0060\u0060\u0060")
            .removeSuffix("\u0060\u0060\u0060")
            .trim()
        val jsonStart = cleaned.indexOf('{')
        val jsonEnd = cleaned.lastIndexOf('}')
        val json = if (jsonStart >= 0 && jsonEnd > jsonStart) cleaned.substring(jsonStart, jsonEnd + 1) else cleaned
        val obj = JSONObject(json)

        fun cleanTags(array: JSONArray?, allowAdultTags: Boolean): List<String> {
            if (array == null) return emptyList()
            val result = linkedSetOf<String>()
            for (i in 0 until array.length()) {
                val tag = array.optString(i).trim().lowercase()
                    .replace(Regex("[^a-z0-9_ -]"), "")
                    .replace(Regex("\\s+"), "_")
                if (tag.length !in 2..48) continue
                if (tag in setOf("image", "picture", "art", "artwork", "person", "unknown", "none", "null")) continue
                if (!allowAdultTags && isAdultSexualTag(tag)) continue
                result.add(tag)
            }
            return result.toList()
        }

        fun safeAdultStatus(rawStatus: String): String {
            val status = rawStatus.trim().lowercase().replace(Regex("[^a-z_]"), "")
            return when (status) {
                "clearly_adult" -> "clearly_adult"
                "not_applicable" -> "not_applicable"
                else -> "age_ambiguous_or_underage"
            }
        }

        val commonTags = obj.optJSONArray("common_tags")
        val images = obj.optJSONArray("images") ?: obj.optJSONArray("per_image")
        val results = mutableListOf<OpenRouterImageAnalysis>()

        if (images != null) {
            for (i in 0 until images.length()) {
                val item = images.optJSONObject(i) ?: continue
                val adultStatus = safeAdultStatus(item.optString("adult_status"))
                val perImageTags = cleanTags(item.optJSONArray("tags"), adultStatus == "clearly_adult")
                val sharedTags = cleanTags(commonTags, adultStatus == "clearly_adult")
                val description = item.optString("description")
                    .ifBlank { item.optString("caption") }
                    .trim()
                    .take(1800)
                val requestedIndex = item.optInt("image_index", i + 1)
                val imageIndex = if (requestedIndex in 1..imageCount) requestedIndex else i + 1
                val tags = (perImageTags + sharedTags).distinct()
                if (tags.isNotEmpty() || description.isNotBlank()) {
                    results.add(OpenRouterImageAnalysis(imageIndex, adultStatus, description, tags))
                }
            }
        } else {
            val globalStatus = safeAdultStatus(obj.optString("adult_status"))
            val allowAdultTags = globalStatus == "clearly_adult"
            val globalTags = (
                cleanTags(obj.optJSONArray("tags"), allowAdultTags) +
                    cleanTags(commonTags, allowAdultTags)
                ).distinct()
            val description = obj.optString("description").trim().take(1800)
            for (i in 0 until imageCount) {
                if (globalTags.isNotEmpty() || description.isNotBlank()) {
                    results.add(OpenRouterImageAnalysis(i + 1, globalStatus, description, globalTags))
                }
            }
        }
        return results
    }

    private fun isAdultSexualTag(tag: String): Boolean {
        val sexualTags = setOf(
            "nsfw", "nudity", "nude", "naked", "topless", "bottomless", "explicit",
            "erotic", "sexual", "sex", "sex_act", "sexual_intercourse", "intercourse",
            "penetration", "vaginal_penetration", "anal_penetration", "oral_sex", "blowjob",
            "fellatio", "cunnilingus", "masturbation", "orgasm", "cum", "cumshot",
            "ejaculation", "ahegao", "doggy_style", "cowgirl", "cowgirl_position",
            "reverse_cowgirl", "missionary", "side_sex", "piledriver", "piledriver_position",
            "hentai", "vaginal", "anal", "penis", "vagina", "pussy", "nipples",
            "areola", "breasts_exposed", "underboob", "underwear_only", "lingerie",
            "large_breasts", "big_breasts", "huge_breasts", "breast_grab", "nipple_slip"
        )
        if (tag in sexualTags) return true
        return tag.startsWith("sex_") ||
            tag.startsWith("sexual_") ||
            tag.endsWith("_penetration") ||
            tag.endsWith("_sex") ||
            tag.startsWith("cum_")
    }
}

object OpenRouterKeyStore {
    private const val PREFS = "ofoq_openrouter_secure"
    private const val KEY_NAME = "ofoq_openrouter_aes_key"
    private const val VALUE_NAME = "api_key_ciphertext"
    private const val MODEL_NAME = "vision_model_id"

    fun getModel(context: Context): String {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(MODEL_NAME, OpenRouterVisionAnalyzer.DEFAULT_MODEL)
            ?.trim()
            .orEmpty()
        return raw.ifBlank { OpenRouterVisionAnalyzer.DEFAULT_MODEL }.take(120)
    }

    fun saveModel(context: Context, modelId: String) {
        val clean = modelId.trim().replace(Regex("\\s+"), "").take(120)
            .ifBlank { OpenRouterVisionAnalyzer.DEFAULT_MODEL }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(MODEL_NAME, clean).apply()
    }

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
