package com.ofoq.imagedownloader

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import android.webkit.CookieManager
import android.webkit.URLUtil
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class DownloadRecord(
    val title: String,
    val imageUrl: String,
    val pageUrl: String,
    val format: String,
    val timestamp: String
)

data class BrowserTabGroupItem(
    val id: String,
    val name: String,
    val colorHex: String
)

data class BrowserTabItem(
    val id: String,
    var title: String,
    var url: String,
    var groupId: String? = null,
    var isIncognito: Boolean = false
)

data class BrowserTabsWorkspaceState(
    val tabs: MutableList<BrowserTabItem>,
    val groups: MutableList<BrowserTabGroupItem>,
    var activeTabId: String
)

object AppSessionData {
    var pendingImages: List<String> = emptyList()
    var pendingPageUrl: String = ""
    var pendingPageTitle: String = ""
    var isLiveScanning: Boolean = false
    var liveScanPct: Int = 0
    var liveScanListener: (() -> Unit)? = null
    var isGalleryOpen: Boolean = false
    var clearScanStateOnBrowserResume: Boolean = false

    var pendingImgbbAlbumTitle: String? = null
    var pendingImgbbAlbumDesc: String? = null
    var pendingImgbbAlbumPrivacy: String = "public"
    var pendingImgbbBatchUris: List<Uri> = emptyList()
    var pendingImgbbImageUrls: List<String> = emptyList()
    var pendingImgbbSourceUrls: List<String> = emptyList()
    var pendingImgbbBatchFolderTitle: String = ""
    var pendingImgbbBatchTotal: Int = 0
    var pendingImgbbCreateAlbumAfterUpload: Boolean = false
    var pendingImgbbUploadStarted: Boolean = false
    var pendingImgbbUploadFinished: Boolean = false
    var pendingImgbbAlbumCreateStarted: Boolean = false
    var pendingImgbbBaselineCaptured: Boolean = false
    var pendingImgbbExistingImageKeys: List<String> = emptyList()
    var pendingReturnPixivUrl: String = ""

    var pendingFreeimageBatchId: String = ""
    var pendingFreeimageExpectedCount: Int = 0
    var pendingFreeimageFileNames: List<String> = emptyList()
    var pendingFreeimageBaselineImageUrls: List<String> = emptyList()
    var pendingFreeimageImageUrls: List<String> = emptyList()
    var pendingFreeimageStartedAt: Long = 0L
    var pendingFreeimageUploadCompleteAt: Long = 0L
    var pendingFreeimageUploadStarted: Boolean = false
    var pendingFreeimageBatchUris: List<Uri> = emptyList()
    var pendingFreeimageFilesDelivered: Boolean = false
    var pendingFreeimageAutoUpload: Boolean = false
    var pendingFreeimageLocalFolderPath: String = ""
    var pendingFreeimageLocalFolderReady: Boolean = false
    var pendingFreeimageSavedCount: Int = 0
    var pendingFreeimageAlbumTitle: String = ""
    var pendingFreeimageAlbumDescription: String = ""
    var pendingFreeimageCreateAlbumFirst: Boolean = false
    var pendingFreeimageAlbumSubmitted: Boolean = false
    var pendingFreeimageAlbumCreatedUrl: String = ""
    var pendingFreeimageAlbumMenuOpened: Boolean = false
    val createdFreeimageAlbumTitlesSession: MutableSet<String> = mutableSetOf()

    var browserAiAutoActive: Boolean = false
    var galleryAiAutoActive: Boolean = false
    var aiAutoTaskRunning: Boolean = false

    var pendingAiAutoCreateImgBBAlbum: Boolean = false
    var pendingAiAutoAlbumAutomationStarted: Boolean = false
    var pendingAiAutoAlbumName: String = ""
    var pendingAiAutoAlbumDescription: String = ""
    var pendingAiAutoAlbumSourcePage: String = ""
    var pendingAiAutoImageUrls: List<String> = emptyList()
    var pendingAiAutoSaveToWebImage: Boolean = false

    var pendingPixivOriginalTitle: String = ""
    var pendingPixivAuthor: String = ""
    var pendingPixivSourceUrl: String = ""
    var pendingPixivOriginalTags: List<String> = emptyList()
    var pendingPixivArtworkImageUrls: List<String> = emptyList()
    var pendingPixivAnalyzedTitle: String = ""
    var pendingPixivAnalyzedTags: List<String> = emptyList()

    fun normalizeFreeimageAlbumTitleKey(rawTitle: String): String =
        rawTitle.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    fun hasCreatedFreeimageAlbumTitleInSession(rawTitle: String): Boolean {
        val key = normalizeFreeimageAlbumTitleKey(rawTitle)
        return key.isNotBlank() && createdFreeimageAlbumTitlesSession.contains(key)
    }

    fun recordCreatedFreeimageAlbumTitleInSession(rawTitle: String) {
        val key = normalizeFreeimageAlbumTitleKey(rawTitle)
        if (key.isNotBlank()) createdFreeimageAlbumTitlesSession.add(key)
    }

    fun resetPendingFreeimageUpload() {
        pendingFreeimageBatchId = ""
        pendingFreeimageExpectedCount = 0
        pendingFreeimageFileNames = emptyList()
        pendingFreeimageBaselineImageUrls = emptyList()
        pendingFreeimageImageUrls = emptyList()
        pendingFreeimageStartedAt = 0L
        pendingFreeimageUploadCompleteAt = 0L
        pendingFreeimageUploadStarted = false
        pendingFreeimageBatchUris = emptyList()
        pendingFreeimageFilesDelivered = false
        pendingFreeimageAutoUpload = false
        pendingFreeimageLocalFolderPath = ""
        pendingFreeimageLocalFolderReady = false
        pendingFreeimageSavedCount = 0
        pendingFreeimageAlbumTitle = ""
        pendingFreeimageAlbumDescription = ""
        pendingFreeimageCreateAlbumFirst = false
        pendingFreeimageAlbumSubmitted = false
        pendingFreeimageAlbumCreatedUrl = ""
        pendingFreeimageAlbumMenuOpened = false
    }

    fun resetPendingAiAutoImgBBFlow() {
        pendingAiAutoCreateImgBBAlbum = false
        pendingAiAutoAlbumAutomationStarted = false
        pendingAiAutoAlbumName = ""
        pendingAiAutoAlbumDescription = ""
        pendingAiAutoAlbumSourcePage = ""
        pendingAiAutoImageUrls = emptyList()
        pendingAiAutoSaveToWebImage = false
    }

    fun resetPendingImgbbAutomation() {
        pendingImgbbAlbumTitle = null
        pendingImgbbAlbumDesc = null
        pendingImgbbAlbumPrivacy = "public"
        pendingImgbbBatchUris = emptyList()
        pendingImgbbImageUrls = emptyList()
        pendingImgbbSourceUrls = emptyList()
        pendingImgbbBatchFolderTitle = ""
        pendingImgbbBatchTotal = 0
        pendingImgbbCreateAlbumAfterUpload = false
        pendingImgbbUploadStarted = false
        pendingImgbbUploadFinished = false
        pendingImgbbAlbumCreateStarted = false
        pendingImgbbBaselineCaptured = false
        pendingImgbbExistingImageKeys = emptyList()
        pendingReturnPixivUrl = ""
    }

    fun clearPendingPixivMetadata() {
        pendingPixivOriginalTitle = ""
        pendingPixivAuthor = ""
        pendingPixivSourceUrl = ""
        pendingPixivOriginalTags = emptyList()
        pendingPixivArtworkImageUrls = emptyList()
        pendingPixivAnalyzedTitle = ""
        pendingPixivAnalyzedTags = emptyList()
    }

    fun resetForLiveScan(url: String, title: String) {
        pendingImages = emptyList()
        pendingPageUrl = url
        pendingPageTitle = title
        isLiveScanning = true
        liveScanPct = 8
        isGalleryOpen = true
        clearScanStateOnBrowserResume = false
        liveScanListener?.invoke()
    }

    fun clearLiveScanState() {
        pendingImages = emptyList()
        isLiveScanning = false
        liveScanPct = 0
        isGalleryOpen = false
        clearScanStateOnBrowserResume = true
        liveScanListener = null
    }

    fun appendLiveImages(urls: List<String>, pct: Int, done: Boolean) {
        if (!isGalleryOpen || clearScanStateOnBrowserResume) return
        pendingImages = (pendingImages + urls).distinct()
        liveScanPct = pct.coerceIn(0, 100)
        isLiveScanning = !done
        liveScanListener?.invoke()
    }
}

object AppSettingsStore {
    private const val PREFS = "ofoq_prefs"
    private const val KEY_HOME_MODE = "default_home_mode"
    private const val KEY_DEFAULT_FORMAT = "default_format"
    private const val KEY_DEEP_SCAN = "deep_scan_enabled"
    private const val KEY_FULL_RES = "prefer_full_res"
    private const val KEY_MIN_200 = "filter_min_200"
    private const val KEY_AI_AUTO_CLEAN = "ai_auto_clean_enabled"
    private const val KEY_AI_CLEANED_COUNT = "ai_cleaned_count"
    private const val KEY_AI_PAGE_DIRECTION = "ai_page_direction"
    private const val KEY_AI_DELETE_SPEED = "ai_delete_speed"
    private const val KEY_AI_PAGE_SPEED = "ai_page_speed"
    private const val KEY_AI_DELETE_DELAY_MS = "ai_delete_delay_ms"
    private const val KEY_AI_PAGE_DELAY_MS = "ai_page_delay_ms"
    private const val KEY_AI_AUTO_FOLDER = "ai_auto_folder_enabled"
    private const val KEY_AI_AUTO_MODE = "ai_auto_mode"
    private const val KEY_AI_AUTO_IMGBB = "ai_auto_imgbb_album_enabled"
    private const val KEY_AI_AUTO_QUALITY_MODE = "ai_auto_quality_mode"
    private const val KEY_IMGBB_PROFILE_URL = "imgbb_profile_url"
    private const val KEY_FREEIMAGE_PROFILE_URL = "freeimage_profile_url"
    private const val KEY_AI_TAGS_API_URL = "ai_tags_api_url"
    private const val KEY_KEYBOARD_TYPING_ENABLED = "keyboard_typing_enabled"
    private const val KEY_GAL_HIDE_ADS = "gallery_hide_ads"
    private const val KEY_GAL_DEDUPE = "gallery_remove_duplicates"
    private const val KEY_GAL_DEDUPE_MODE = "gallery_duplicate_quality"
    private const val KEY_GAL_MIN_W = "gallery_min_width_px"
    private const val KEY_GAL_MIN_H = "gallery_min_height_px"
    private const val KEY_GAL_SORT_KEY = "gallery_sort_key"
    private const val KEY_GAL_SORT_DIR = "gallery_sort_dir"
    private const val KEY_GAL_ALLOWED_EXTS = "gallery_allowed_exts"
    private const val KEY_GAL_SPAN_COLS = "gallery_span_columns"
    private const val KEY_GAL_STAGGERED = "gallery_is_staggered"
    private const val KEY_GAL_PRIORITY = "gallery_priority_mode"
    private const val KEY_GAL_FILENAME_RULE = "gallery_filename_rule"
    private const val KEY_GAL_CUSTOM_PREFIX = "gallery_custom_prefix"
    private const val KEY_GAL_CUSTOM_START = "gallery_custom_start"
    private const val KEY_GAL_CUSTOM_ZEROPAD = "gallery_custom_zeropad"
    private const val KEY_GAL_TEMPLATE = "gallery_filename_template"

    fun getDefaultHomeUrl(context: Context): String {
        return when (getHomeMode(context)) {
            "pixiv" -> "https://www.pixiv.net/"
            "images" -> "https://www.google.com/imghp"
            else -> "https://www.google.com/"
        }
    }

    fun getHomeMode(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_HOME_MODE, "google") ?: "google"

    fun setHomeMode(context: Context, mode: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_HOME_MODE, mode).apply()
    }

    fun getDefaultFormat(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_DEFAULT_FORMAT, "original") ?: "original"

    fun setDefaultFormat(context: Context, fmt: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_DEFAULT_FORMAT, fmt).apply()
    }

    fun getAiAutoQualityMode(context: Context): String {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_AI_AUTO_QUALITY_MODE, "best") ?: "best"
        return if (raw == "lowest") "lowest" else "best"
    }

    fun setAiAutoQualityMode(context: Context, mode: String) {
        val safe = if (mode == "lowest") "lowest" else "best"
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_AI_AUTO_QUALITY_MODE, safe).apply()
    }

    fun isDeepScanEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEEP_SCAN, true)

    fun setDeepScanEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_DEEP_SCAN, enabled).apply()
    }

    fun isPreferFullRes(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_FULL_RES, true)

    fun setPreferFullRes(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_FULL_RES, enabled).apply()
    }

    fun isFilterMin200(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_MIN_200, false)

    fun setFilterMin200(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_MIN_200, enabled).apply()
    }

    fun isAiAutoCleanEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_AI_AUTO_CLEAN, false)

    fun setAiAutoCleanEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AI_AUTO_CLEAN, enabled).apply()
    }

    fun getAiCleanedCount(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_AI_CLEANED_COUNT, 0)

    fun addAiCleanedCount(context: Context, delta: Int): Int {
        val next = (getAiCleanedCount(context) + delta).coerceAtLeast(0)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_AI_CLEANED_COUNT, next).apply()
        return next
    }

    fun getAiPageDirection(context: Context): String {
        val v = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_AI_PAGE_DIRECTION, "off") ?: "off"
        return if (v == "next" || v == "prev" || v == "off") v else "off"
    }

    fun setAiPageDirection(context: Context, dir: String) {
        val safe = if (dir == "next" || dir == "prev" || dir == "off") dir else "off"
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_AI_PAGE_DIRECTION, safe).apply()
    }

    fun getAiDeleteSpeed(context: Context): String {
        val ms = getAiDeleteDelayMs(context)
        return when {
            ms <= 1200 -> "fast"
            ms >= 2800 -> "slow"
            else -> "normal"
        }
    }

    fun setAiDeleteSpeed(context: Context, speed: String) {
        val ms = when (speed) {
            "slow" -> 3200
            "fast" -> 900
            else -> 1900
        }
        setAiDeleteDelayMs(context, ms)
    }

    fun getAiPageSpeed(context: Context): String {
        val ms = getAiPageDelayMs(context)
        return when {
            ms <= 1400 -> "fast"
            ms >= 3200 -> "slow"
            else -> "normal"
        }
    }

    fun setAiPageSpeed(context: Context, speed: String) {
        val ms = when (speed) {
            "slow" -> 4000
            "fast" -> 1000
            else -> 2200
        }
        setAiPageDelayMs(context, ms)
    }

    fun getAiDeleteDelayMs(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getInt(KEY_AI_DELETE_DELAY_MS, -1)
        if (stored >= 400) return stored.coerceIn(400, 5000)
        val legacy = prefs.getString(KEY_AI_DELETE_SPEED, "normal") ?: "normal"
        return when (legacy) {
            "slow" -> 3200
            "fast" -> 900
            else -> 1900
        }
    }

    fun setAiDeleteDelayMs(context: Context, ms: Int) {
        val clamped = ((ms + 50) / 100 * 100).coerceIn(400, 5000)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_AI_DELETE_DELAY_MS, clamped).apply()
    }

    fun getAiPageDelayMs(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getInt(KEY_AI_PAGE_DELAY_MS, -1)
        if (stored >= 500) return stored.coerceIn(500, 6000)
        val legacy = prefs.getString(KEY_AI_PAGE_SPEED, "normal") ?: "normal"
        return when (legacy) {
            "slow" -> 4000
            "fast" -> 1000
            else -> 2200
        }
    }

    fun setAiPageDelayMs(context: Context, ms: Int) {
        val clamped = ((ms + 50) / 100 * 100).coerceIn(500, 6000)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_AI_PAGE_DELAY_MS, clamped).apply()
    }

    fun speedLabelArMs(ms: Int): String {
        return when {
            ms <= 1200 -> "سريع"
            ms >= 2800 -> "بطيء"
            else -> "متوسط"
        }
    }

    fun formatSecondsAr(ms: Int): String {
        return String.format(Locale.US, "%.1f ث", ms.coerceAtLeast(0) / 1000.0)
    }

    fun isAiAutoFolderEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_AI_AUTO_FOLDER, false)

    fun setAiAutoFolderEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AI_AUTO_FOLDER, enabled).apply()
    }

    fun getAiAutoMode(context: Context): String {
        val v = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_AI_AUTO_MODE, "create_folder") ?: "create_folder"
        return if (v == "clean_deleted") "clean_deleted" else "create_folder"
    }

    fun setAiAutoMode(context: Context, mode: String) {
        val safe = if (mode == "clean_deleted") "clean_deleted" else "create_folder"
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_AI_AUTO_MODE, safe).apply()
    }

    fun isAiAutoImgbbEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_AI_AUTO_IMGBB, false)

    fun setAiAutoImgbbEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AI_AUTO_IMGBB, enabled).apply()
    }

    fun getImgbbProfileUrl(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_IMGBB_PROFILE_URL, "") ?: ""

    fun setImgbbProfileUrl(context: Context, rawUrl: String) {
        val trimmed = rawUrl.trim()
        val parsed = try { Uri.parse(trimmed) } catch (_: Exception) { null }
        val scheme = parsed?.scheme?.lowercase() ?: ""
        val host = parsed?.host?.lowercase() ?: ""
        val valid = (scheme == "https" || scheme == "http") && (host == "imgbb.com" || host.endsWith(".imgbb.com"))
        val safe = if (valid) trimmed else ""
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_IMGBB_PROFILE_URL, safe).apply()
    }

    fun getFreeimageProfileUrl(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_FREEIMAGE_PROFILE_URL, "") ?: ""

    fun setFreeimageProfileUrl(context: Context, rawUrl: String) {
        val trimmed = rawUrl.trim()
        val parsed = try { Uri.parse(trimmed) } catch (_: Exception) { null }
        val scheme = parsed?.scheme?.lowercase() ?: ""
        val host = parsed?.host?.lowercase() ?: ""
        val path = parsed?.path?.trim('/') ?: ""
        val firstSeg = path.substringBefore('/').lowercase(Locale.ROOT)
        val reserved = setOf(
            "", "upload", "explore", "search", "login", "signup", "logout",
            "about", "tos", "privacy", "contact", "page", "settings", "dashboard",
            "account", "api", "plugin", "a", "i", "image", "images", "album", "albums"
        )
        val valid = (scheme == "https" || scheme == "http") &&
            (host == "freeimage.host" || host.endsWith(".freeimage.host")) &&
            path.isNotBlank() &&
            !path.contains('/') &&
            !reserved.contains(firstSeg)
        if (!valid) return
        val normalized = "${scheme}://${host}/${path}"
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_FREEIMAGE_PROFILE_URL, normalized).apply()
    }

    fun getAiTagsApiUrl(context: Context): String {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_AI_TAGS_API_URL, "") ?: ""
        return raw.trim().trimEnd('/')
    }

    fun isKeyboardTypingEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_KEYBOARD_TYPING_ENABLED, false)

    fun setKeyboardTypingEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_KEYBOARD_TYPING_ENABLED, enabled).apply()
    }

    data class GalleryPrefs(
        val hideAdsAndIcons: Boolean,
        val removeDuplicates: Boolean,
        val duplicateQualityMode: String,
        val minWidthPx: Int,
        val minHeightPx: Int,
        val sortKey: String,
        val sortDirection: String,
        val allowedExtensions: List<String>,
        val spanColumns: Int,
        val isStaggeredLayout: Boolean,
        val priorityMode: String,
        val filenameRule: String,
        val customPrefix: String,
        val customStartNum: Int,
        val customZeroPad: Boolean,
        val filenameTemplate: String
    )

    fun getGalleryPrefs(context: Context): GalleryPrefs {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val defaultMinDim = if (isFilterMin200(context)) 200 else 0
        val defaultExts = listOf("jpg", "png", "webp", "gif", "avif")
        val rawExts = prefs.getString(KEY_GAL_ALLOWED_EXTS, null)
        val parsedExts = rawExts
            ?.split(",")
            ?.map { it.trim().lowercase() }
            ?.filter { it in defaultExts }
            ?.distinct()
            ?.takeIf { it.isNotEmpty() }
            ?: defaultExts
        val savedSortKey = prefs.getString(KEY_GAL_SORT_KEY, "order2") ?: "order2"
        val validSortKeys = setOf("order1", "order2", "area", "bytes", "url", "format", "width", "height")
        val savedSortDir = if (prefs.getString(KEY_GAL_SORT_DIR, "asc") == "desc") "desc" else "asc"
        val savedDedupeMode = if (prefs.getString(KEY_GAL_DEDUPE_MODE, "best") == "lowest") "lowest" else "best"
        val savedPriority = if (prefs.getString(KEY_GAL_PRIORITY, "speed") == "order") "order" else "speed"
        val savedRule = prefs.getString(KEY_GAL_FILENAME_RULE, "default") ?: "default"
        val validRules = setOf("default", "original", "custom", "template")
        return GalleryPrefs(
            hideAdsAndIcons = prefs.getBoolean(KEY_GAL_HIDE_ADS, true),
            removeDuplicates = prefs.getBoolean(KEY_GAL_DEDUPE, false),
            duplicateQualityMode = savedDedupeMode,
            minWidthPx = prefs.getInt(KEY_GAL_MIN_W, defaultMinDim).coerceIn(0, 4000),
            minHeightPx = prefs.getInt(KEY_GAL_MIN_H, defaultMinDim).coerceIn(0, 4000),
            sortKey = if (savedSortKey in validSortKeys) savedSortKey else "order2",
            sortDirection = savedSortDir,
            allowedExtensions = parsedExts,
            spanColumns = prefs.getInt(KEY_GAL_SPAN_COLS, 3).coerceIn(2, 5),
            isStaggeredLayout = prefs.getBoolean(KEY_GAL_STAGGERED, false),
            priorityMode = savedPriority,
            filenameRule = if (savedRule in validRules) savedRule else "default",
            customPrefix = (prefs.getString(KEY_GAL_CUSTOM_PREFIX, "") ?: "").let { if (it == "prefix") "" else it }.take(64),
            customStartNum = prefs.getInt(KEY_GAL_CUSTOM_START, 1).coerceIn(1, 99999),
            customZeroPad = prefs.getBoolean(KEY_GAL_CUSTOM_ZEROPAD, false),
            filenameTemplate = (prefs.getString(KEY_GAL_TEMPLATE, "{site}_{date}_{n}") ?: "{site}_{date}_{n}").ifBlank { "{site}_{date}_{n}" }
        )
    }

    fun saveGalleryPrefs(context: Context, g: GalleryPrefs) {
        val defaultExts = listOf("jpg", "png", "webp", "gif", "avif")
        val safeExts = g.allowedExtensions.filter { it in defaultExts }.distinct().ifEmpty { defaultExts }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_GAL_HIDE_ADS, g.hideAdsAndIcons)
            .putBoolean(KEY_GAL_DEDUPE, g.removeDuplicates)
            .putString(KEY_GAL_DEDUPE_MODE, if (g.duplicateQualityMode == "lowest") "lowest" else "best")
            .putInt(KEY_GAL_MIN_W, g.minWidthPx.coerceIn(0, 4000))
            .putInt(KEY_GAL_MIN_H, g.minHeightPx.coerceIn(0, 4000))
            .putString(KEY_GAL_SORT_KEY, g.sortKey)
            .putString(KEY_GAL_SORT_DIR, if (g.sortDirection == "desc") "desc" else "asc")
            .putString(KEY_GAL_ALLOWED_EXTS, safeExts.joinToString(","))
            .putInt(KEY_GAL_SPAN_COLS, g.spanColumns.coerceIn(2, 5))
            .putBoolean(KEY_GAL_STAGGERED, g.isStaggeredLayout)
            .putString(KEY_GAL_PRIORITY, if (g.priorityMode == "order") "order" else "speed")
            .putString(KEY_GAL_FILENAME_RULE, g.filenameRule)
            .putString(KEY_GAL_CUSTOM_PREFIX, g.customPrefix.take(64))
            .putInt(KEY_GAL_CUSTOM_START, g.customStartNum.coerceIn(1, 99999))
            .putBoolean(KEY_GAL_CUSTOM_ZEROPAD, g.customZeroPad)
            .putString(KEY_GAL_TEMPLATE, g.filenameTemplate.ifBlank { "{site}_{date}_{n}" })
            .apply()
    }
}

data class PixivFolderRecord(
    val id: String,
    val title: String,
    val safeDirName: String,
    val tags: List<String>,
    val sourceUrl: String,
    val imageCount: Int,
    val updatedAt: Long,
    val author: String = ""
)

object PixivFoldersStore {
    private const val PREFS = "ofoq_pixiv_folders"
    private const val KEY_FOLDERS = "folders_json"

    fun toSafeDirName(rawTitle: String): String {
        val cleaned = rawTitle
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
            .take(64)
        return if (cleaned.isNotEmpty()) cleaned else "Pixiv_${System.currentTimeMillis()}"
    }

    fun getAll(context: Context): List<PixivFolderRecord> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_FOLDERS, "[]") ?: "[]"
        val list = mutableListOf<PixivFolderRecord>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val title = obj.optString("title").trim()
                if (id.isEmpty() || title.isEmpty()) continue
                val safeDir = obj.optString("safeDirName").ifBlank { toSafeDirName(title) }
                val tagsArr = obj.optJSONArray("tags") ?: JSONArray()
                val tags = mutableListOf<String>()
                for (t in 0 until tagsArr.length()) {
                    val tag = tagsArr.optString(t).trim().removePrefix("#")
                    if (tag.isNotEmpty()) tags.add(tag)
                }
                list.add(
                    PixivFolderRecord(
                        id = id,
                        title = title,
                        safeDirName = safeDir,
                        tags = tags.distinct(),
                        sourceUrl = obj.optString("sourceUrl"),
                        imageCount = obj.optInt("imageCount", 0).coerceAtLeast(0),
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                        author = obj.optString("author").trim()
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list.sortedByDescending { it.updatedAt }
    }

    private fun persist(context: Context, items: List<PixivFolderRecord>) {
        val arr = JSONArray()
        for (item in items.take(200)) {
            val tagsArr = JSONArray()
            for (tag in item.tags.take(40)) tagsArr.put(tag)
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("safeDirName", item.safeDirName)
                put("tags", tagsArr)
                put("sourceUrl", item.sourceUrl)
                put("imageCount", item.imageCount)
                put("updatedAt", item.updatedAt)
                put("author", item.author)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_FOLDERS, arr.toString()).apply()
    }

    fun saveOrUpdate(
        context: Context,
        title: String,
        tags: List<String>,
        sourceUrl: String,
        imageCount: Int,
        author: String = ""
    ): PixivFolderRecord {
        val cleanTitle = title.replace(Regex("\\s+"), " ").trim().ifBlank { "مجلد Pixiv" }
        val cleanAuthor = author.replace(Regex("\\s+"), " ").trim()
        val safeDir = toSafeDirName(cleanTitle)
        val cleanTags = tags.map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }.distinct().take(40)
        val current = getAll(context).toMutableList()
        val existingIdx = current.indexOfFirst {
            it.safeDirName.equals(safeDir, ignoreCase = true) ||
                (sourceUrl.isNotBlank() && it.sourceUrl == sourceUrl)
        }
        val now = System.currentTimeMillis()
        val record = if (existingIdx >= 0) {
            val prev = current[existingIdx]
            current.removeAt(existingIdx)
            prev.copy(
                title = cleanTitle,
                safeDirName = safeDir,
                tags = (prev.tags + cleanTags).distinct().take(40),
                sourceUrl = sourceUrl.ifBlank { prev.sourceUrl },
                imageCount = maxOf(prev.imageCount, imageCount),
                updatedAt = now,
                author = cleanAuthor.ifBlank { prev.author }
            )
        } else {
            PixivFolderRecord(
                id = "pf_$now",
                title = cleanTitle,
                safeDirName = safeDir,
                tags = cleanTags,
                sourceUrl = sourceUrl,
                imageCount = imageCount,
                updatedAt = now,
                author = cleanAuthor
            )
        }
        current.add(0, record)
        persist(context, current)
        return record
    }

    private val GENERIC_EN_FILLER = setOf(
        "image", "images", "photo", "photos", "picture", "pictures",
        "pic", "pics", "file", "jpg", "jpeg", "png", "webp", "gif",
        "img", "artwork", "artworks", "untitled", "none", "unknown"
    )

    fun extractEnglishOnlyTags(rawTags: List<String>, maxTags: Int = 24): List<String> {
        val out = mutableListOf<String>()
        val seen = LinkedHashSet<String>()
        for (raw in rawTags) {
            val trimmed = raw.trim().removePrefix("#").trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.any { it.code < 32 || it.code > 126 }) continue
            val cleaned = trimmed
                .lowercase(Locale.US)
                .replace(Regex("[_/]+"), " ")
                .replace(Regex("[^a-z0-9\\s-]+"), " ")
                .replace(Regex("-{2,}"), "-")
                .replace(Regex("\\s+"), " ")
                .trim(' ', '-')
            if (cleaned.length < 2 || cleaned.length > 40) continue
            if (!cleaned.any { it in 'a'..'z' }) continue
            if (cleaned.split(" ").size > 4) continue
            if (GENERIC_EN_FILLER.contains(cleaned)) continue
            val key = cleaned.replace("-", " ")
            if (seen.add(key)) {
                out.add(cleaned)
                if (out.size >= maxTags) break
            }
        }
        return out
    }

    fun updateTags(context: Context, folderId: String, nextTags: List<String>): PixivFolderRecord? {
        val cleanTags = nextTags.map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }.distinct().take(40)
        val current = getAll(context).toMutableList()
        val idx = current.indexOfFirst { it.id == folderId }
        if (idx < 0) return null
        val updated = current[idx].copy(tags = cleanTags, updatedAt = System.currentTimeMillis())
        current[idx] = updated
        persist(context, current)
        return updated
    }

    fun rename(context: Context, folderId: String, nextTitle: String): PixivFolderRecord? {
        val cleanTitle = nextTitle.replace(Regex("\\s+"), " ").trim()
        if (cleanTitle.isEmpty()) return null
        val current = getAll(context).toMutableList()
        val idx = current.indexOfFirst { it.id == folderId }
        if (idx < 0) return null
        val updated = current[idx].copy(title = cleanTitle, updatedAt = System.currentTimeMillis())
        current[idx] = updated
        persist(context, current)
        return updated
    }

    fun delete(context: Context, folderId: String) {
        val next = getAll(context).filterNot { it.id == folderId }
        persist(context, next)
    }

    fun replaceAll(context: Context, items: List<PixivFolderRecord>) {
        persist(context, items)
    }
}

object DownloadHistoryStore {
    private const val PREFS = "ofoq_history"
    private const val KEY_ITEMS = "records"

    fun addRecord(context: Context, title: String, imageUrl: String, pageUrl: String, format: String) {
        val current = getAll(context).toMutableList()
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        current.add(0, DownloadRecord(title, imageUrl, pageUrl, format, now))
        replaceAll(context, current)
    }

    fun getAll(context: Context): List<DownloadRecord> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ITEMS, "[]") ?: "[]"
        val list = mutableListOf<DownloadRecord>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    DownloadRecord(
                        title = obj.optString("title", "صورة"),
                        imageUrl = obj.optString("imageUrl", ""),
                        pageUrl = obj.optString("pageUrl", ""),
                        format = obj.optString("format", "original"),
                        timestamp = obj.optString("timestamp", "")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list
    }

    fun replaceAll(context: Context, records: List<DownloadRecord>) {
        val arr = JSONArray()
        for (item in records.take(150)) {
            arr.put(JSONObject().apply {
                put("title", item.title)
                put("imageUrl", item.imageUrl)
                put("pageUrl", item.pageUrl)
                put("format", item.format)
                put("timestamp", item.timestamp)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ITEMS, arr.toString()).apply()
    }

    fun removeEntry(context: Context, imageUrl: String, timestamp: String) {
        val next = getAll(context).toMutableList()
        val idx = next.indexOfFirst { it.imageUrl == imageUrl && it.timestamp == timestamp }
        if (idx >= 0) {
            next.removeAt(idx)
            replaceAll(context, next)
        }
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_ITEMS).apply()
    }
}

object BrowserTabsStore {
    private const val PREFS = "ofoq_tabs_prefs"
    private const val KEY_WORKSPACE = "tabs_workspace_v1"
    private const val KEY_RESUME_BROWSER_ON_LAUNCH = "resume_browser_on_launch_v1"

    fun getResumeBrowserOnLaunch(context: Context): Boolean? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return if (prefs.contains(KEY_RESUME_BROWSER_ON_LAUNCH)) {
            prefs.getBoolean(KEY_RESUME_BROWSER_ON_LAUNCH, false)
        } else {
            null
        }
    }

    fun setResumeBrowserOnLaunch(context: Context, shouldResume: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_RESUME_BROWSER_ON_LAUNCH, shouldResume)
            .apply()
    }

    fun hasSavedWorkspace(context: Context): Boolean {
        return !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_WORKSPACE, null)
            .isNullOrBlank()
    }

    fun load(context: Context, fallbackUrl: String): BrowserTabsWorkspaceState {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_WORKSPACE, null)
        val tabs = mutableListOf<BrowserTabItem>()
        val groups = mutableListOf<BrowserTabGroupItem>()
        var activeTabId = ""

        if (!raw.isNullOrBlank()) {
            try {
                val root = JSONObject(raw)
                val gArr = root.optJSONArray("groups")
                val validGroupIds = hashSetOf<String>()
                if (gArr != null) {
                    for (i in 0 until gArr.length()) {
                        val o = gArr.optJSONObject(i) ?: continue
                        val gid = o.optString("id", "").trim()
                        if (gid.isEmpty()) continue
                        validGroupIds.add(gid)
                        groups.add(
                            BrowserTabGroupItem(
                                id = gid,
                                name = o.optString("name", "مجموعة").ifBlank { "مجموعة" },
                                colorHex = o.optString("colorHex", "#3B82F6").ifBlank { "#3B82F6" }
                            )
                        )
                    }
                }
                val tArr = root.optJSONArray("tabs")
                if (tArr != null) {
                    for (i in 0 until tArr.length()) {
                        val o = tArr.optJSONObject(i) ?: continue
                        val tid = o.optString("id", "").trim()
                        val tUrl = o.optString("url", "").trim()
                        if (tid.isEmpty() || tUrl.isEmpty()) continue
                        val gIdRaw = o.optString("groupId", "").trim()
                        val resolvedGid = if (gIdRaw.isNotEmpty() && validGroupIds.contains(gIdRaw)) gIdRaw else null
                        tabs.add(
                            BrowserTabItem(
                                id = tid,
                                title = o.optString("title", "تبويب").ifBlank { "تبويب" },
                                url = tUrl,
                                groupId = resolvedGid,
                                isIncognito = o.optBoolean("isIncognito", false)
                            )
                        )
                    }
                }
                activeTabId = root.optString("activeTabId", "")
            } catch (_: Exception) {
            }
        }

        if (tabs.isEmpty()) {
            val firstId = "tab_" + System.currentTimeMillis()
            tabs.add(BrowserTabItem(firstId, deriveTabLabel(fallbackUrl, null), fallbackUrl, null, false))
            activeTabId = firstId
        } else if (tabs.none { it.id == activeTabId }) {
            activeTabId = tabs.first().id
        }

        return BrowserTabsWorkspaceState(tabs, groups, activeTabId)
    }

    fun save(context: Context, state: BrowserTabsWorkspaceState) {
        val gArr = JSONArray()
        for (g in state.groups) {
            gArr.put(JSONObject().apply {
                put("id", g.id)
                put("name", g.name)
                put("colorHex", g.colorHex)
            })
        }
        val tArr = JSONArray()
        for (t in state.tabs) {
            tArr.put(JSONObject().apply {
                put("id", t.id)
                put("title", t.title)
                put("url", t.url)
                put("groupId", t.groupId ?: "")
                put("isIncognito", t.isIncognito)
            })
        }
        val root = JSONObject().apply {
            put("groups", gArr)
            put("tabs", tArr)
            put("activeTabId", state.activeTabId)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_WORKSPACE, root.toString()).apply()
    }

    fun deriveTabLabel(url: String, pageTitle: String?): String {
        val cleanTitle = pageTitle?.trim().orEmpty()
        if (cleanTitle.isNotEmpty()) {
            return if (cleanTitle.length > 28) cleanTitle.substring(0, 28) else cleanTitle
        }
        return try {
            val host = URL(url).host.removePrefix("www.")
            host.ifBlank { "تبويب جديد" }
        } catch (_: Exception) {
            "تبويب جديد"
        }
    }
}

data class ImgbbAlbumRecord(
    val id: String,
    val title: String,
    val description: String = "",
    val privacy: String = "public",
    val albumUrl: String = "",
    val sourceKey: String = ""
)

data class ImgbbItemRecord(
    val id: String,
    val title: String,
    val imageUrl: String,
    val albumId: String = "",
    val sourceUrl: String = ""
)

object ImgbbAlbumsStore {
    private const val PREFS = "ofoq_imgbb_albums"
    private const val KEY_ALBUMS = "albums_v1"
    private const val KEY_ITEMS = "items_v1"

    private fun isSafeHttpUrl(url: String): Boolean {
        val trimmed = url.trim().lowercase(Locale.US)
        return trimmed.startsWith("https://") || trimmed.startsWith("http://")
    }

    fun normalizeDedupeUrl(url: String): String {
        val trimmed = url.trim()
        if (!isSafeHttpUrl(trimmed)) return ""
        return trimmed.substringBefore("#").trimEnd('/').lowercase(Locale.US)
    }

    fun formatShortAlbumTitle(rawTitle: String): String {
        val cleaned = rawTitle.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) return "مجلد Pixiv"
        val shortened = cleaned
            .replace(Regex("\\s*[-–—|]\\s*pixiv\\s*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*/+\\s*"), " ")
            .replace(Regex("\\b\\d{1,2}(?:st|nd|rd|th)\\b,?"), " ")
            .replace(Regex("\\b(?:19|20)\\d{2}\\b"), " ")
            .replace(Regex(",+"), " ")
            .replace(Regex("\\s*[-–—]\\s*$"), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        return (if (shortened.isNotEmpty()) shortened else cleaned).take(100).trim()
    }

    private fun normalizeTitleKey(title: String): String =
        title.replace(Regex("\\s+"), " ").trim().lowercase(Locale.US)

    fun filterEnglishTagsCsv(rawTags: List<String>, fallbackTitle: String = "", maxTags: Int = 18): String {
        val noise = setOf(
            "pixiv", "january", "february", "march", "april", "may", "june",
            "july", "august", "september", "october", "november", "december",
            "jan", "feb", "mar", "apr", "jun", "jul", "aug", "sep", "sept",
            "oct", "nov", "dec", "set", "vol", "part", "new", "art", "pack"
        )
        val out = mutableListOf<String>()
        val seen = hashSetOf<String>()
        fun pushCandidate(raw: String) {
            val trimmed = raw.trim().removePrefix("#").trim()
            if (trimmed.isEmpty()) return
            if (trimmed.any { it.code < 0x20 || it.code > 0x7E }) return
            val clean = trimmed.lowercase(Locale.US)
                .replace(Regex("[_/]+"), " ")
                .replace(Regex("[^a-z0-9\\s-]"), " ")
                .replace(Regex("-{2,}"), "-")
                .replace(Regex("\\s+"), " ")
                .trim(' ', '-')
            if (clean.length < 2 || clean.length > 40) return
            if (!clean.any { it in 'a'..'z' }) return
            if (clean.split(" ").size > 4) return
            if (seen.add(clean) && out.size < maxTags) {
                out.add(clean)
            }
        }
        rawTags.forEach { pushCandidate(it) }
        if (out.isEmpty() && fallbackTitle.isNotBlank()) {
            val stripped = formatShortAlbumTitle(fallbackTitle)
            val words = stripped.split(Regex("\\s+"))
                .map { it.lowercase(Locale.US).replace(Regex("[^a-z-]"), "") }
                .filter { it.length >= 2 && it !in noise }
            if (words.isNotEmpty()) {
                pushCandidate(words.take(3).joinToString(" "))
                if (words.size > 1) words.forEach { pushCandidate(it) }
            }
        }
        return out.joinToString(", ")
    }

    fun getAlbums(context: Context): MutableList<ImgbbAlbumRecord> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ALBUMS, "[]") ?: "[]"
        val out = mutableListOf<ImgbbAlbumRecord>()
        val seenTitleIdx = hashMapOf<String, Int>()
        val seenIds = hashSetOf<String>()
        var hadDuplicates = false
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").trim()
                val title = o.optString("title", "").trim()
                if (id.isEmpty() || title.isEmpty() || seenIds.contains(id)) continue
                seenIds.add(id)
                val safeUrl = o.optString("albumUrl", "").trim().let { if (isSafeHttpUrl(it)) it else "" }
                val record = ImgbbAlbumRecord(
                    id = id,
                    title = title.take(100),
                    description = o.optString("description", "").trim().take(240),
                    privacy = o.optString("privacy", "public").ifBlank { "public" },
                    albumUrl = safeUrl,
                    sourceKey = o.optString("sourceKey", "").trim().take(120)
                )
                val key = normalizeTitleKey(record.title)
                val existingIdx = seenTitleIdx[key]
                if (existingIdx != null) {
                    hadDuplicates = true
                    val prev = out[existingIdx]
                    out[existingIdx] = prev.copy(
                        description = prev.description.ifBlank { record.description },
                        albumUrl = prev.albumUrl.ifBlank { record.albumUrl },
                        sourceKey = prev.sourceKey.ifBlank { record.sourceKey }
                    )
                } else {
                    seenTitleIdx[key] = out.size
                    out.add(record)
                }
            }
        } catch (_: Exception) {
        }
        if (hadDuplicates) {
            saveAlbums(context, out)
        }
        return out
    }

    private fun saveAlbums(context: Context, list: List<ImgbbAlbumRecord>) {
        val arr = JSONArray()
        val seenTitleKeys = hashSetOf<String>()
        for (a in list) {
            val cleanTitle = a.title.trim().take(100)
            if (cleanTitle.isEmpty()) continue
            val key = normalizeTitleKey(cleanTitle)
            if (!seenTitleKeys.add(key)) continue
            arr.put(JSONObject().apply {
                put("id", a.id)
                put("title", cleanTitle)
                put("description", a.description.take(240))
                put("privacy", a.privacy)
                put("albumUrl", if (isSafeHttpUrl(a.albumUrl)) a.albumUrl.trim() else "")
                put("sourceKey", a.sourceKey.take(120))
            })
            if (arr.length() >= 50) break
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ALBUMS, arr.toString()).apply()
    }

    fun findAlbumForFolder(
        context: Context,
        title: String,
        sourceKey: String = ""
    ): ImgbbAlbumRecord? {
        val albums = getAlbums(context)
        val cleanKey = sourceKey.trim().take(120)
        if (cleanKey.isNotEmpty()) {
            val byKey = albums.firstOrNull { it.sourceKey.isNotEmpty() && it.sourceKey.equals(cleanKey, ignoreCase = true) }
            if (byKey != null) return byKey
        }
        val normTitle = normalizeTitleKey(title)
        if (normTitle.isEmpty()) return null
        return albums.firstOrNull { normalizeTitleKey(it.title) == normTitle }
    }

    fun findOrCreateAlbum(
        context: Context,
        title: String,
        description: String = "",
        privacy: String = "public",
        albumUrl: String = "",
        sourceKey: String = ""
    ): ImgbbAlbumRecord? {
        val cleanTitle = title.trim().take(100)
        if (cleanTitle.isEmpty()) return null
        val safeUrl = if (isSafeHttpUrl(albumUrl)) albumUrl.trim() else ""
        val cleanDesc = description.trim().take(240)
        val cleanKey = sourceKey.trim().take(120)
        val current = getAlbums(context)
        val existingIdx = current.indexOfFirst { a ->
            (cleanKey.isNotEmpty() && a.sourceKey.equals(cleanKey, ignoreCase = true)) ||
                normalizeTitleKey(a.title) == normalizeTitleKey(cleanTitle)
        }
        if (existingIdx >= 0) {
            val prev = current[existingIdx]
            val merged = prev.copy(
                title = cleanTitle,
                description = cleanDesc.ifBlank { prev.description },
                privacy = privacy.ifBlank { prev.privacy },
                albumUrl = safeUrl.ifBlank { prev.albumUrl },
                sourceKey = cleanKey.ifBlank { prev.sourceKey }
            )
            current[existingIdx] = merged
            saveAlbums(context, current)
            return merged
        }
        val record = ImgbbAlbumRecord(
            id = "alb_" + System.currentTimeMillis(),
            title = cleanTitle,
            description = cleanDesc,
            privacy = privacy.ifBlank { "public" },
            albumUrl = safeUrl,
            sourceKey = cleanKey
        )
        current.add(0, record)
        saveAlbums(context, current)
        return record
    }

    fun createAlbum(
        context: Context,
        title: String,
        description: String = "",
        privacy: String = "public",
        albumUrl: String = ""
    ): ImgbbAlbumRecord? =
        findOrCreateAlbum(context, title, description, privacy, albumUrl, "")

    fun renameAlbum(context: Context, albumId: String, newTitle: String, newDescription: String? = null): Boolean {
        val cleanTitle = newTitle.trim().take(100)
        if (cleanTitle.isEmpty()) return false
        val current = getAlbums(context)
        var changed = false
        val updated = current.map { a ->
            if (a.id == albumId) {
                changed = true
                a.copy(title = cleanTitle, description = newDescription?.trim()?.take(240) ?: a.description)
            } else a
        }
        if (changed) saveAlbums(context, updated)
        return changed
    }

    fun deleteAlbum(context: Context, albumId: String) {
        saveAlbums(context, getAlbums(context).filter { it.id != albumId })
        val nextItems = getItems(context).map { item ->
            if (item.albumId == albumId) item.copy(albumId = "") else item
        }
        saveItems(context, nextItems)
    }

    private fun escapeHtmlAttr(value: String): String = value
        .replace("&", "&amp;")
        .replace("\"", "&quot;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    fun formatAlbumLinks(albumTitle: String, items: List<ImgbbItemRecord>, format: String): String {
        if (items.isEmpty()) return ""
        return items.joinToString("\n") { item ->
            val direct = item.imageUrl
            val label = item.title.ifBlank { albumTitle.ifBlank { "OfoqSmart Image" } }
            val safeLabel = label.replace("[", "(").replace("]", ")")
            when (format) {
                "viewer" -> item.sourceUrl.takeIf { it.contains("ibb.co/") } ?: direct
                "html" -> "<img src=\"${escapeHtmlAttr(direct)}\" alt=\"${escapeHtmlAttr(label)}\" />"
                "bbcode" -> "[img]$direct[/img]"
                "markdown" -> "![$safeLabel]($direct)"
                else -> direct
            }
        }
    }

    fun getItems(context: Context, albumId: String? = null): MutableList<ImgbbItemRecord> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ITEMS, "[]") ?: "[]"
        val out = mutableListOf<ImgbbItemRecord>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").trim()
                val imageUrl = o.optString("imageUrl", "").trim()
                if (id.isEmpty() || !isSafeHttpUrl(imageUrl)) continue
                val rawSource = o.optString("sourceUrl", "").trim()
                val rec = ImgbbItemRecord(
                    id = id,
                    title = o.optString("title", "صورة").trim().ifEmpty { "صورة" }.take(120),
                    imageUrl = imageUrl,
                    albumId = o.optString("albumId", "").trim(),
                    sourceUrl = if (isSafeHttpUrl(rawSource)) rawSource else ""
                )
                if (albumId == null || rec.albumId == albumId) {
                    out.add(rec)
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun saveItems(context: Context, list: List<ImgbbItemRecord>) {
        val arr = JSONArray()
        for (item in list.take(150)) {
            if (!isSafeHttpUrl(item.imageUrl)) continue
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title.take(120))
                put("imageUrl", item.imageUrl)
                put("albumId", item.albumId)
                put("sourceUrl", if (isSafeHttpUrl(item.sourceUrl)) item.sourceUrl else "")
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ITEMS, arr.toString()).apply()
    }

    fun filterNotYetUploadedUrls(context: Context, urls: List<String>): Pair<List<String>, Int> {
        val existingKeys = HashSet<String>()
        for (item in getItems(context)) {
            val sKey = normalizeDedupeUrl(item.sourceUrl)
            if (sKey.isNotEmpty()) existingKeys.add(sKey)
            val iKey = normalizeDedupeUrl(item.imageUrl)
            if (iKey.isNotEmpty()) existingKeys.add(iKey)
        }
        val fresh = mutableListOf<String>()
        val seenBatch = HashSet<String>()
        var skipped = 0
        for (url in urls) {
            val key = normalizeDedupeUrl(url)
            if (key.isEmpty() || !seenBatch.add(key)) continue
            if (existingKeys.contains(key)) {
                skipped++
            } else {
                fresh.add(url.trim())
            }
        }
        return Pair(fresh, skipped)
    }

    fun addItem(
        context: Context,
        title: String,
        imageUrl: String,
        albumId: String = "",
        sourceUrl: String = ""
    ): ImgbbItemRecord? {
        if (!isSafeHttpUrl(imageUrl)) return null
        val safeSource = if (isSafeHttpUrl(sourceUrl)) sourceUrl.trim() else imageUrl.trim()
        val normSource = normalizeDedupeUrl(safeSource)
        val rec = ImgbbItemRecord(
            id = "img_" + System.currentTimeMillis() + "_" + (Math.random() * 1000).toInt(),
            title = title.trim().ifEmpty { "صورة" }.take(120),
            imageUrl = imageUrl.trim(),
            albumId = albumId.trim(),
            sourceUrl = safeSource
        )
        val current = getItems(context).filter {
            it.imageUrl != rec.imageUrl &&
                (normSource.isEmpty() || normalizeDedupeUrl(it.sourceUrl) != normSource)
        }.toMutableList()
        current.add(0, rec)
        saveItems(context, current)
        return rec
    }

    fun renameItemTitle(context: Context, itemId: String, newTitle: String): Boolean {
        val clean = newTitle.trim().take(120)
        if (clean.isEmpty()) return false
        val current = getItems(context)
        var changed = false
        val updated = current.map { item ->
            if (item.id == itemId) {
                changed = true
                item.copy(title = clean)
            } else item
        }
        if (changed) saveItems(context, updated)
        return changed
    }

    fun replaceAll(
        context: Context,
        albums: List<ImgbbAlbumRecord>? = null,
        items: List<ImgbbItemRecord>? = null
    ) {
        if (albums != null) {
            saveAlbums(context, albums)
        }
        if (items != null) {
            saveItems(context, items)
        }
    }
}

data class FreeimageUploadRecord(
    val id: String,
    val albumTitle: String,
    val albumUrl: String,
    val expectedCount: Int,
    val uploadedCount: Int,
    val unconfirmedCount: Int,
    val imageUrls: List<String>,
    val failedFileNames: List<String> = emptyList(),
    val status: String = "unverified",
    val createdAt: Long = System.currentTimeMillis()
)

object FreeimageUploadStore {
    private const val PREFS = "ofoq_freeimage_uploads"
    private const val KEY_RECORDS = "records_v1"
    private const val KEY_CREATED_TITLES = "created_album_titles_v1"

    fun normalizeTitleKey(rawTitle: String): String =
        rawTitle.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    fun hasCreatedAlbumTitle(context: Context, rawTitle: String): Boolean {
        val key = normalizeTitleKey(rawTitle)
        if (key.isBlank()) return false
        if (AppSessionData.hasCreatedFreeimageAlbumTitleInSession(rawTitle)) return true
        val storedSet = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_CREATED_TITLES, emptySet()) ?: emptySet()
        if (storedSet.any { normalizeTitleKey(it) == key }) return true
        return getAll(context).any { normalizeTitleKey(it.albumTitle) == key }
    }

    fun recordCreatedAlbumTitle(context: Context, rawTitle: String) {
        val key = normalizeTitleKey(rawTitle)
        if (key.isBlank()) return
        AppSessionData.recordCreatedFreeimageAlbumTitleInSession(rawTitle)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val updated = (prefs.getStringSet(KEY_CREATED_TITLES, emptySet()) ?: emptySet()).toMutableSet()
        updated.add(key)
        prefs.edit().putStringSet(KEY_CREATED_TITLES, updated).apply()
    }

    private fun isAllowedUrl(raw: String): Boolean {
        return try {
            val uri = URL(raw.trim())
            val host = uri.host.lowercase(Locale.US)
            (uri.protocol == "https" || uri.protocol == "http") &&
                (host == "freeimage.host" || host.endsWith(".freeimage.host") || host == "iili.io")
        } catch (_: Exception) {
            false
        }
    }

    fun getAll(context: Context): List<FreeimageUploadRecord> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_RECORDS, "[]") ?: "[]"
        val out = mutableListOf<FreeimageUploadRecord>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                if (id.isBlank()) continue
                val links = mutableListOf<String>()
                val linkArray = obj.optJSONArray("imageUrls") ?: JSONArray()
                for (j in 0 until linkArray.length()) {
                    val link = linkArray.optString(j).trim()
                    if (isAllowedUrl(link) && !links.contains(link)) links.add(link)
                }
                val failedNames = mutableListOf<String>()
                val failedArray = obj.optJSONArray("failedFileNames") ?: JSONArray()
                for (j in 0 until failedArray.length()) {
                    val name = failedArray.optString(j).trim()
                    if (name.isNotBlank()) failedNames.add(name)
                }
                val albumUrl = obj.optString("albumUrl").trim().takeIf { isAllowedUrl(it) }.orEmpty()
                out.add(
                    FreeimageUploadRecord(
                        id = id,
                        albumTitle = obj.optString("albumTitle", "ألبوم Freeimage").trim().ifBlank { "ألبوم Freeimage" }.take(120),
                        albumUrl = albumUrl,
                        expectedCount = obj.optInt("expectedCount", 0).coerceAtLeast(0),
                        uploadedCount = obj.optInt("uploadedCount", links.size).coerceAtLeast(0),
                        unconfirmedCount = obj.optInt("unconfirmedCount", 0).coerceAtLeast(0),
                        imageUrls = links,
                        failedFileNames = failedNames,
                        status = obj.optString("status", "unverified").ifBlank { "unverified" },
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out.sortedByDescending { it.createdAt }
    }

    fun save(context: Context, record: FreeimageUploadRecord) {
        val current = getAll(context).filterNot { it.id == record.id }.toMutableList()
        val safeLinks = record.imageUrls.filter { isAllowedUrl(it) }.distinct().take(100)
        val safeAlbumUrl = record.albumUrl.takeIf { isAllowedUrl(it) }.orEmpty()
        current.add(
            0,
            record.copy(
                albumTitle = record.albumTitle.trim().ifBlank { "ألبوم Freeimage" }.take(120),
                albumUrl = safeAlbumUrl,
                imageUrls = safeLinks,
                failedFileNames = record.failedFileNames.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(100),
                expectedCount = record.expectedCount.coerceAtLeast(0),
                uploadedCount = safeLinks.size,
                unconfirmedCount = record.unconfirmedCount.coerceAtLeast(0)
            )
        )
        val arr = JSONArray()
        current.take(50).forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("albumTitle", item.albumTitle)
                put("albumUrl", item.albumUrl)
                put("expectedCount", item.expectedCount)
                put("uploadedCount", item.uploadedCount)
                put("unconfirmedCount", item.unconfirmedCount)
                put("imageUrls", JSONArray(item.imageUrls))
                put("failedFileNames", JSONArray(item.failedFileNames))
                put("status", item.status)
                put("createdAt", item.createdAt)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_RECORDS, arr.toString()).apply()
    }

    fun clear(context: Context) {
        AppSessionData.createdFreeimageAlbumTitlesSession.clear()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_RECORDS)
            .remove(KEY_CREATED_TITLES)
            .apply()
    }
}

data class BookmarkEntry(
    val title: String,
    val url: String,
    val createdAt: String
)

data class BrowsingVisitEntry(
    val title: String,
    val url: String,
    val visitedAt: String
)

data class RecentClosedTabEntry(
    val title: String,
    val url: String,
    val closedAt: String
)

object BookmarksStore {
    private const val PREFS = "ofoq_browser_meta"
    private const val KEY = "bookmarks_v1"

    fun getAll(context: Context): List<BookmarkEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        val out = mutableListOf<BookmarkEntry>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url", "").trim()
                if (url.isEmpty()) continue
                out.add(BookmarkEntry(o.optString("title", url), url, o.optString("createdAt", "")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun isBookmarked(context: Context, url: String): Boolean {
        val clean = url.trim()
        return clean.isNotEmpty() && getAll(context).any { it.url == clean }
    }

    fun toggle(context: Context, title: String, url: String): Boolean {
        val clean = url.trim()
        if (clean.isEmpty()) return false
        val list = getAll(context).toMutableList()
        val idx = list.indexOfFirst { it.url == clean }
        val added = if (idx >= 0) {
            list.removeAt(idx)
            false
        } else {
            val now = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
            list.add(0, BookmarkEntry(title.ifBlank { clean }, clean, now))
            true
        }
        save(context, list.take(150))
        return added
    }

    fun addOrUpdate(context: Context, title: String, url: String) {
        val clean = url.trim()
        if (clean.isEmpty()) return
        val list = getAll(context).toMutableList()
        list.removeAll { it.url == clean }
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        list.add(0, BookmarkEntry(title.ifBlank { clean }, clean, now))
        save(context, list.take(150))
    }

    fun removeByUrl(context: Context, url: String) {
        val clean = url.trim()
        if (clean.isEmpty()) return
        val next = getAll(context).filterNot { it.url == clean }
        save(context, next)
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }

    fun replaceAll(context: Context, items: List<BookmarkEntry>) {
        val clean = items.filter { it.url.trim().startsWith("http://") || it.url.trim().startsWith("https://") }.take(150)
        save(context, clean)
    }

    private fun save(context: Context, list: List<BookmarkEntry>) {
        val arr = JSONArray()
        for (item in list) {
            arr.put(JSONObject().apply {
                put("title", item.title)
                put("url", item.url)
                put("createdAt", item.createdAt)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }
}

object BrowsingHistoryStore {
    private const val PREFS = "ofoq_browser_meta"
    private const val KEY = "browsing_history_v1"

    fun getAll(context: Context): List<BrowsingVisitEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        val out = mutableListOf<BrowsingVisitEntry>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url", "").trim()
                if (url.isEmpty()) continue
                out.add(BrowsingVisitEntry(o.optString("title", url), url, o.optString("visitedAt", "")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun recordVisit(context: Context, title: String, url: String, isIncognito: Boolean) {
        if (isIncognito) return
        val clean = url.trim()
        if (!clean.startsWith("http")) return
        val cleanTitle = title.trim().ifBlank { clean }
        val list = getAll(context).toMutableList()
        val now = SimpleDateFormat("HH:mm · MM-dd", Locale.US).format(Date())
        if (list.isNotEmpty() && list[0].url == clean) {
            if (cleanTitle != clean && (list[0].title == clean || list[0].title.isBlank())) {
                list[0] = BrowsingVisitEntry(cleanTitle, clean, now)
            } else {
                return
            }
        } else {
            list.add(0, BrowsingVisitEntry(cleanTitle, clean, now))
        }
        replaceAll(context, list)
    }

    fun replaceAll(context: Context, visits: List<BrowsingVisitEntry>) {
        val arr = JSONArray()
        for (item in visits.take(200)) {
            val url = item.url.trim()
            if (!url.startsWith("http://") && !url.startsWith("https://")) continue
            arr.put(JSONObject().apply {
                put("title", item.title)
                put("url", url)
                put("visitedAt", item.visitedAt)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }

    fun removeEntry(context: Context, url: String, visitedAt: String) {
        val next = getAll(context).toMutableList()
        val idx = next.indexOfFirst { it.url == url && it.visitedAt == visitedAt }
        if (idx >= 0) {
            next.removeAt(idx)
            replaceAll(context, next)
        }
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}

object RecentClosedStore {
    private const val PREFS = "ofoq_browser_meta"
    private const val KEY = "recent_closed_v1"

    fun getAll(context: Context): List<RecentClosedTabEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        val out = mutableListOf<RecentClosedTabEntry>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url", "").trim()
                if (url.isEmpty()) continue
                out.add(RecentClosedTabEntry(o.optString("title", url), url, o.optString("closedAt", "")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun push(context: Context, tab: BrowserTabItem) {
        if (tab.isIncognito) return
        val list = getAll(context).toMutableList()
        val now = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        list.add(0, RecentClosedTabEntry(tab.title.ifBlank { tab.url }, tab.url, now))
        persist(context, list)
    }

    fun removeEntry(context: Context, url: String, closedAt: String) {
        val list = getAll(context).toMutableList()
        val idx = list.indexOfFirst { it.url == url && it.closedAt == closedAt }
        if (idx >= 0) {
            list.removeAt(idx)
            persist(context, list)
        }
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }

    fun replaceAll(context: Context, items: List<RecentClosedTabEntry>) {
        val clean = items.filter { it.url.trim().startsWith("http://") || it.url.trim().startsWith("https://") }.take(25)
        persist(context, clean)
    }

    private fun persist(context: Context, list: List<RecentClosedTabEntry>) {
        val arr = JSONArray()
        for (item in list.take(25)) {
            arr.put(JSONObject().apply {
                put("title", item.title)
                put("url", item.url)
                put("closedAt", item.closedAt)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }
}

data class AiCleanedRecord(
    val title: String,
    val url: String,
    val reason: String,
    val source: String,
    val cleanedAt: String
)

object AiCleanedLogStore {
    private const val PREFS = "ofoq_browser_meta"
    private const val KEY = "ai_cleaned_log_v1"

    fun getAll(context: Context): List<AiCleanedRecord> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        val out = mutableListOf<AiCleanedRecord>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val title = o.optString("title", "").trim().ifBlank { "عنصر محذوف" }
                out.add(
                    AiCleanedRecord(
                        title = title,
                        url = o.optString("url", ""),
                        reason = o.optString("reason", "تمت إزالة عنصر محذوف أو غير متاح"),
                        source = o.optString("source", "pixiv_auto_clean"),
                        cleanedAt = o.optString("cleanedAt", "")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun add(context: Context, title: String, url: String, reason: String, source: String = "pixiv_auto_clean") {
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        val list = getAll(context).toMutableList()
        list.add(
            0,
            AiCleanedRecord(
                title = title.trim().ifBlank { "عنصر محذوف" },
                url = url.trim(),
                reason = reason.trim().ifBlank { "تمت إزالة عنصر محذوف أو غير متاح" },
                source = source,
                cleanedAt = now
            )
        )
        replaceAll(context, list)
    }

    fun replaceAll(context: Context, items: List<AiCleanedRecord>) {
        val arr = JSONArray()
        for (item in items.take(100)) {
            arr.put(JSONObject().apply {
                put("title", item.title)
                put("url", item.url)
                put("reason", item.reason)
                put("source", item.source)
                put("cleanedAt", item.cleanedAt)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}

data class ImagePreviewMeta(
    val bitmap: Bitmap?,
    val fullWidth: Int,
    val fullHeight: Int,
    val sizeBytes: Int,
    val formatLabel: String
)

data class CachedImageDetails(
    val fullWidth: Int,
    val fullHeight: Int,
    val sizeBytes: Int,
    val formatLabel: String
)

object ImageNetworkHelper {
    const val WEB_IMAGE_FOLDER = "WebImage"
    const val OFOQ_IMAGES_FOLDER = "OfoqImages"
    const val DOWNLOADS_ROOT_FOLDER = "__DOWNLOADS_ROOT__"

    private val executor = Executors.newFixedThreadPool(4)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val metaCache = ConcurrentHashMap<String, CachedImageDetails>()

    private fun isDownloadsRoot(subFolder: String): Boolean =
        subFolder == DOWNLOADS_ROOT_FOLDER

    private fun sanitizeDownloadFolder(subFolder: String): String {
        if (isDownloadsRoot(subFolder)) return ""
        val segments = subFolder.split('/').map { segment ->
            segment.replace(Regex("[\\\\:*?\"<>|]"), "_").trim()
        }.filter { it.isNotBlank() && it != "." && it != ".." }
        return segments.joinToString("/").ifBlank { OFOQ_IMAGES_FOLDER }
    }

    private fun expectedDownloadsRelativePath(cleanFolder: String): String =
        if (cleanFolder.isBlank()) Environment.DIRECTORY_DOWNLOADS
        else (Environment.DIRECTORY_DOWNLOADS + "/" + cleanFolder).trim('/')

    private fun isUriStoredInDownloadsFolder(
        context: Context,
        uri: Uri,
        subFolder: String
    ): Boolean {
        val cleanFolder = sanitizeDownloadFolder(subFolder)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == "content") {
            return try {
                val expectedPath = expectedDownloadsRelativePath(cleanFolder)
                context.contentResolver.query(
                    uri,
                    arrayOf(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.SIZE,
                        MediaStore.MediaColumns.IS_PENDING
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use false
                    val relativePath = cursor.getString(
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                    ).orEmpty().trim('/')
                    val displayName = cursor.getString(
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    ).orEmpty()
                    val size = cursor.getLong(
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    )
                    val pendingIndex = cursor.getColumnIndex(MediaStore.MediaColumns.IS_PENDING)
                    val isPending = pendingIndex >= 0 && cursor.getInt(pendingIndex) != 0
                    relativePath.equals(expectedPath, ignoreCase = true) &&
                        displayName.isNotBlank() && size > 0L && !isPending
                } == true
            } catch (_: Exception) {
                false
            }
        }

        return try {
            val expectedDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                cleanFolder
            ).canonicalFile
            val actualFile = File(uri.path.orEmpty()).canonicalFile
            expectedDir.isDirectory && actualFile.isFile &&
                actualFile.parentFile?.canonicalPath == expectedDir.canonicalPath &&
                actualFile.length() > 0L
        } catch (_: Exception) {
            false
        }
    }

    fun verifySavedFilesInDownloadsFolder(
        context: Context,
        uris: List<Uri>,
        subFolder: String
    ): Boolean {
        if (uris.isEmpty() || uris.distinct().size != uris.size) return false
        return uris.all { uri -> isUriStoredInDownloadsFolder(context, uri, subFolder) }
    }

    fun ensureDownloadsFolderReady(
        context: Context,
        subFolder: String
    ): Boolean {
        val cleanFolder = sanitizeDownloadFolder(subFolder)
        if (cleanFolder.isBlank()) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            true
        } else {
            try {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    cleanFolder
                )
                (dir.exists() || dir.mkdirs()) && dir.isDirectory
            } catch (_: Exception) {
                false
            }
        }
    }

    fun buildReferer(imageUrl: String, pageUrl: String): String {
        return if (imageUrl.contains("pximg.net") || pageUrl.contains("pixiv.net")) {
            "https://www.pixiv.net/"
        } else if (pageUrl.startsWith("http")) {
            pageUrl
        } else {
            "https://www.google.com/"
        }
    }

    fun fetchBytes(imageUrl: String, pageUrl: String): Pair<ByteArray, String>? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 20000
                instanceFollowRedirects = true
                setRequestProperty("Referer", buildReferer(imageUrl, pageUrl))
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"
                )
                val cookies = CookieManager.getInstance().getCookie(imageUrl)
                if (!cookies.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookies)
                }
            }
            if (conn.responseCode !in 200..299) {
                return null
            }
            val mime = conn.contentType ?: "image/jpeg"
            val bytes = conn.inputStream.use { it.readBytes() }
            Pair(bytes, mime)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun formatLabelFromMime(rawMime: String): String {
        val clean = rawMime.substringBefore(";").trim().lowercase(Locale.US)
        return when {
            clean.contains("png") -> "PNG"
            clean.contains("webp") -> "WEBP"
            clean.contains("gif") -> "GIF"
            clean.contains("avif") -> "AVIF"
            clean.contains("jpeg") || clean.contains("jpg") -> "JPG"
            else -> ""
        }
    }

    fun loadBitmap(
        imageUrl: String,
        pageUrl: String,
        maxSampleDim: Int = 600,
        onLoaded: (Bitmap?) -> Unit
    ) {
        loadBitmapWithMeta(imageUrl, pageUrl, maxSampleDim) { meta ->
            onLoaded(meta?.bitmap)
        }
    }

    fun loadBitmapWithMeta(
        imageUrl: String,
        pageUrl: String,
        maxSampleDim: Int = 600,
        onLoaded: (ImagePreviewMeta?) -> Unit
    ) {
        val cacheKey = "$imageUrl#$maxSampleDim"
        val cachedBmp = cache.get(cacheKey)
        val cachedMeta = metaCache[imageUrl]
        if (cachedBmp != null && cachedMeta != null) {
            onLoaded(
                ImagePreviewMeta(
                    cachedBmp,
                    cachedMeta.fullWidth,
                    cachedMeta.fullHeight,
                    cachedMeta.sizeBytes,
                    cachedMeta.formatLabel
                )
            )
            return
        }
        executor.execute {
            val res = fetchBytes(imageUrl, pageUrl)
            var result: ImagePreviewMeta? = null
            if (res != null) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(res.first, 0, res.first.size, opts)
                val fullW = opts.outWidth.coerceAtLeast(0)
                val fullH = opts.outHeight.coerceAtLeast(0)
                val sizeBytes = res.first.size
                val fmtLabel = formatLabelFromMime(res.second)
                metaCache[imageUrl] = CachedImageDetails(fullW, fullH, sizeBytes, fmtLabel)

                var sample = 1
                if (maxSampleDim > 0 && fullW > 0 && fullH > 0) {
                    while (fullW / sample > maxSampleDim || fullH / sample > maxSampleDim) {
                        sample *= 2
                    }
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = BitmapFactory.decodeByteArray(res.first, 0, res.first.size, decodeOpts)
                if (bmp != null) {
                    cache.put(cacheKey, bmp)
                    result = ImagePreviewMeta(
                        bmp,
                        if (fullW > 0) fullW else bmp.width,
                        if (fullH > 0) fullH else bmp.height,
                        sizeBytes,
                        fmtLabel
                    )
                }
            }
            mainHandler.post { onLoaded(result) }
        }
    }

    fun saveImageToDownloads(
        context: Context,
        imageUrl: String,
        pageUrl: String,
        formatChoice: String,
        customBaseName: String? = null,
        subFolder: String = OFOQ_IMAGES_FOLDER
    ): String? =
        saveImageToDownloadsWithUri(context, imageUrl, pageUrl, formatChoice, customBaseName, subFolder)?.first

    fun saveImageToDownloadsWithUri(
        context: Context,
        imageUrl: String,
        pageUrl: String,
        formatChoice: String,
        customBaseName: String? = null,
        subFolder: String = OFOQ_IMAGES_FOLDER,
        skipHistory: Boolean = false
    ): Pair<String, Uri?>? {
        val fetched = fetchBytes(imageUrl, pageUrl) ?: return null
        val rawBytes = fetched.first
        val mime = fetched.second

        var outBytes = rawBytes
        var outMime = mime.substringBefore(";").trim().ifBlank { "image/jpeg" }
        var ext = when {
            outMime.contains("png") -> "png"
            outMime.contains("webp") -> "webp"
            outMime.contains("gif") -> "gif"
            else -> "jpg"
        }

        if (formatChoice != "original") {
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
            if (decoded != null) {
                try {
                    val baos = ByteArrayOutputStream()
                    when (formatChoice) {
                        "png" -> {
                            decoded.compress(Bitmap.CompressFormat.PNG, 100, baos)
                            outMime = "image/png"
                            ext = "png"
                        }
                        "webp" -> {
                            @Suppress("DEPRECATION")
                            decoded.compress(Bitmap.CompressFormat.WEBP, 92, baos)
                            outMime = "image/webp"
                            ext = "webp"
                        }
                        else -> {
                            decoded.compress(Bitmap.CompressFormat.JPEG, 94, baos)
                            outMime = "image/jpeg"
                            ext = "jpg"
                        }
                    }
                    outBytes = baos.toByteArray()
                } finally {
                    decoded.recycle()
                }
            }
        }

        val guessed = URLUtil.guessFileName(imageUrl, null, outMime)
        val safeCustom = customBaseName?.replace(Regex("[\\\\/:*?\"<>|]"), "_")?.trim().orEmpty()
        val base = if (safeCustom.isNotEmpty()) {
            safeCustom
        } else {
            guessed.substringBeforeLast(".").ifBlank { "image_${System.currentTimeMillis()}" }
        }
        val fileName = "${base}.${ext}"
        val cleanFolder = sanitizeDownloadFolder(subFolder)
        var savedUri: Uri? = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relPath = expectedDownloadsRelativePath(cleanFolder)
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, outMime)
                put(MediaStore.Downloads.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            try {
                resolver.openOutputStream(uri)?.use { it.write(outBytes) }
                    ?: throw IllegalStateException("تعذر فتح ملف الحفظ")
                val publishValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                if (resolver.update(uri, publishValues, null, null) <= 0) {
                    throw IllegalStateException("تعذر اعتماد ملف الحفظ")
                }
                if (cleanFolder.isNotBlank() && !isUriStoredInDownloadsFolder(context, uri, cleanFolder)) {
                    throw IllegalStateException("لم يؤكد Android حفظ الصورة داخل المجلد المطلوب: $cleanFolder")
                }
                savedUri = uri
            } catch (_: Exception) {
                try { resolver.delete(uri, null, null) } catch (_: Exception) { }
                return null
            }
        } else {
            val baseDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val dir = if (cleanFolder.isBlank()) baseDownloads else File(baseDownloads, cleanFolder)
            if (!dir.exists() && !dir.mkdirs()) return null
            val outFile = File(dir, fileName)
            try {
                FileOutputStream(outFile).use { it.write(outBytes) }
                savedUri = Uri.fromFile(outFile)
            } catch (_: Exception) {
                try { outFile.delete() } catch (_: Exception) { }
                return null
            }
        }

        if (!skipHistory) {
            try {
                DownloadHistoryStore.addRecord(context, fileName, imageUrl, pageUrl, ext.uppercase())
            } catch (_: Exception) {
            }
        }
        return Pair(fileName, savedUri)
    }

    fun saveImageToTreeUri(
        context: Context,
        treeUri: Uri,
        imageUrl: String,
        pageUrl: String,
        formatChoice: String,
        customBaseName: String? = null,
        skipHistory: Boolean = false
    ): Pair<String, Uri?>? {
        val fetched = fetchBytes(imageUrl, pageUrl) ?: return null
        val rawBytes = fetched.first
        val mime = fetched.second

        var outBytes = rawBytes
        var outMime = mime.substringBefore(";").trim().ifBlank { "image/jpeg" }
        var ext = when {
            outMime.contains("png") -> "png"
            outMime.contains("webp") -> "webp"
            outMime.contains("gif") -> "gif"
            else -> "jpg"
        }
        if (formatChoice != "original") {
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
            if (decoded != null) {
                try {
                    val baos = ByteArrayOutputStream()
                    when (formatChoice) {
                        "png" -> {
                            decoded.compress(Bitmap.CompressFormat.PNG, 100, baos)
                            outMime = "image/png"
                            ext = "png"
                        }
                        "webp" -> {
                            @Suppress("DEPRECATION")
                            decoded.compress(Bitmap.CompressFormat.WEBP, 92, baos)
                            outMime = "image/webp"
                            ext = "webp"
                        }
                        else -> {
                            decoded.compress(Bitmap.CompressFormat.JPEG, 94, baos)
                            outMime = "image/jpeg"
                            ext = "jpg"
                        }
                    }
                    outBytes = baos.toByteArray()
                } finally {
                    decoded.recycle()
                }
            }
        }

        val guessed = URLUtil.guessFileName(imageUrl, null, outMime)
        val safeCustom = customBaseName?.replace(Regex("[\\\\/:*?\"<>|]"), "_")?.trim().orEmpty()
        val base = if (safeCustom.isNotEmpty()) {
            safeCustom
        } else {
            guessed.substringBeforeLast(".").ifBlank { "image_${System.currentTimeMillis()}" }
        }
        val fileName = "${base}.${ext}"

        return try {
            val docId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val createdUri = android.provider.DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                outMime,
                fileName
            ) ?: return null
            context.contentResolver.openOutputStream(createdUri)?.use { it.write(outBytes) }
                ?: run {
                    try { android.provider.DocumentsContract.deleteDocument(context.contentResolver, createdUri) } catch (_: Exception) {}
                    return null
                }
            if (!skipHistory) {
                try {
                    DownloadHistoryStore.addRecord(context, fileName, imageUrl, pageUrl, ext.uppercase())
                } catch (_: Exception) {}
            }
            Pair(fileName, createdUri)
        } catch (_: Exception) {
            null
        }
    }

    fun exportZipToDownloads(
        context: Context,
        urls: List<String>,
        pageUrl: String,
        entryBaseNames: List<String>? = null,
        subFolder: String = OFOQ_IMAGES_FOLDER,
        skipHistory: Boolean = false
    ): String? {
        val baos = ByteArrayOutputStream()
        var added = 0
        ZipOutputStream(baos).use { zos ->
            urls.forEachIndexed { idx, url ->
                val fetched = fetchBytes(url, pageUrl) ?: return@forEachIndexed
                val rawName = URLUtil.guessFileName(url, null, fetched.second)
                val ext = rawName.substringAfterLast(".", "jpg").ifBlank { "jpg" }
                val customBase = entryBaseNames?.getOrNull(idx)?.replace(Regex("[\\\\/:*?\"<>|]"), "_")?.trim().orEmpty()
                val entryName = if (customBase.isNotEmpty()) "${customBase}.${ext}" else "${idx + 1}_$rawName"
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(fetched.first)
                zos.closeEntry()
                added++
            }
        }
        if (added == 0) return null
        val zipName = "OfoqImages_${System.currentTimeMillis()}.zip"
        val cleanFolder = sanitizeDownloadFolder(subFolder)
        val zipBytes = baos.toByteArray()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, zipName)
                put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                put(MediaStore.Downloads.RELATIVE_PATH, expectedDownloadsRelativePath(cleanFolder))
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            try {
                resolver.openOutputStream(uri)?.use { it.write(zipBytes) }
                    ?: throw IllegalStateException("تعذر فتح ملف ZIP")
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (_: Exception) {
                try { resolver.delete(uri, null, null) } catch (_: Exception) { }
                return null
            }
        } else {
            val baseDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val dir = if (cleanFolder.isBlank()) baseDownloads else File(baseDownloads, cleanFolder)
            if (!dir.exists() && !dir.mkdirs()) return null
            FileOutputStream(File(dir, zipName)).use { it.write(zipBytes) }
        }

        if (!skipHistory) {
            DownloadHistoryStore.addRecord(context, zipName, pageUrl, pageUrl, "ZIP ($added)")
        }
        return zipName
    }

    fun saveTextFileToDownloads(
        context: Context,
        fileName: String,
        textContent: String,
        subFolder: String = OFOQ_IMAGES_FOLDER
    ): Boolean {
        val cleanName = fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "tags.txt" }
        val cleanFolder = sanitizeDownloadFolder(subFolder)
        val bytes = textContent.toByteArray(Charsets.UTF_8)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, cleanName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, expectedDownloadsRelativePath(cleanFolder))
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                try {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: throw IllegalStateException("تعذر فتح ملف إثبات المجلد")
                    val publishValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    if (resolver.update(uri, publishValues, null, null) <= 0) {
                        throw IllegalStateException("تعذر اعتماد ملف إثبات المجلد")
                    }
                    if (!isUriStoredInDownloadsFolder(context, uri, cleanFolder)) {
                        throw IllegalStateException("لم يؤكد Android مسار مجلد Downloads/$cleanFolder")
                    }
                } catch (_: Exception) {
                    try { resolver.delete(uri, null, null) } catch (_: Exception) {}
                    return false
                }
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    cleanFolder
                )
                if (!dir.exists() && !dir.mkdirs()) return false
                if (!dir.isDirectory) return false
                val outFile = File(dir, cleanName)
                FileOutputStream(outFile).use { it.write(bytes) }
                if (!outFile.isFile || outFile.length() != bytes.size.toLong()) return false
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun saveLocalFolderZipToDownloads(
        context: Context,
        uris: List<Uri>,
        folderTitle: String,
        safeDirName: String,
        tags: List<String>,
        sourceUrl: String
    ): Pair<String, Uri?>? {
        if (uris.isEmpty()) return null
        val baos = ByteArrayOutputStream()
        var added = 0
        ZipOutputStream(baos).use { zos ->
            uris.forEachIndexed { idx, uri ->
                val rawBytes = try {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                } catch (_: Exception) {
                    null
                } ?: return@forEachIndexed
                if (rawBytes.isEmpty()) return@forEachIndexed
                val rawName = queryDisplayName(context, uri).ifBlank { "image_${idx + 1}.jpg" }
                val cleanEntry = rawName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                zos.putNextEntry(ZipEntry("${idx + 1}_$cleanEntry"))
                zos.write(rawBytes)
                zos.closeEntry()
                added++
            }
            if (added > 0 && tags.isNotEmpty()) {
                val safeSlug = sanitizeDownloadFolder(safeDirName).ifBlank { "ofoq_folder" }
                val sidecarText = buildString {
                    appendLine("Title: $folderTitle")
                    if (sourceUrl.isNotBlank()) appendLine("Source: $sourceUrl")
                    appendLine("Tags (${tags.size}):")
                    appendLine(tags.joinToString(" ") { "#${it.trim().removePrefix("#")}" })
                }
                zos.putNextEntry(ZipEntry("${safeSlug}_tags.txt"))
                zos.write(sidecarText.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        if (added == 0) return null
        val cleanSlug = sanitizeDownloadFolder(safeDirName).ifBlank { "OfoqFolder" }
        val zipName = "${cleanSlug}_${System.currentTimeMillis()}.zip"
        val cleanFolder = if (cleanSlug == OFOQ_IMAGES_FOLDER) OFOQ_IMAGES_FOLDER else "$OFOQ_IMAGES_FOLDER/$cleanSlug"
        val zipBytes = baos.toByteArray()
        var savedUri: Uri? = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, zipName)
                put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                put(MediaStore.Downloads.RELATIVE_PATH, expectedDownloadsRelativePath(cleanFolder))
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            try {
                resolver.openOutputStream(uri)?.use { it.write(zipBytes) }
                    ?: throw IllegalStateException("تعذر حفظ ملف ZIP")
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                savedUri = uri
            } catch (_: Exception) {
                try { resolver.delete(uri, null, null) } catch (_: Exception) { }
                return null
            }
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                cleanFolder
            )
            if (!dir.exists() && !dir.mkdirs()) return null
            val outFile = File(dir, zipName)
            FileOutputStream(outFile).use { it.write(zipBytes) }
            savedUri = try {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            } catch (_: Exception) {
                Uri.fromFile(outFile)
            }
        }

        DownloadHistoryStore.addRecord(context, zipName, sourceUrl, sourceUrl, "ZIP ($added)")
        return Pair(zipName, savedUri)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        if ("content".equals(uri.scheme, ignoreCase = true)) {
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) return c.getString(idx).orEmpty()
                    }
                }
            } catch (_: Exception) {
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.trim().orEmpty()
    }
}
