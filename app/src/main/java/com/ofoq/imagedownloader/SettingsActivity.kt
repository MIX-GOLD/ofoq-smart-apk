package com.ofoq.imagedownloader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SettingsActivity : AppCompatActivity() {

    private lateinit var tvOpenRouterStatus: TextView
    private lateinit var btnOpenRouterApiKey: Button
    private lateinit var btnOpenRouterModel: Button
    private lateinit var btnOpenRouterTest: Button
    private lateinit var btnPrefGoogle: Button
    private lateinit var btnPrefImages: Button
    private lateinit var btnPrefPixiv: Button
    private lateinit var btnPrefFmtOrig: Button
    private lateinit var btnPrefFmtJpg: Button
    private lateinit var btnPrefFmtPng: Button
    private lateinit var btnPrefFmtWebp: Button
    private lateinit var btnAiQualityBest: Button
    private lateinit var btnAiQualityLowest: Button
    private var pendingExportJson: String = ""

    private val exportBackupFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null || pendingExportJson.isBlank()) return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(pendingExportJson.toByteArray(Charsets.UTF_8))
                stream.flush()
            }
            Toast.makeText(this, "تم حفظ ملف النسخة الاحتياطية (JSON) بنجاح", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "تعذر حفظ الملف: ${e.message}", Toast.LENGTH_LONG).show()
        } finally {
            pendingExportJson = ""
        }
    }

    private val importBackupFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val raw = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (raw.isBlank()) {
                Toast.makeText(this, "الملف المختار فارغ", Toast.LENGTH_SHORT).show()
                return@registerForActivityResult
            }
            restoreBackupFromJson(raw)
        } catch (e: Exception) {
            Toast.makeText(this, "تعذر قراءة الملف: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        findViewById<ImageButton>(R.id.btnSettingsBack).setOnClickListener { finish() }

        tvOpenRouterStatus = findViewById(R.id.tvOpenRouterStatus)
        btnOpenRouterApiKey = findViewById(R.id.btnOpenRouterApiKey)
        btnOpenRouterModel = findViewById(R.id.btnOpenRouterModel)
        btnOpenRouterTest = findViewById(R.id.btnOpenRouterTest)

        btnOpenRouterApiKey.setOnClickListener {
            showOpenRouterKeyDialog()
        }
        btnOpenRouterModel.setOnClickListener {
            showOpenRouterModelDialog()
        }
        btnOpenRouterTest.setOnClickListener {
            runOpenRouterConnectionTest()
        }
        refreshOpenRouterCard()

        findViewById<Button>(R.id.btnKeyboardSetup).setOnClickListener {
            startActivity(Intent(this, KeyboardSetupActivity::class.java))
        }

        val swKeyboardTyping = findViewById<SwitchCompat>(R.id.swKeyboardTyping)
        swKeyboardTyping.isChecked = AppSettingsStore.isKeyboardTypingEnabled(this)
        swKeyboardTyping.setOnCheckedChangeListener { _, checked ->
            AppSettingsStore.setKeyboardTypingEnabled(this, checked)
            Toast.makeText(
                this,
                if (checked) "تم تفعيل الكتابة بالكيبورد" else "تم قفل الكتابة بالكيبورد (كتابة بدون كيبورد)",
                Toast.LENGTH_SHORT
            ).show()
        }

        val swDeepScan = findViewById<SwitchCompat>(R.id.swDeepScan)
        val swFullRes = findViewById<SwitchCompat>(R.id.swFullRes)
        val swMinSize200 = findViewById<SwitchCompat>(R.id.swMinSize200)
        val swAiAutoClean = findViewById<SwitchCompat>(R.id.swAiAutoClean)

        swDeepScan.isChecked = AppSettingsStore.isDeepScanEnabled(this)
        swFullRes.isChecked = AppSettingsStore.isPreferFullRes(this)
        swMinSize200.isChecked = AppSettingsStore.isFilterMin200(this)
        swAiAutoClean.isChecked = AppSettingsStore.isAiAutoCleanEnabled(this)

        swDeepScan.setOnCheckedChangeListener { _, checked ->
            AppSettingsStore.setDeepScanEnabled(this, checked)
        }
        swFullRes.setOnCheckedChangeListener { _, checked ->
            AppSettingsStore.setPreferFullRes(this, checked)
        }
        swMinSize200.setOnCheckedChangeListener { _, checked ->
            AppSettingsStore.setFilterMin200(this, checked)
        }
        swAiAutoClean.setOnCheckedChangeListener { _, checked ->
            AppSettingsStore.setAiAutoCleanEnabled(this, checked)
        }

        btnAiQualityBest = findViewById(R.id.btnAiQualityBest)
        btnAiQualityLowest = findViewById(R.id.btnAiQualityLowest)
        btnAiQualityBest.setOnClickListener {
            AppSettingsStore.setAiAutoQualityMode(this, "best")
            refreshAiQualityButtons()
        }
        btnAiQualityLowest.setOnClickListener {
            AppSettingsStore.setAiAutoQualityMode(this, "lowest")
            refreshAiQualityButtons()
        }
        refreshAiQualityButtons()

        btnPrefGoogle = findViewById(R.id.btnPrefGoogle)
        btnPrefImages = findViewById(R.id.btnPrefImages)
        btnPrefPixiv = findViewById(R.id.btnPrefPixiv)

        btnPrefGoogle.setOnClickListener {
            AppSettingsStore.setHomeMode(this, "google")
            refreshModeButtons()
        }
        btnPrefImages.setOnClickListener {
            AppSettingsStore.setHomeMode(this, "images")
            refreshModeButtons()
        }
        btnPrefPixiv.setOnClickListener {
            AppSettingsStore.setHomeMode(this, "pixiv")
            refreshModeButtons()
        }
        refreshModeButtons()

        btnPrefFmtOrig = findViewById(R.id.btnPrefFmtOrig)
        btnPrefFmtJpg = findViewById(R.id.btnPrefFmtJpg)
        btnPrefFmtPng = findViewById(R.id.btnPrefFmtPng)
        btnPrefFmtWebp = findViewById(R.id.btnPrefFmtWebp)

        btnPrefFmtOrig.setOnClickListener {
            AppSettingsStore.setDefaultFormat(this, "original")
            refreshFormatButtons()
        }
        btnPrefFmtJpg.setOnClickListener {
            AppSettingsStore.setDefaultFormat(this, "jpeg")
            refreshFormatButtons()
        }
        btnPrefFmtPng.setOnClickListener {
            AppSettingsStore.setDefaultFormat(this, "png")
            refreshFormatButtons()
        }
        btnPrefFmtWebp.setOnClickListener {
            AppSettingsStore.setDefaultFormat(this, "webp")
            refreshFormatButtons()
        }
        refreshFormatButtons()

        findViewById<Button>(R.id.btnClearBrowserData).setOnClickListener {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            Toast.makeText(this, "تم مسح الكوكيز وبيانات التصفح", Toast.LENGTH_SHORT).show()
        }

        val versionLine = "v${BuildConfig.VERSION_NAME} (versionCode ${BuildConfig.VERSION_CODE}) · ${BuildConfig.BUILD_TYPE}"
        val packageIdLine = "${BuildConfig.APPLICATION_ID} (minSdk 24 / targetSdk 34)"
        val signingSha256 = readSigningFingerprintSha256()
        val historyCount = DownloadHistoryStore.getAll(this).size
        val foldersCount = PixivFoldersStore.getAll(this).size
        val albumsCount = ImgbbAlbumsStore.getAlbums(this).size
        val bookmarksCount = BookmarksStore.getAll(this).size
        val visitsCount = BrowsingHistoryStore.getAll(this).size
        val cleanedCount = AiCleanedLogStore.getAll(this).size
        val storageLine = "ofoq_prefs, ofoq_history ($historyCount تنزيل، $foldersCount مجلد، $albumsCount ألبوم ImgBB، $bookmarksCount إشارة، $visitsCount زيارة، $cleanedCount تنظيف AI) · Downloads/OfoqImages"

        findViewById<TextView>(R.id.tvDebugVersion).text = versionLine
        findViewById<TextView>(R.id.tvDebugPackageId).text = packageIdLine
        findViewById<TextView>(R.id.tvDebugSigningKey).text = signingSha256
        findViewById<TextView>(R.id.tvDebugStorageInfo).text = storageLine

        findViewById<Button>(R.id.btnCopyDebugInfo).setOnClickListener {
            val report = listOf(
                "App: أفق للصور",
                "Version: $versionLine",
                "Package ID: ${BuildConfig.APPLICATION_ID}",
                "Signing SHA-256: $signingSha256",
                "Storage: $storageLine"
            ).joinToString("\n")
            copyToClipboard("Ofoq Debug Info", report)
            Toast.makeText(this, "تم نسخ معلومات التصحيح ومفتاح التشغيل", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnExportBackupJson).setOnClickListener {
            val backupJson = buildBackupJsonString()
            AlertDialog.Builder(this)
                .setTitle("تصدير النسخة الاحتياطية (JSON)")
                .setItems(arrayOf("حفظ كملف JSON على الجهاز", "نسخ JSON إلى الحافظة")) { _, which ->
                    if (which == 0) {
                        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        pendingExportJson = backupJson
                        exportBackupFileLauncher.launch("ofoq-backup-$stamp.json")
                    } else {
                        copyToClipboard("Ofoq Backup JSON", backupJson)
                        Toast.makeText(this, "تم نسخ النسخة الاحتياطية الكاملة (JSON) للحافظة", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("إلغاء", null)
                .show()
        }
        findViewById<Button>(R.id.btnImportBackupJson).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("استعادة النسخة الاحتياطية (JSON)")
                .setItems(arrayOf("اختيار ملف JSON من الجهاز", "لصق واستعادة من الحافظة")) { _, which ->
                    if (which == 0) {
                        importBackupFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    } else {
                        restoreBackupFromClipboard()
                    }
                }
                .setNegativeButton("إلغاء", null)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        findViewById<SwitchCompat>(R.id.swKeyboardTyping)?.isChecked =
            AppSettingsStore.isKeyboardTypingEnabled(this)
    }

    private fun refreshOpenRouterCard() {
        val configured = OpenRouterVisionAnalyzer.isConfigured(this)
        val activeModel = OpenRouterKeyStore.getModel(this)
        tvOpenRouterStatus.text = if (configured) {
            "الحالة: مفتاح OpenRouter مفعّل ✓ · النموذج: $activeModel"
        } else {
            "الحالة: غير مفعّل (يعمل التحليل المحلي فقط) · النموذج: $activeModel"
        }
        tvOpenRouterStatus.setTextColor(
            Color.parseColor(if (configured) "#6EE7B7" else "#93C5FD")
        )
        btnOpenRouterApiKey.text = if (configured) {
            "تعديل أو حذف مفتاح OpenRouter"
        } else {
            "إعداد مفتاح OpenRouter"
        }
    }

    private fun showOpenRouterKeyDialog() {
        val input = EditText(this).apply {
            hint = "sk-or-v1-..."
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(OpenRouterKeyStore.get(this@SettingsActivity))
            setSelection(text.length)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 12, 48, 0)
            addView(input, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            addView(TextView(this@SettingsActivity).apply {
                text = "المفتاح يُحفظ مشفراً على هذا الجهاز فقط (AES-GCM)."
                setTextColor(Color.LTGRAY)
                textSize = 12f
                setPadding(0, 12, 0, 0)
            })
        }
        AlertDialog.Builder(this)
            .setTitle("مفتاح OpenRouter")
            .setView(container)
            .setPositiveButton("حفظ") { _, _ ->
                val key = input.text.toString().trim()
                if (key.startsWith("sk-or-") && key.length > 20) {
                    OpenRouterKeyStore.save(this, key)
                    refreshOpenRouterCard()
                    Toast.makeText(this, "تم حفظ المفتاح بشكل مشفر", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "المفتاح غير مكتمل (يبدأ عادةً بـ sk-or-)", Toast.LENGTH_LONG).show()
                }
            }
            .setNeutralButton("حذف المفتاح") { _, _ ->
                OpenRouterKeyStore.clear(this)
                refreshOpenRouterCard()
                Toast.makeText(this, "تم حذف المفتاح من هذا الهاتف", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showOpenRouterModelDialog() {
        val presets = OpenRouterVisionAnalyzer.PRESET_MODELS
        val current = OpenRouterKeyStore.getModel(this)
        val options = presets.map { model ->
            if (model == current) "$model ✓" else model
        }.toMutableList().apply {
            add("إدخال معرف نموذج مخصص...")
        }
        AlertDialog.Builder(this)
            .setTitle("اختر نموذج OpenRouter للرؤية")
            .setItems(options.toTypedArray()) { _, which ->
                if (which < presets.size) {
                    OpenRouterKeyStore.saveModel(this, presets[which])
                    refreshOpenRouterCard()
                    Toast.makeText(this, "تم اعتماد النموذج: ${presets[which]}", Toast.LENGTH_SHORT).show()
                } else {
                    val etCustom = EditText(this).apply {
                        hint = "مثال: google/gemini-2.0-flash-exp:free"
                        setText(current)
                        setSelection(text.length)
                    }
                    AlertDialog.Builder(this)
                        .setTitle("معرف نموذج OpenRouter المخصص")
                        .setView(etCustom)
                        .setPositiveButton("حفظ") { _, _ ->
                            val custom = etCustom.text.toString().trim()
                            if (custom.isNotEmpty()) {
                                OpenRouterKeyStore.saveModel(this, custom)
                                refreshOpenRouterCard()
                                Toast.makeText(this, "تم حفظ النموذج: $custom", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .setNegativeButton("إلغاء", null)
                        .show()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun runOpenRouterConnectionTest() {
        if (!OpenRouterVisionAnalyzer.isConfigured(this)) {
            Toast.makeText(this, "أضف مفتاح OpenRouter أولاً", Toast.LENGTH_SHORT).show()
            showOpenRouterKeyDialog()
            return
        }
        btnOpenRouterTest.isEnabled = false
        btnOpenRouterTest.text = "جاري الفحص..."
        Thread {
            val (ok, msg) = OpenRouterVisionAnalyzer.testConnection(this)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                btnOpenRouterTest.isEnabled = true
                btnOpenRouterTest.text = "اختبار الاتصال"
                AlertDialog.Builder(this)
                    .setTitle(if (ok) "اتصال OpenRouter جاهز" else "تعذر الاتصال بـ OpenRouter")
                    .setMessage(msg)
                    .setPositiveButton("حسنًا", null)
                    .show()
            }
        }.start()
    }

    private fun refreshModeButtons() {
        val mode = AppSettingsStore.getHomeMode(this)
        listOf("google" to btnPrefGoogle, "images" to btnPrefImages, "pixiv" to btnPrefPixiv).forEach { (id, btn) ->
            val active = id == mode
            btn.setBackgroundResource(if (active) R.drawable.bg_active_chip else R.drawable.bg_dark_chip)
            btn.setTextColor(if (active) Color.WHITE else Color.parseColor("#F4F4F5"))
        }
    }

    private fun refreshAiQualityButtons() {
        val mode = AppSettingsStore.getAiAutoQualityMode(this)
        listOf(
            "best" to btnAiQualityBest,
            "lowest" to btnAiQualityLowest
        ).forEach { (id, btn) ->
            val active = id == mode
            btn.setBackgroundResource(if (active) R.drawable.bg_active_chip else R.drawable.bg_dark_chip)
            btn.setTextColor(if (active) Color.WHITE else Color.parseColor("#E4E4E7"))
        }
    }

    private fun refreshFormatButtons() {
        val fmt = AppSettingsStore.getDefaultFormat(this)
        listOf(
            "original" to btnPrefFmtOrig,
            "jpeg" to btnPrefFmtJpg,
            "png" to btnPrefFmtPng,
            "webp" to btnPrefFmtWebp
        ).forEach { (id, btn) ->
            val active = id == fmt
            btn.setBackgroundResource(if (active) R.drawable.bg_active_chip else R.drawable.bg_dark_chip)
            btn.setTextColor(if (active) Color.WHITE else Color.parseColor("#F4F4F5"))
        }
    }

    private fun readSigningFingerprintSha256(): String {
        return try {
            val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = packageManager.getPackageInfo(
                    packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                val info = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            }
            if (certBytes == null) {
                "غير متاح"
            } else {
                val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
                digest.joinToString(":") { "%02X".format(it) }
            }
        } catch (_: Exception) {
            "تعذر قراءة بصمة التوقيع"
        }
    }

    private fun buildBackupJsonString(): String {
        val arr = JSONArray()
        for (item in DownloadHistoryStore.getAll(this)) {
            arr.put(JSONObject().apply {
                put("title", item.title)
                put("imageUrl", item.imageUrl)
                put("pageUrl", item.pageUrl)
                put("format", item.format)
                put("timestamp", item.timestamp)
            })
        }
        val visits = JSONArray()
        for (visit in BrowsingHistoryStore.getAll(this)) {
            visits.put(JSONObject().apply {
                put("title", visit.title)
                put("url", visit.url)
                put("visitedAt", visit.visitedAt)
            })
        }
        val bookmarks = JSONArray()
        for (bm in BookmarksStore.getAll(this)) {
            bookmarks.put(JSONObject().apply {
                put("title", bm.title)
                put("url", bm.url)
                put("createdAt", bm.createdAt)
            })
        }
        val folders = JSONArray()
        for (folder in PixivFoldersStore.getAll(this)) {
            val tagsArr = JSONArray()
            folder.tags.forEach { tagsArr.put(it) }
            folders.put(JSONObject().apply {
                put("id", folder.id)
                put("title", folder.title)
                put("safeDirName", folder.safeDirName)
                put("tags", tagsArr)
                put("sourceUrl", folder.sourceUrl)
                put("imageCount", folder.imageCount)
                put("updatedAt", folder.updatedAt)
                put("author", folder.author)
            })
        }
        val imgbbAlbums = JSONArray()
        for (album in ImgbbAlbumsStore.getAlbums(this)) {
            imgbbAlbums.put(JSONObject().apply {
                put("id", album.id)
                put("title", album.title)
                put("description", album.description)
                put("privacy", album.privacy)
                put("albumUrl", album.albumUrl)
                put("sourceKey", album.sourceKey)
            })
        }
        val imgbbItems = JSONArray()
        for (it in ImgbbAlbumsStore.getItems(this)) {
            imgbbItems.put(JSONObject().apply {
                put("id", it.id)
                put("title", it.title)
                put("imageUrl", it.imageUrl)
                put("albumId", it.albumId)
                put("sourceUrl", it.sourceUrl)
            })
        }
        val recentClosed = JSONArray()
        for (tab in RecentClosedStore.getAll(this)) {
            recentClosed.put(JSONObject().apply {
                put("title", tab.title)
                put("url", tab.url)
                put("closedAt", tab.closedAt)
            })
        }
        val aiCleanedLog = JSONArray()
        for (entry in AiCleanedLogStore.getAll(this)) {
            aiCleanedLog.put(JSONObject().apply {
                put("title", entry.title)
                put("url", entry.url)
                put("reason", entry.reason)
                put("source", entry.source)
                put("cleanedAt", entry.cleanedAt)
            })
        }
        val homeMode = AppSettingsStore.getHomeMode(this)
        val defaultFormat = AppSettingsStore.getDefaultFormat(this)
        val deepScanEnabled = AppSettingsStore.isDeepScanEnabled(this)
        val preferFullRes = AppSettingsStore.isPreferFullRes(this)
        val filterMin200 = AppSettingsStore.isFilterMin200(this)
        val aiAutoCleanEnabled = AppSettingsStore.isAiAutoCleanEnabled(this)
        val aiAutoFolderEnabled = AppSettingsStore.isAiAutoFolderEnabled(this)
        val aiAutoImgbbEnabled = AppSettingsStore.isAiAutoImgbbEnabled(this)
        val aiAutoQualityMode = AppSettingsStore.getAiAutoQualityMode(this)
        val openRouterModel = OpenRouterKeyStore.getModel(this)
        val aiPageDirection = AppSettingsStore.getAiPageDirection(this)
        val aiDeleteSpeed = AppSettingsStore.getAiDeleteSpeed(this)
        val aiPageSpeed = AppSettingsStore.getAiPageSpeed(this)
        val keyboardTypingEnabled = AppSettingsStore.isKeyboardTypingEnabled(this)
        val settingsObj = JSONObject().apply {
            put("defaultGoogleMode", if (homeMode == "images") "images" else "web")
            put("autoOpenPastedUrl", true)
            put("homeMode", homeMode)
            put("defaultFormat", defaultFormat)
            put("deepScanEnabled", deepScanEnabled)
            put("preferFullRes", preferFullRes)
            put("filterMin200", filterMin200)
            put("aiAutoCleanEnabled", aiAutoCleanEnabled)
            put("aiAutoFolderEnabled", aiAutoFolderEnabled)
            put("aiAutoImgbbEnabled", aiAutoImgbbEnabled)
            put("aiAutoQualityMode", aiAutoQualityMode)
            put("openRouterModel", openRouterModel)
            put("aiPageDirection", aiPageDirection)
            put("aiDeleteSpeed", aiDeleteSpeed)
            put("aiPageSpeed", aiPageSpeed)
            put("keyboardTypingEnabled", keyboardTypingEnabled)
        }
        return JSONObject().apply {
            put("schemaVersion", 2)
            put("appId", BuildConfig.APPLICATION_ID)
            put("versionName", BuildConfig.VERSION_NAME)
            put("versionCode", BuildConfig.VERSION_CODE)
            put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date()))
            put("settings", settingsObj)
            put("homeMode", homeMode)
            put("defaultFormat", defaultFormat)
            put("deepScanEnabled", deepScanEnabled)
            put("preferFullRes", preferFullRes)
            put("filterMin200", filterMin200)
            put("aiAutoCleanEnabled", aiAutoCleanEnabled)
            put("aiAutoFolderEnabled", aiAutoFolderEnabled)
            put("aiAutoImgbbEnabled", aiAutoImgbbEnabled)
            put("aiAutoQualityMode", aiAutoQualityMode)
            put("openRouterModel", openRouterModel)
            put("aiPageDirection", aiPageDirection)
            put("aiDeleteSpeed", aiDeleteSpeed)
            put("aiPageSpeed", aiPageSpeed)
            put("keyboardTypingEnabled", keyboardTypingEnabled)
            put("history", arr)
            put("visits", visits)
            put("bookmarks", bookmarks)
            put("folders", folders)
            put("imgbbAlbums", imgbbAlbums)
            put("imgbbItems", imgbbItems)
            put("recentClosed", recentClosed)
            put("aiCleanedLog", aiCleanedLog)
        }.toString(2)
    }

    private fun restoreBackupFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val raw = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (raw.isBlank()) {
            Toast.makeText(this, "لا يوجد JSON في الحافظة", Toast.LENGTH_SHORT).show()
            return
        }
        restoreBackupFromJson(raw)
    }

    private fun restoreBackupFromJson(raw: String) {
        val backup = try {
            JSONObject(raw)
        } catch (_: Exception) {
            Toast.makeText(this, "صيغة النسخة الاحتياطية غير صحيحة", Toast.LENGTH_LONG).show()
            return
        }
        if (backup.optString("appId") != BuildConfig.APPLICATION_ID) {
            Toast.makeText(this, "هذه النسخة ليست لتطبيق أفق للصور", Toast.LENGTH_LONG).show()
            return
        }
        val schemaVersion = backup.optInt("schemaVersion", 0)
        if (schemaVersion != 0 && schemaVersion != 1 && schemaVersion != 2) {
            Toast.makeText(this, "إصدار النسخة الاحتياطية غير مدعوم", Toast.LENGTH_LONG).show()
            return
        }
        val settingsObj = backup.optJSONObject("settings")
        val history = backup.optJSONArray("history")
        val records = history?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                DownloadRecord(
                    title = item.optString("title", "صورة"),
                    imageUrl = item.optString("imageUrl", ""),
                    pageUrl = item.optString("pageUrl", ""),
                    format = item.optString("format", "original"),
                    timestamp = item.optString("timestamp", "")
                )
            }
        }
        val visits = backup.optJSONArray("visits")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val url = item.optString("url", "").trim()
                if (!url.startsWith("http://") && !url.startsWith("https://")) return@mapNotNull null
                BrowsingVisitEntry(
                    title = item.optString("title", url),
                    url = url,
                    visitedAt = item.optString("visitedAt", "")
                )
            }
        }
        val bookmarks = backup.optJSONArray("bookmarks")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val url = item.optString("url", "").trim()
                if (!url.startsWith("http://") && !url.startsWith("https://")) return@mapNotNull null
                BookmarkEntry(
                    title = item.optString("title", url),
                    url = url,
                    createdAt = item.optString("createdAt", "")
                )
            }
        }
        val folders = backup.optJSONArray("folders")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id", "").trim().ifBlank { "fld_${System.currentTimeMillis()}_$index" }
                val title = item.optString("title", "").trim()
                if (title.isEmpty()) return@mapNotNull null
                val tagsArr = item.optJSONArray("tags") ?: JSONArray()
                val tags = (0 until tagsArr.length()).mapNotNull { t ->
                    tagsArr.optString(t).trim().removePrefix("#").takeIf { it.isNotEmpty() }
                }.distinct()
                val imgsCount = item.optInt("imageCount", item.optJSONArray("images")?.length() ?: 0).coerceAtLeast(0)
                PixivFolderRecord(
                    id = id,
                    title = title,
                    safeDirName = item.optString("safeDirName").ifBlank { PixivFoldersStore.toSafeDirName(title) },
                    tags = tags,
                    sourceUrl = item.optString("sourceUrl", ""),
                    imageCount = imgsCount,
                    updatedAt = item.optLong("updatedAt", System.currentTimeMillis()),
                    author = item.optString("author", "")
                )
            }
        }
        val imgbbAlbums = backup.optJSONArray("imgbbAlbums")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id", "").trim()
                val title = item.optString("title", "").trim()
                if (id.isEmpty() || title.isEmpty()) return@mapNotNull null
                val rawAlbumUrl = item.optString("albumUrl")
                    .ifBlank { item.optString("imgbbAlbumUrl") }
                    .ifBlank { item.optString("url") }
                    .trim()
                val safeAlbumUrl = if (rawAlbumUrl.startsWith("http://") || rawAlbumUrl.startsWith("https://")) rawAlbumUrl else ""
                ImgbbAlbumRecord(
                    id = id,
                    title = title.take(100),
                    description = item.optString("description", "").trim().take(240),
                    privacy = item.optString("privacy", "public").ifBlank { "public" },
                    albumUrl = safeAlbumUrl,
                    sourceKey = item.optString("sourceKey").ifBlank { item.optString("sourceFolderKey") }.trim().take(120)
                )
            }
        }
        val imgbbItems = backup.optJSONArray("imgbbItems")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id", "").trim()
                val imageUrl = item.optString("imageUrl", item.optString("url", "")).trim()
                if (id.isEmpty() || (!imageUrl.startsWith("http://") && !imageUrl.startsWith("https://"))) return@mapNotNull null
                val sourceUrl = item.optString("sourceUrl", "").trim()
                ImgbbItemRecord(
                    id = id,
                    title = item.optString("title", "صورة").trim().ifBlank { "صورة" },
                    imageUrl = imageUrl,
                    albumId = item.optString("albumId", "").trim(),
                    sourceUrl = if (sourceUrl.startsWith("http://") || sourceUrl.startsWith("https://")) sourceUrl else ""
                )
            }
        }
        val recentClosed = backup.optJSONArray("recentClosed")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val url = item.optString("url", "").trim()
                if (!url.startsWith("http://") && !url.startsWith("https://")) return@mapNotNull null
                RecentClosedTabEntry(
                    title = item.optString("title", url),
                    url = url,
                    closedAt = item.optString("closedAt", "")
                )
            }
        }
        val aiCleanedLog = backup.optJSONArray("aiCleanedLog")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val url = item.optString("url", "").trim()
                AiCleanedRecord(
                    title = item.optString("title", url).ifBlank { "عنصر محذوف" },
                    url = if (url.startsWith("http://") || url.startsWith("https://")) url else "",
                    reason = item.optString("reason", "تمت إزالة عنصر محذوف أو غير متاح"),
                    source = item.optString("source", "pixiv_auto_clean"),
                    cleanedAt = item.optString("cleanedAt", "")
                )
            }
        }

        val summary = buildString {
            append("سيتم استعادة الإعدادات")
            if (records != null) append("، ${records.size} تنزيل")
            if (visits != null) append("، ${visits.size} زيارة")
            if (bookmarks != null) append("، ${bookmarks.size} إشارة")
            if (folders != null) append("، ${folders.size} مجلد")
            if (imgbbAlbums != null) append("، ${imgbbAlbums.size} ألبوم ImgBB")
            if (recentClosed != null) append("، ${recentClosed.size} تبويب مغلق")
            if (aiCleanedLog != null) append("، ${aiCleanedLog.size} سجل تنظيف AI")
            append(".")
        }

        AlertDialog.Builder(this)
            .setTitle("استعادة النسخة الاحتياطية")
            .setMessage(summary)
            .setPositiveButton("استعادة") { _, _ ->
                fun optStr(key: String): String {
                    val fromSettings = settingsObj?.optString(key).orEmpty()
                    return fromSettings.ifBlank { backup.optString(key) }
                }
                fun hasKey(key: String): Boolean = (settingsObj?.has(key) == true) || backup.has(key)
                fun optBool(key: String): Boolean {
                    return if (settingsObj?.has(key) == true) settingsObj.optBoolean(key) else backup.optBoolean(key)
                }

                val homeMode = optStr("homeMode").ifBlank {
                    val googleMode = optStr("defaultGoogleMode")
                    if (googleMode == "images") "images" else ""
                }
                if (homeMode in setOf("google", "images", "pixiv")) {
                    AppSettingsStore.setHomeMode(this, homeMode)
                }
                val defaultFormat = optStr("defaultFormat")
                if (defaultFormat in setOf("original", "jpeg", "png", "webp")) {
                    AppSettingsStore.setDefaultFormat(this, defaultFormat)
                }
                if (hasKey("deepScanEnabled")) AppSettingsStore.setDeepScanEnabled(this, optBool("deepScanEnabled"))
                if (hasKey("preferFullRes")) AppSettingsStore.setPreferFullRes(this, optBool("preferFullRes"))
                if (hasKey("filterMin200")) AppSettingsStore.setFilterMin200(this, optBool("filterMin200"))
                if (hasKey("aiAutoCleanEnabled")) AppSettingsStore.setAiAutoCleanEnabled(this, optBool("aiAutoCleanEnabled"))
                if (hasKey("aiAutoFolderEnabled")) AppSettingsStore.setAiAutoFolderEnabled(this, optBool("aiAutoFolderEnabled"))
                if (hasKey("aiAutoImgbbEnabled")) AppSettingsStore.setAiAutoImgbbEnabled(this, optBool("aiAutoImgbbEnabled"))
                val restoredAiQuality = optStr("aiAutoQualityMode")
                if (restoredAiQuality in setOf("best", "lowest")) {
                    AppSettingsStore.setAiAutoQualityMode(this, restoredAiQuality)
                }
                val restoredModel = optStr("openRouterModel").trim()
                if (restoredModel.isNotEmpty()) OpenRouterKeyStore.saveModel(this, restoredModel)
                if (hasKey("aiPageDirection")) AppSettingsStore.setAiPageDirection(this, optStr("aiPageDirection"))
                if (hasKey("aiDeleteSpeed")) AppSettingsStore.setAiDeleteSpeed(this, optStr("aiDeleteSpeed"))
                if (hasKey("aiPageSpeed")) AppSettingsStore.setAiPageSpeed(this, optStr("aiPageSpeed"))
                if (hasKey("keyboardTypingEnabled")) AppSettingsStore.setKeyboardTypingEnabled(this, optBool("keyboardTypingEnabled"))

                if (records != null) DownloadHistoryStore.replaceAll(this, records)
                if (visits != null) BrowsingHistoryStore.replaceAll(this, visits)
                if (bookmarks != null) BookmarksStore.replaceAll(this, bookmarks)
                if (folders != null) PixivFoldersStore.replaceAll(this, folders)
                if (imgbbAlbums != null || imgbbItems != null) {
                    ImgbbAlbumsStore.replaceAll(this, albums = imgbbAlbums, items = imgbbItems)
                }
                if (recentClosed != null) RecentClosedStore.replaceAll(this, recentClosed)
                if (aiCleanedLog != null) AiCleanedLogStore.replaceAll(this, aiCleanedLog)

                Toast.makeText(this, "تمت استعادة النسخة الاحتياطية الكاملة بنجاح", Toast.LENGTH_LONG).show()
                recreate()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun copyToClipboard(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}
