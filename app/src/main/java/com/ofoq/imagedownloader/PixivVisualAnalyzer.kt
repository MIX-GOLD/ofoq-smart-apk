package com.ofoq.imagedownloader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import java.util.Locale
import java.util.concurrent.TimeUnit

data class PixivVisualLabelScore(
    val text: String,
    val imageCount: Int,
    val averageConfidence: Float
)

data class PixivVisualAnalysisResult(
    val requestedCount: Int,
    val analyzedCount: Int,
    val failedCount: Int,
    val labels: List<PixivVisualLabelScore>
)

object PixivVisualAnalyzer {
    private data class MutableScore(
        var images: Int = 0,
        var confidenceTotal: Float = 0f
    )

    fun analyze(
        context: Context,
        imageUrls: List<String>,
        sourcePageUrl: String,
        onProgress: (finished: Int, total: Int, currentUrl: String) -> Unit
    ): PixivVisualAnalysisResult {
        val urls = imageUrls.filter { it.startsWith("http://") || it.startsWith("https://") }.distinct()
        if (urls.isEmpty()) return PixivVisualAnalysisResult(0, 0, 0, emptyList())

        val stats = linkedMapOf<String, MutableScore>()
        var analyzedCount = 0
        var failedCount = 0
        val labeler: ImageLabeler = ImageLabeling.getClient(
            ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.35f)
                .build()
        )

        try {
            urls.forEachIndexed { index, imageUrl ->
                var bitmap: Bitmap? = null
                try {
                    val fetched = ImageNetworkHelper.fetchBytes(imageUrl, sourcePageUrl)
                        ?: throw IllegalStateException("image download failed")

                    if (fetched.first.isEmpty() || fetched.first.size > 35 * 1024 * 1024) {
                        throw IllegalStateException("image size is invalid or too large")
                    }

                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(fetched.first, 0, fetched.first.size, bounds)
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                        throw IllegalStateException("image could not be decoded")
                    }

                    var sample = 1
                    while (bounds.outWidth / sample > 720 || bounds.outHeight / sample > 720) {
                        sample *= 2
                    }
                    bitmap = BitmapFactory.decodeByteArray(
                        fetched.first,
                        0,
                        fetched.first.size,
                        BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = Bitmap.Config.RGB_565
                        }
                    ) ?: throw IllegalStateException("bitmap decode failed")

                    val input = InputImage.fromBitmap(bitmap, 0)
                    val labels = Tasks.await(labeler.process(input), 35, TimeUnit.SECONDS)

                    val labelsForThisImage = labels
                        .filter { it.text.isNotBlank() && it.confidence >= 0.35f }
                        .distinctBy { it.text.trim().lowercase(Locale.US) }

                    if (labelsForThisImage.isEmpty()) {
                        failedCount++
                    } else {
                        analyzedCount++
                        labelsForThisImage.forEach { label ->
                            val key = label.text.trim().lowercase(Locale.US)
                            val score = stats.getOrPut(key) { MutableScore() }
                            score.images++
                            score.confidenceTotal += label.confidence
                        }
                    }
                } catch (_: Exception) {
                    failedCount++
                } finally {
                    bitmap?.recycle()
                    onProgress(index + 1, urls.size, imageUrl)
                }
            }
        } finally {
            try { labeler.close() } catch (_: Exception) {}
        }

        val sorted = stats.map { (label, score) ->
            PixivVisualLabelScore(
                text = label,
                imageCount = score.images,
                averageConfidence = if (score.images > 0) score.confidenceTotal / score.images else 0f
            )
        }.sortedWith(
            compareByDescending<PixivVisualLabelScore> { it.imageCount }
                .thenByDescending { it.averageConfidence }
        )

        return PixivVisualAnalysisResult(
            requestedCount = urls.size,
            analyzedCount = analyzedCount,
            failedCount = failedCount,
            labels = sorted
        )
    }

    fun buildSuggestedTitle(
        labels: List<PixivVisualLabelScore>,
        fallbackTitle: String
    ): String {
        val generic = setOf(
            "art", "artwork", "illustration", "drawing", "painting", "visual arts",
            "cartoon", "anime", "manga", "comic book", "comics", "fiction",
            "fictional character", "character", "person", "people", "human",
            "face", "photography", "image", "graphics"
        )
        val meaningful = labels
            .filter { it.text !in generic && it.text.length in 2..32 }
            .take(3)
            .map { it.text.replace(Regex("\\s+"), " ").trim() }

        val style = labels.firstOrNull {
            it.text in setOf("anime", "manga", "cartoon", "comic book", "illustration")
        }?.text

        if (meaningful.isEmpty()) {
            return fallbackTitle.replace(Regex("\\s+"), " ").trim().take(80)
        }

        val subject = meaningful.joinToString(" + ") { word ->
            word.split(" ").joinToString(" ") { part ->
                part.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
            }
        }
        val stylePrefix = when (style) {
            "anime", "manga" -> "Anime"
            "cartoon", "comic book" -> "Illustrated"
            "illustration" -> "Illustration"
            else -> ""
        }
        val result = if (stylePrefix.isNotBlank()) "$stylePrefix — $subject" else subject
        return result.take(80)
    }

    fun toKeyboardSafeTitle(title: String): String {
        val ascii = title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9 ]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(52)
        return ascii.ifBlank { "pixiv collection" }
    }
}
