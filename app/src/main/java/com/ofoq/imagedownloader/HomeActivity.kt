package com.ofoq.imagedownloader

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.net.URLEncoder

class HomeActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        BrowserTabsStore.setResumeBrowserOnLaunch(this, false)
        setContentView(R.layout.activity_home)

        findViewById<ImageButton>(R.id.btnSettingsTop).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<ImageButton>(R.id.btnHistoryTop).setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        findViewById<ImageButton>(R.id.btnShareTop).setOnClickListener {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "تطبيق أفق للصور — تصفح Pixiv وجوجل وحمّل الصور بسهولة")
            }
            startActivity(Intent.createChooser(shareIntent, "مشاركة التطبيق"))
        }

        findViewById<View>(R.id.cardFiles).setOnClickListener {
            startActivity(Intent(this, FilesActivity::class.java))
        }

        findViewById<View>(R.id.cardDeep).setOnClickListener {
            openBrowser(null, false)
        }
        findViewById<ImageButton>(R.id.btnDeepPaste).setOnClickListener {
            val clip = readClipboardUrl()
            if (clip != null) {
                openBrowser(clip, false)
            } else {
                promptUrlDialog("متصفح متعمق", false)
            }
        }
        findViewById<ImageButton>(R.id.btnDeepHelp).setOnClickListener {
            showTip("متعمق", "يفتح متصفحاً كاملاً داخل التطبيق يدعم تسجيل الدخول في Pixiv وتصفح أي موقع مع زر التحميل الذكي لاكتشاف الصور.")
        }

        findViewById<View>(R.id.cardSearch).setOnClickListener {
            showKeywordSearchDialog()
        }
        findViewById<ImageButton>(R.id.btnSearchHelp).setOnClickListener {
            showTip("بحث", "بحث مباشر بالكلمة المفتاحية في صور Google أو Pixiv أو الويب مع التقاط تلقائي لصور النتائج.")
        }

        findViewById<View>(R.id.cardFast).setOnClickListener {
            promptUrlDialog("استخراج سريع للصور", true)
        }
        findViewById<ImageButton>(R.id.btnFastPaste).setOnClickListener {
            val clip = readClipboardUrl()
            if (clip != null) {
                openBrowser(clip, true)
            } else {
                promptUrlDialog("استخراج سريع للصور", true)
            }
        }
        findViewById<ImageButton>(R.id.btnFastHelp).setOnClickListener {
            showTip("سريع", "ألصق رابط أي صفحة أو عمل فني من Pixiv ليتم فحص الصور وفتح معرض الاختيار فوراً.")
        }

        findViewById<View>(R.id.cardDownloadHistory).setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }

        findViewById<View>(R.id.cardTrainingLab).setOnClickListener {
            startActivity(Intent(this, TrainingLabActivity::class.java))
        }

        findViewById<Button>(R.id.btnQuickPixivHome).setOnClickListener {
            openBrowser("https://www.pixiv.net/", false)
        }
        findViewById<Button>(R.id.btnQuickPixivDiscovery).setOnClickListener {
            openBrowser("https://www.pixiv.net/discovery?mode=all", false)
        }
        findViewById<Button>(R.id.btnQuickPixivLogin).setOnClickListener {
            openBrowser("https://accounts.pixiv.net/login", false)
        }
        findViewById<Button>(R.id.btnQuickGoogle).setOnClickListener {
            openBrowser("https://www.google.com/", false)
        }
    }

    private fun openBrowser(url: String?, autoOpenGallery: Boolean) {
        val intent = Intent(this, BrowserActivity::class.java).apply {
            if (!url.isNullOrBlank()) {
                putExtra(BrowserActivity.EXTRA_INITIAL_URL, url)
            }
            putExtra(BrowserActivity.EXTRA_AUTO_GALLERY, autoOpenGallery)
        }
        startActivity(intent)
    }

    private fun readClipboardUrl(): String? {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
        return if (text.startsWith("http://") || text.startsWith("https://")) text else null
    }

    private fun showKeywordSearchDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_keyword_search, null)
        val etKeyword = dialogView.findViewById<EditText>(R.id.etSearchKeyword)
        val btnGoogleImages = dialogView.findViewById<Button>(R.id.btnEngineGoogleImages)
        val btnPixiv = dialogView.findViewById<Button>(R.id.btnEnginePixiv)
        val btnGoogleWeb = dialogView.findViewById<Button>(R.id.btnEngineGoogleWeb)
        val btnSubmit = dialogView.findViewById<Button>(R.id.btnSubmitKeywordSearch)

        var selectedEngine = "google_images"
        val engines = listOf(
            "google_images" to btnGoogleImages,
            "pixiv" to btnPixiv,
            "google_web" to btnGoogleWeb
        )

        fun refreshEngineChips() {
            engines.forEach { (id, btn) ->
                val active = id == selectedEngine
                btn.setBackgroundResource(if (active) R.drawable.bg_active_chip else R.drawable.bg_dark_chip)
                btn.setTextColor(if (active) Color.WHITE else Color.parseColor("#F4F4F5"))
            }
        }

        engines.forEach { (id, btn) ->
            btn.setOnClickListener {
                selectedEngine = id
                refreshEngineChips()
            }
        }
        refreshEngineChips()

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()

        fun launchSearch() {
            val q = etKeyword.text.toString().trim()
            val targetUrl = if (q.isEmpty()) {
                when (selectedEngine) {
                    "pixiv" -> "https://www.pixiv.net/"
                    "google_web" -> "https://www.google.com/"
                    else -> "https://www.google.com/imghp"
                }
            } else {
                val enc = URLEncoder.encode(q, "UTF-8")
                when (selectedEngine) {
                    "pixiv" -> "https://www.pixiv.net/tags/$enc/artworks"
                    "google_web" -> "https://www.google.com/search?q=$enc"
                    else -> "https://www.google.com/search?tbm=isch&q=$enc"
                }
            }
            dialog.dismiss()
            openBrowser(targetUrl, false)
        }

        btnSubmit.setOnClickListener { launchSearch() }
        etKeyword.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_GO) {
                launchSearch()
                true
            } else {
                false
            }
        }

        dialog.show()
    }

    private fun promptUrlDialog(title: String, autoOpenGallery: Boolean) {
        val input = EditText(this).apply {
            hint = "https://www.pixiv.net/en/artworks/..."
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            readClipboardUrl()?.let { setText(it) }
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setPositiveButton("فتح") { _, _ ->
                val raw = input.text.toString().trim()
                if (raw.isNotEmpty()) {
                    val target = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
                    openBrowser(target, autoOpenGallery)
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showTip(title: String, message: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("حسناً", null)
            .show()
    }
}
