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
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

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
        val storageLine = "ofoq_prefs, ofoq_history ($historyCount سجل) · Downloads/OfoqImages"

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
            copyToClipboard("Ofoq Backup JSON", backupJson)
            Toast.makeText(this, "تم نسخ سجل التنزيلات (JSON) للحافظة", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnImportBackupJson).setOnClickListener {
            restoreBackupFromClipboard()
        }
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
        return JSONObject().apply {
            put("appId", BuildConfig.APPLICATION_ID)
            put("versionName", BuildConfig.VERSION_NAME)
            put("versionCode", BuildConfig.VERSION_CODE)
            put("homeMode", AppSettingsStore.getHomeMode(this@SettingsActivity))
            put("defaultFormat", AppSettingsStore.getDefaultFormat(this@SettingsActivity))
            put("deepScanEnabled", AppSettingsStore.isDeepScanEnabled(this@SettingsActivity))
            put("preferFullRes", AppSettingsStore.isPreferFullRes(this@SettingsActivity))
            put("filterMin200", AppSettingsStore.isFilterMin200(this@SettingsActivity))
            put("aiAutoCleanEnabled", AppSettingsStore.isAiAutoCleanEnabled(this@SettingsActivity))
            put("aiAutoFolderEnabled", AppSettingsStore.isAiAutoFolderEnabled(this@SettingsActivity))
            put("aiAutoImgbbEnabled", AppSettingsStore.isAiAutoImgbbEnabled(this@SettingsActivity))
            put("openRouterModel", OpenRouterKeyStore.getModel(this@SettingsActivity))
            put("aiPageDirection", AppSettingsStore.getAiPageDirection(this@SettingsActivity))
            put("aiDeleteSpeed", AppSettingsStore.getAiDeleteSpeed(this@SettingsActivity))
            put("aiPageSpeed", AppSettingsStore.getAiPageSpeed(this@SettingsActivity))
            put("history", arr)
            put("visits", visits)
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
        val history = backup.optJSONArray("history")
        if (history == null) {
            Toast.makeText(this, "لا يحتوي الملف على سجل قابل للاستعادة", Toast.LENGTH_LONG).show()
            return
        }
        val records = (0 until history.length()).mapNotNull { index ->
            val item = history.optJSONObject(index) ?: return@mapNotNull null
            DownloadRecord(
                title = item.optString("title", "صورة"),
                imageUrl = item.optString("imageUrl", ""),
                pageUrl = item.optString("pageUrl", ""),
                format = item.optString("format", "original"),
                timestamp = item.optString("timestamp", "")
            )
        }
        val visitsArray = backup.optJSONArray("visits")
        val visits = visitsArray?.let { array ->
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
        AlertDialog.Builder(this)
            .setTitle("استعادة النسخة الاحتياطية")
            .setMessage("سيتم استبدال سجلات التنزيلات والزيارات والإعدادات ببيانات النسخة (${records.size} تنزيل، ${visits?.size ?: 0} زيارة).")
            .setPositiveButton("استعادة") { _, _ ->
                val homeMode = backup.optString("homeMode")
                if (homeMode in setOf("google", "images", "pixiv")) {
                    AppSettingsStore.setHomeMode(this, homeMode)
                }
                val defaultFormat = backup.optString("defaultFormat")
                if (defaultFormat in setOf("original", "jpeg", "png", "webp")) {
                    AppSettingsStore.setDefaultFormat(this, defaultFormat)
                }
                if (backup.has("deepScanEnabled")) {
                    AppSettingsStore.setDeepScanEnabled(this, backup.optBoolean("deepScanEnabled"))
                }
                if (backup.has("preferFullRes")) {
                    AppSettingsStore.setPreferFullRes(this, backup.optBoolean("preferFullRes"))
                }
                if (backup.has("filterMin200")) {
                    AppSettingsStore.setFilterMin200(this, backup.optBoolean("filterMin200"))
                }
                if (backup.has("aiAutoCleanEnabled")) {
                    AppSettingsStore.setAiAutoCleanEnabled(this, backup.optBoolean("aiAutoCleanEnabled"))
                }
                if (backup.has("aiAutoFolderEnabled")) {
                    AppSettingsStore.setAiAutoFolderEnabled(this, backup.optBoolean("aiAutoFolderEnabled"))
                }
                if (backup.has("aiAutoImgbbEnabled")) {
                    AppSettingsStore.setAiAutoImgbbEnabled(this, backup.optBoolean("aiAutoImgbbEnabled"))
                }
                val restoredModel = backup.optString("openRouterModel").trim()
                if (restoredModel.isNotEmpty()) {
                    OpenRouterKeyStore.saveModel(this, restoredModel)
                }
                if (backup.has("aiPageDirection")) {
                    AppSettingsStore.setAiPageDirection(this, backup.optString("aiPageDirection"))
                }
                if (backup.has("aiDeleteSpeed")) {
                    AppSettingsStore.setAiDeleteSpeed(this, backup.optString("aiDeleteSpeed"))
                }
                if (backup.has("aiPageSpeed")) {
                    AppSettingsStore.setAiPageSpeed(this, backup.optString("aiPageSpeed"))
                }
                DownloadHistoryStore.replaceAll(this, records)
                if (visits != null) BrowsingHistoryStore.replaceAll(this, visits)
                Toast.makeText(this, "تمت استعادة السجل والإعدادات", Toast.LENGTH_LONG).show()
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
