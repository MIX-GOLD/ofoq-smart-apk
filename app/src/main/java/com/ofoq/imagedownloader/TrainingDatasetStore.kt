package com.ofoq.imagedownloader

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class TrainingSample(
    val id: String,
    val imagePath: String,
    val sourceImageUrl: String,
    val sourcePageUrl: String,
    val artworkTitle: String,
    val teacherModel: String,
    val teacherPromptVersion: String,
    val teacherDescription: String,
    val finalDescription: String,
    val teacherTags: List<String>,
    val finalTags: List<String>,
    val pixivTags: List<String>,
    val adultStatus: String,
    val reviewStatus: String,
    val createdAt: Long,
    val imageSha256: String,
    val imageBytes: Long
)

data class TrainingDatasetStats(
    val totalSamples: Int,
    val pendingSamples: Int,
    val approvedSamples: Int,
    val rejectedSamples: Int,
    val storageBytes: Long
)

object TrainingDatasetStore {
    private const val PREFS = "ofoq_training_dataset"
    private const val KEY_COLLECTION_ENABLED = "collection_enabled"
    private const val SCHEMA_VERSION = 1

    fun isCollectionEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_COLLECTION_ENABLED, false)

    fun setCollectionEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_COLLECTION_ENABLED, enabled).apply()
    }

    private fun samplesDirectory(context: Context): File =
        File(File(context.noBackupFilesDir, "ofoq_training_dataset"), "samples")

    fun saveSampleFromPreparedFile(
        context: Context,
        preparedImage: File,
        sourceImageUrl: String,
        sourcePageUrl: String,
        artworkTitle: String,
        teacherModel: String,
        teacherPromptVersion: String,
        teacherDescription: String,
        teacherTags: List<String>,
        pixivTags: List<String>,
        adultStatus: String
    ): TrainingSample? {
        if (!isCollectionEnabled(context) || !preparedImage.isFile || preparedImage.length() <= 0L) {
            return null
        }

        return try {
            val root = samplesDirectory(context)
            if (!root.exists() && !root.mkdirs()) return null
            val imageHash = sha256(preparedImage)

            val duplicate = root.listFiles()?.asSequence()
                ?.filter { it.isDirectory }
                ?.mapNotNull { readSample(it) }
                ?.firstOrNull { it.imageSha256 == imageHash }
            if (duplicate != null) return null

            val sampleId = UUID.randomUUID().toString()
            val sampleFolder = File(root, sampleId)
            if (!sampleFolder.mkdirs()) return null

            val imageFile = File(sampleFolder, "image.jpg")
            preparedImage.copyTo(imageFile, overwrite = false)
            val now = System.currentTimeMillis()
            val normalizedTeacherTags = normalizeTags(teacherTags)
            val sample = TrainingSample(
                id = sampleId,
                imagePath = imageFile.absolutePath,
                sourceImageUrl = sanitizeSourceUrl(sourceImageUrl),
                sourcePageUrl = sanitizeSourceUrl(sourcePageUrl),
                artworkTitle = artworkTitle.trim().take(180),
                teacherModel = teacherModel.trim().take(180),
                teacherPromptVersion = teacherPromptVersion.trim().take(80),
                teacherDescription = teacherDescription.trim().take(1800),
                finalDescription = teacherDescription.trim().take(1800),
                teacherTags = normalizedTeacherTags,
                finalTags = normalizedTeacherTags,
                pixivTags = normalizeTags(pixivTags),
                adultStatus = adultStatus.ifBlank { "age_ambiguous_or_underage" },
                reviewStatus = "pending",
                createdAt = now,
                imageSha256 = imageHash,
                imageBytes = imageFile.length()
            )
            writeSample(sampleFolder, sample)
            sample
        } catch (_: Exception) {
            null
        }
    }

    fun getAll(context: Context): List<TrainingSample> {
        val root = samplesDirectory(context)
        if (!root.isDirectory) return emptyList()
        return root.listFiles()?.asSequence()
            ?.filter { it.isDirectory }
            ?.mapNotNull { readSample(it) }
            ?.sortedByDescending { it.createdAt }
            ?.toList()
            ?: emptyList()
    }

    fun getStats(context: Context): TrainingDatasetStats {
        val samples = getAll(context)
        val root = File(context.noBackupFilesDir, "ofoq_training_dataset")
        return TrainingDatasetStats(
            totalSamples = samples.size,
            pendingSamples = samples.count { it.reviewStatus == "pending" },
            approvedSamples = samples.count { it.reviewStatus == "approved" },
            rejectedSamples = samples.count { it.reviewStatus == "rejected" },
            storageBytes = directorySize(root)
        )
    }

    fun updateReview(
        context: Context,
        sampleId: String,
        finalDescription: String,
        finalTags: List<String>,
        reviewStatus: String
    ): Boolean {
        val safeStatus = reviewStatus.takeIf { it in setOf("pending", "approved", "rejected") }
            ?: "pending"
        val folder = File(samplesDirectory(context), sampleId)
        val metadata = File(folder, "sample.json")
        if (!metadata.isFile) return false
        return try {
            val json = JSONObject(metadata.readText(Charsets.UTF_8))
            json.put("final_description", finalDescription.trim().take(1800))
            json.put("final_tags", tagsToJson(normalizeTags(finalTags)))
            json.put("review_status", safeStatus)
            json.put("reviewed_at", System.currentTimeMillis())
            writeJsonAtomically(metadata, json)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun deleteSample(context: Context, sampleId: String): Boolean {
        val folder = File(samplesDirectory(context), sampleId)
        if (!folder.exists()) return false
        return folder.deleteRecursively()
    }

    fun writeApprovedDataset(context: Context, destination: OutputStream): Int {
        val approved = getAll(context).filter {
            it.reviewStatus == "approved" &&
                File(it.imagePath).isFile &&
                (it.finalDescription.isNotBlank() || it.finalTags.isNotEmpty())
        }
        if (approved.isEmpty()) {
            throw IllegalStateException("لا توجد عينات معتمدة للتصدير بعد")
        }

        ZipOutputStream(BufferedOutputStream(destination)).use { zip ->
            val manifestSamples = JSONArray()
            val jsonLines = StringBuilder()

            approved.forEach { sample ->
                val prefix = "samples/${sample.id}/"
                val imageEntryName = prefix + "image.jpg"
                zip.putNextEntry(ZipEntry(imageEntryName))
                BufferedInputStream(FileInputStream(sample.imagePath)).use { input ->
                    input.copyTo(zip)
                }
                zip.closeEntry()

                val metadata = sampleToJson(sample)
                zip.putNextEntry(ZipEntry(prefix + "sample.json"))
                zip.write(metadata.toString(2).toByteArray(Charsets.UTF_8))
                zip.closeEntry()

                manifestSamples.put(JSONObject().apply {
                    put("id", sample.id)
                    put("image", imageEntryName)
                    put("status", sample.reviewStatus)
                    put("teacher_model", sample.teacherModel)
                    put("teacher_prompt_version", sample.teacherPromptVersion)
                    put("created_at", sample.createdAt)
                })

                val trainingText = buildString {
                    if (sample.finalDescription.isNotBlank()) append(sample.finalDescription)
                    if (sample.finalTags.isNotEmpty()) {
                        if (isNotEmpty()) append("\n")
                        append("Tags: ")
                        append(sample.finalTags.joinToString(", "))
                    }
                }
                val line = JSONObject().apply {
                    put("image", imageEntryName)
                    put("text", trainingText)
                    put("description", sample.finalDescription)
                    put("tags", tagsToJson(sample.finalTags))
                    put("teacher_model", sample.teacherModel)
                    put("source_page", sample.sourcePageUrl)
                    put("adult_status", sample.adultStatus)
                    put("review_status", sample.reviewStatus)
                }
                jsonLines.append(line.toString()).append('\n')
            }

            val manifest = JSONObject().apply {
                put("dataset_name", "OfoqImages Teacher-Reviewed Image Tags")
                put("schema_version", SCHEMA_VERSION)
                put("created_at", System.currentTimeMillis())
                put("sample_count", approved.size)
                put("samples", manifestSamples)
            }
            zip.putNextEntry(ZipEntry("dataset_manifest.json"))
            zip.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("train.jsonl"))
            zip.write(jsonLines.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            val readme = """
                OfoqImages training dataset
                ===========================

                This export contains only samples explicitly approved in the app.
                Each sample includes the image and a JSON record with the original
                teacher output and the user's reviewed final description and tags.

                train.jsonl is a simple image-to-text starting format for a future
                vision-language fine-tuning pipeline. It is not a trained model.

                Use only images that you own or have permission to use for training.
                Keep age-ambiguous or underage fictional characters out of any
                sexualized training labels. The app filters sexual tags for those
                samples, but the dataset should still be reviewed before training.

                No OpenRouter API key is included in this export.
            """.trimIndent()
            zip.putNextEntry(ZipEntry("README.txt"))
            zip.write(readme.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.finish()
        }
        return approved.size
    }

    private fun readSample(folder: File): TrainingSample? {
        val metadata = File(folder, "sample.json")
        val image = File(folder, "image.jpg")
        if (!metadata.isFile || !image.isFile) return null
        return try {
            val json = JSONObject(metadata.readText(Charsets.UTF_8))
            TrainingSample(
                id = json.optString("id", folder.name),
                imagePath = image.absolutePath,
                sourceImageUrl = json.optString("source_image_url"),
                sourcePageUrl = json.optString("source_page_url"),
                artworkTitle = json.optString("artwork_title"),
                teacherModel = json.optString("teacher_model"),
                teacherPromptVersion = json.optString("teacher_prompt_version"),
                teacherDescription = json.optString("teacher_description"),
                finalDescription = json.optString("final_description"),
                teacherTags = jsonArrayToTags(json.optJSONArray("teacher_tags")),
                finalTags = jsonArrayToTags(json.optJSONArray("final_tags")),
                pixivTags = jsonArrayToTags(json.optJSONArray("pixiv_tags")),
                adultStatus = json.optString("adult_status", "age_ambiguous_or_underage"),
                reviewStatus = json.optString("review_status", "pending")
                    .takeIf { it in setOf("pending", "approved", "rejected") } ?: "pending",
                createdAt = json.optLong("created_at", 0L),
                imageSha256 = json.optString("image_sha256"),
                imageBytes = image.length()
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun writeSample(folder: File, sample: TrainingSample) {
        val metadata = File(folder, "sample.json")
        writeJsonAtomically(metadata, sampleToJson(sample))
    }

    private fun sampleToJson(sample: TrainingSample): JSONObject =
        JSONObject().apply {
            put("schema_version", SCHEMA_VERSION)
            put("id", sample.id)
            put("image_file", "image.jpg")
            put("source_image_url", sample.sourceImageUrl)
            put("source_page_url", sample.sourcePageUrl)
            put("artwork_title", sample.artworkTitle)
            put("teacher_model", sample.teacherModel)
            put("teacher_prompt_version", sample.teacherPromptVersion)
            put("teacher_description", sample.teacherDescription)
            put("final_description", sample.finalDescription)
            put("teacher_tags", tagsToJson(sample.teacherTags))
            put("final_tags", tagsToJson(sample.finalTags))
            put("pixiv_tags", tagsToJson(sample.pixivTags))
            put("adult_status", sample.adultStatus)
            put("review_status", sample.reviewStatus)
            put("created_at", sample.createdAt)
            put("image_sha256", sample.imageSha256)
            put("image_bytes", sample.imageBytes)
        }

    private fun writeJsonAtomically(destination: File, json: JSONObject) {
        val temp = File(destination.parentFile, destination.name + ".tmp")
        FileOutputStream(temp).use { output ->
            output.write(json.toString(2).toByteArray(Charsets.UTF_8))
            output.fd.sync()
        }
        if (!temp.renameTo(destination)) {
            temp.copyTo(destination, overwrite = true)
            temp.delete()
        }
    }

    private fun tagsToJson(tags: List<String>): JSONArray =
        JSONArray().apply { tags.forEach { put(it) } }

    private fun jsonArrayToTags(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optString(index).trim().takeIf { it.isNotBlank() }
        }.distinct()
    }

    private fun sanitizeSourceUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        return try {
            Uri.parse(trimmed).buildUpon().clearQuery().fragment(null).build().toString().take(1200)
        } catch (_: Exception) {
            ""
        }
    }

    private fun normalizeTags(tags: List<String>): List<String> =
        tags.map { it.trim().removePrefix("#").trim().lowercase(Locale.ROOT) }
            .filter { it.length in 2..64 }
            .distinct()
            .take(100)

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(BufferedInputStream(FileInputStream(file)), digest).use { input ->
            val buffer = ByteArray(16 * 1024)
            while (input.read(buffer) != -1) Unit
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun directorySize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { directorySize(it) } ?: 0L
    }
}
