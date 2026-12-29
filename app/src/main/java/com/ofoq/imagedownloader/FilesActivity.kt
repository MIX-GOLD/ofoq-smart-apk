package com.ofoq.imagedownloader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.util.concurrent.Executors

class FilesActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SELECT_FOLDER_ID = "extra_select_folder_id"
    }

    private val localUris = mutableListOf<Uri>()
    private val uploadWorker = Executors.newSingleThreadExecutor()
    private lateinit var btnUploadImgBB: Button
    private lateinit var btnUploadFolderImgbb: Button
    private lateinit var btnGenerateFolderAiTags: Button
    private var pendingVisionTargetFolder: PixivFolderRecord? = null
    private var pendingVisionReplaceMode: Boolean = true
    private var folders: List<PixivFolderRecord> = emptyList()
    private var filteredFolders: List<PixivFolderRecord> = emptyList()
    private var selectedFolderId: String? = null
    private var searchQuery: String = ""
    private var selectedTagFilter: String = ""
    private var selectedAuthorFilter: String = ""
    private lateinit var rv: RecyclerView
    private lateinit var tvEmpty: TextView
    private lateinit var etFilesSearch: EditText
    private lateinit var llFilesFilterChips: LinearLayout
    private lateinit var llFoldersBar: LinearLayout
    private lateinit var llFolderTagsPanel: LinearLayout
    private lateinit var tvFolderTitleHeader: TextView
    private lateinit var tvFolderAuthorHeader: TextView
    private lateinit var tvFolderTags: TextView
    private lateinit var adapter: FilesAdapter

    private val imagePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            uploadToImgBB(uri)
        }
    }

    private val visionImagePicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val folder = pendingVisionTargetFolder ?: folders.firstOrNull { it.id == selectedFolderId }
        val replaceMode = pendingVisionReplaceMode
        pendingVisionTargetFolder = null
        if (folder == null || uris.isNullOrEmpty()) return@registerForActivityResult
        uris.forEach { uri ->
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
        }
        runFolderOpenRouterVisionTagging(folder, uris.take(12), replaceMode)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_files)

        selectedFolderId = intent.getStringExtra(EXTRA_SELECT_FOLDER_ID)

        findViewById<ImageButton>(R.id.btnFilesBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnImgBBSettings).setOnClickListener { configureImgBBKey() }
        findViewById<Button>(R.id.btnManageImgbbAlbums).setOnClickListener { showImgbbAlbumsManagerDialog() }
        btnUploadImgBB = findViewById(R.id.btnUploadImgBB)
        btnUploadFolderImgbb = findViewById(R.id.btnUploadFolderImgbb)
        btnGenerateFolderAiTags = findViewById(R.id.btnGenerateFolderAiTags)
        btnUploadImgBB.setOnClickListener {
            if (!ImgBBUploader.isConfigured(this)) {
                configureImgBBKey { imagePicker.launch(arrayOf("image/*")) }
            } else {
                imagePicker.launch(arrayOf("image/*"))
            }
        }
        btnUploadFolderImgbb.setOnClickListener {
            uploadActiveViewBatchToImgBB()
        }
        btnGenerateFolderAiTags.setOnClickListener {
            val active = folders.firstOrNull { it.id == selectedFolderId }
            if (active == null) {
                Toast.makeText(this, "اختر مجلدًا أولاً لتوليد وسوم AI له", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            promptGenerateFolderVisionTags(active)
        }
        tvEmpty = findViewById(R.id.tvFilesEmpty)
        etFilesSearch = findViewById(R.id.etFilesSearch)
        llFilesFilterChips = findViewById(R.id.llFilesFilterChips)
        llFoldersBar = findViewById(R.id.llFilesFoldersBar)
        llFolderTagsPanel = findViewById(R.id.llFolderTagsPanel)
        tvFolderTitleHeader = findViewById(R.id.tvFolderTitleHeader)
        tvFolderAuthorHeader = findViewById(R.id.tvFolderAuthorHeader)
        tvFolderTags = findViewById(R.id.tvFolderTags)
        rv = findViewById(R.id.rvFiles)
        rv.layoutManager = GridLayoutManager(this, 2)
        adapter = FilesAdapter()
        rv.adapter = adapter

        etFilesSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString()?.trim().orEmpty()
                applyFiltersAndRender()
            }
        })

        findViewById<ImageButton>(R.id.btnFilesRefresh).setOnClickListener {
            refreshList()
        }
        findViewById<Button>(R.id.btnFilesNewFolder).setOnClickListener {
            promptCreateManualFolder()
        }
        findViewById<Button>(R.id.btnCreateImgbbAlbum).setOnClickListener {
            val active = folders.firstOrNull { it.id == selectedFolderId } ?: return@setOnClickListener
            val shortAlbumTitle = ImgbbAlbumsStore.formatShortAlbumTitle(active.title)
            val tagsDesc = ImgbbAlbumsStore.filterEnglishTagsCsv(active.tags, shortAlbumTitle, 18)
            if (localUris.isEmpty()) {
                AlertDialog.Builder(this)
                    .setTitle("مجلد «$shortAlbumTitle»")
                    .setMessage(
                        "لا توجد صور محلية داخل Downloads/OfoqImages/${active.safeDirName} حالياً. يمكنك رفع صور عبر اختيارها من الجهاز، أو فتح ImgBB في المتصفح."
                    )
                    .setPositiveButton("فتح ImgBB") { _, _ ->
                        val targetUrl = AppSettingsStore.getImgbbProfileUrl(this).ifBlank { "https://imgbb.com/" }
                        startActivity(Intent(this, BrowserActivity::class.java).apply {
                            putExtra(BrowserActivity.EXTRA_INITIAL_URL, targetUrl)
                        })
                    }
                    .setNeutralButton("اختيار صورة للرفع") { _, _ ->
                        if (!ImgBBUploader.isConfigured(this)) {
                            configureImgBBKey { imagePicker.launch(arrayOf("image/*")) }
                        } else {
                            imagePicker.launch(arrayOf("image/*"))
                        }
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
                return@setOnClickListener
            }
            val options = arrayOf(
                "رفع صور المجلد مباشرة عبر ImgBB API (${localUris.size} صورة)",
                "فتح ImgBB في المتصفح وإنشاء الألبوم تلقائياً (${localUris.size} صورة)"
            )
            AlertDialog.Builder(this)
                .setTitle("ألبوم ImgBB — $shortAlbumTitle")
                .setItems(options) { _, which ->
                    if (which == 0) {
                        uploadBatchUrisToImgBB(
                            uris = localUris.toList(),
                            albumTitle = shortAlbumTitle,
                            albumDesc = tagsDesc,
                            sourceUrl = active.sourceUrl
                        )
                    } else {
                        AppSessionData.pendingImgbbAlbumTitle = shortAlbumTitle
                        AppSessionData.pendingImgbbAlbumDesc = tagsDesc
                        AppSessionData.pendingImgbbImageUrls = emptyList()
                        AppSessionData.pendingImgbbAlbumPrivacy = "public"
                        AppSessionData.pendingImgbbBatchUris = localUris.toList()
                        AppSessionData.pendingImgbbBatchFolderTitle = shortAlbumTitle
                        AppSessionData.pendingImgbbBatchTotal = localUris.size
                        val targetUrl = AppSettingsStore.getImgbbProfileUrl(this).ifBlank { "https://imgbb.com/" }
                        Toast.makeText(
                            this,
                            "جاري فتح ImgBB لإنشاء ألبوم «$shortAlbumTitle» ورفع ${localUris.size} صورة تلقائياً...",
                            Toast.LENGTH_LONG
                        ).show()
                        val browser = Intent(this, BrowserActivity::class.java).apply {
                            putExtra(BrowserActivity.EXTRA_INITIAL_URL, targetUrl)
                        }
                        startActivity(browser)
                    }
                }
                .setNegativeButton("إلغاء", null)
                .show()
        }
        findViewById<Button>(R.id.btnExportFolderZip).setOnClickListener {
            val active = folders.firstOrNull { it.id == selectedFolderId } ?: return@setOnClickListener
            exportSelectedFolderZip(active)
        }
        findViewById<Button>(R.id.btnEditFolderTags).setOnClickListener {
            val active = folders.firstOrNull { it.id == selectedFolderId } ?: return@setOnClickListener
            promptEditFolderTags(active)
        }
        findViewById<Button>(R.id.btnRenameFolder).setOnClickListener {
            val active = folders.firstOrNull { it.id == selectedFolderId } ?: return@setOnClickListener
            promptRenameFolder(active)
        }
        findViewById<Button>(R.id.btnCopyFolderTags).setOnClickListener {
            val active = folders.firstOrNull { it.id == selectedFolderId } ?: return@setOnClickListener
            if (active.tags.isEmpty()) {
                Toast.makeText(this, "لا توجد وسوم محفوظة في هذا المجلد", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val text = active.tags.joinToString(" ") { "#$it" }
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Pixiv Tags", text))
            Toast.makeText(this, "تم نسخ ${active.tags.size} وسم إلى الحافظة", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnFolderMoreActions).setOnClickListener {
            val active = folders.firstOrNull { it.id == selectedFolderId } ?: return@setOnClickListener
            showFolderMoreActionsDialog(active)
        }

        refreshList()
    }

    override fun onDestroy() {
        uploadWorker.shutdownNow()
        super.onDestroy()
    }

    private fun configureImgBBKey(afterSave: (() -> Unit)? = null) {
        val input = EditText(this).apply {
            hint = "ImgBB API Key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(ImgBBKeyStore.get(this@FilesActivity))
            setSelection(text.length)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("إعداد ImgBB")
            .setMessage("أدخل مفتاح API. سيُحفظ مشفراً على هذا الجهاز فقط ولن يُضمّن في ملفات التطبيق.")
            .setView(input)
            .setPositiveButton("حفظ", null)
            .setNeutralButton("حذف المفتاح") { _, _ ->
                ImgBBKeyStore.clear(this)
                Toast.makeText(this, "تم حذف مفتاح ImgBB", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val apiKey = input.text.toString().trim()
                if (apiKey.isBlank()) {
                    input.error = "أدخل مفتاح ImgBB"
                    return@setOnClickListener
                }
                ImgBBKeyStore.save(this, apiKey)
                dialog.dismiss()
                Toast.makeText(this, "تم حفظ مفتاح ImgBB على هذا الجهاز", Toast.LENGTH_SHORT).show()
                afterSave?.invoke()
            }
        }
        dialog.show()
    }

    private fun configureOpenRouterKeyDialog(afterSave: (() -> Unit)? = null) {
        val input = EditText(this).apply {
            hint = "sk-or-v1-..."
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(OpenRouterKeyStore.get(this@FilesActivity))
            setSelection(text.length)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("إعداد OpenRouter AI")
            .setMessage("أدخل مفتاح OpenRouter API المجاني. يُحفظ مشفرًا على الجهاز فقط (النموذج النشط: ${OpenRouterKeyStore.getModel(this)}).")
            .setView(input)
            .setPositiveButton("حفظ", null)
            .setNeutralButton("فتح الإعدادات") { _, _ ->
                startActivity(Intent(this, SettingsActivity::class.java))
            }
            .setNegativeButton("إلغاء", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val apiKey = input.text.toString().trim()
                if (apiKey.isBlank()) {
                    input.error = "أدخل مفتاح OpenRouter"
                    return@setOnClickListener
                }
                OpenRouterKeyStore.save(this, apiKey)
                dialog.dismiss()
                Toast.makeText(this, "تم حفظ مفتاح OpenRouter على هذا الجهاز", Toast.LENGTH_SHORT).show()
                afterSave?.invoke()
            }
        }
        dialog.show()
    }

    private fun promptGenerateFolderVisionTags(folder: PixivFolderRecord) {
        if (!OpenRouterVisionAnalyzer.isConfigured(this)) {
            AlertDialog.Builder(this)
                .setTitle("مفتاح OpenRouter غير مضاف")
                .setMessage("لتوليد وسوم AI بصريًا لهذا المجلد، أضف مفتاح OpenRouter API المجاني أو افتح الإعدادات لاختيار النموذج.")
                .setPositiveButton("إدخال المفتاح الآن") { _, _ ->
                    configureOpenRouterKeyDialog { promptGenerateFolderVisionTags(folder) }
                }
                .setNeutralButton("فتح الإعدادات") { _, _ ->
                    startActivity(Intent(this, SettingsActivity::class.java))
                }
                .setNegativeButton("إلغاء", null)
                .show()
            return
        }

        val folderUris = localUris.take(12)
        val items = if (folderUris.isNotEmpty()) {
            arrayOf(
                "تحليل صور المجلد واستبدال الوسوم (${folderUris.size} صورة)",
                "تحليل صور المجلد ودمج الوسوم الجديدة",
                "اختيار صور من الجهاز وتوليد وسوم (استبدال)",
                "اختيار صور من الجهاز ودمج الوسوم"
            )
        } else {
            arrayOf(
                "اختيار صور من الجهاز وتوليد وسوم (استبدال)",
                "اختيار صور من الجهاز ودمج الوسوم"
            )
        }

        AlertDialog.Builder(this)
            .setTitle("وسوم AI — ${folder.title}")
            .setItems(items) { _, which ->
                if (folderUris.isNotEmpty()) {
                    when (which) {
                        0 -> runFolderOpenRouterVisionTagging(folder, folderUris, true)
                        1 -> runFolderOpenRouterVisionTagging(folder, folderUris, false)
                        2 -> {
                            pendingVisionTargetFolder = folder
                            pendingVisionReplaceMode = true
                            visionImagePicker.launch(arrayOf("image/*"))
                        }
                        else -> {
                            pendingVisionTargetFolder = folder
                            pendingVisionReplaceMode = false
                            visionImagePicker.launch(arrayOf("image/*"))
                        }
                    }
                } else {
                    pendingVisionTargetFolder = folder
                    pendingVisionReplaceMode = (which == 0)
                    visionImagePicker.launch(arrayOf("image/*"))
                }
            }
            .setNeutralButton("إعداد OpenRouter") { _, _ ->
                configureOpenRouterKeyDialog()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun runFolderOpenRouterVisionTagging(
        folder: PixivFolderRecord,
        uris: List<Uri>,
        replaceMode: Boolean
    ) {
        if (uris.isEmpty()) return
        btnGenerateFolderAiTags.isEnabled = false
        val activeModel = OpenRouterKeyStore.getModel(this)
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("تحليل الصور عبر OpenRouter AI")
            .setMessage("جارٍ التحضير لتحليل ${uris.size} صورة باستخدام $activeModel...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        uploadWorker.execute {
            val result = OpenRouterVisionAnalyzer.analyzeUris(
                context = this,
                imageUris = uris,
                sourceTitle = folder.title,
                pixivTags = folder.tags
            ) { finished, total ->
                runOnUiThread {
                    if (progressDialog.isShowing) {
                        progressDialog.setMessage("جارٍ تحليل الصورة $finished من $total عبر $activeModel...")
                    }
                }
            }

            val cleanGenerated = PixivFoldersStore.extractEnglishOnlyTags(result.tags, 28)
                .ifEmpty { result.tags.map { it.trim().removePrefix("#") }.filter { it.isNotBlank() }.distinct().take(28) }

            val mergedTags = if (replaceMode) {
                cleanGenerated
            } else {
                (folder.tags + cleanGenerated)
                    .map { it.trim().removePrefix("#") }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .take(40)
            }

            if (cleanGenerated.isNotEmpty()) {
                PixivFoldersStore.updateTags(this, folder.id, mergedTags)
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (progressDialog.isShowing) progressDialog.dismiss()
                btnGenerateFolderAiTags.isEnabled = true
                if (cleanGenerated.isNotEmpty()) {
                    refreshList()
                    showFolderVisionTagsResult(folder.title, result, cleanGenerated, mergedTags, replaceMode)
                } else {
                    val err = result.errorMessage?.ifBlank { null } ?: "تعذر استخراج وسوم بصرية من الصور."
                    AlertDialog.Builder(this)
                        .setTitle("تعذر توليد وسوم AI")
                        .setMessage(err)
                        .setPositiveButton("حسنًا", null)
                        .show()
                }
            }
        }
    }

    private fun showFolderVisionTagsResult(
        folderTitle: String,
        result: OpenRouterTagResult,
        generatedTags: List<String>,
        savedTags: List<String>,
        replaceMode: Boolean
    ) {
        val modelText = result.modelUsed.ifBlank { OpenRouterKeyStore.getModel(this) }
        val modeLabel = if (replaceMode) "استبدال وسوم المجلد" else "دمج مع الوسوم الحالية"
        val message = buildString {
            append("تم تحليل ${result.analyzedImages} صورة بنجاح ($modeLabel).\n")
            append("النموذج: $modelText\n")
            if (!result.errorMessage.isNullOrBlank()) {
                append("ملاحظة: ${result.errorMessage}\n")
            }
            append("\nالوسوم المولّدة (${generatedTags.size}):\n")
            append(generatedTags.joinToString("  ") { "#$it" })
            append("\n\nإجمالي وسوم المجلد المحفوظة (${savedTags.size}):\n")
            append(savedTags.joinToString("  ") { "#$it" })
        }
        AlertDialog.Builder(this)
            .setTitle("نتيجة وسوم AI — $folderTitle")
            .setMessage(message)
            .setPositiveButton("نسخ الوسوم") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Ofoq Folder AI Tags", savedTags.joinToString(" ") { "#$it" }))
                Toast.makeText(this, "تم نسخ ${savedTags.size} وسم", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun exportSelectedFolderZip(folder: PixivFolderRecord) {
        val targetUris = localUris.toList()
        if (targetUris.isEmpty()) {
            Toast.makeText(this, "لا توجد صور محلية داخل هذا المجلد لتصديرها", Toast.LENGTH_SHORT).show()
            return
        }
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("تصدير ZIP للمجلد")
            .setMessage("جارٍ ضغط ${targetUris.size} صورة مع ملف الوسوم...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        uploadWorker.execute {
            val result = ImageNetworkHelper.saveLocalFolderZipToDownloads(
                context = this,
                uris = targetUris,
                folderTitle = folder.title,
                safeDirName = folder.safeDirName,
                tags = folder.tags,
                sourceUrl = folder.sourceUrl
            )
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (progressDialog.isShowing) progressDialog.dismiss()
                if (result != null) {
                    val zipName = result.first
                    val zipUri = result.second
                    val builder = AlertDialog.Builder(this)
                        .setTitle("تم إنشاء الأرشيف بنجاح")
                        .setMessage("تم حفظ ${zipName} داخل مجلد Downloads/OfoqImages/${folder.safeDirName} مع ملف الوسوم النصي.")
                        .setPositiveButton("حسنًا", null)
                    if (zipUri != null) {
                        builder.setNeutralButton("مشاركة ZIP") { _, _ ->
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/zip"
                                putExtra(Intent.EXTRA_STREAM, zipUri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            startActivity(Intent.createChooser(shareIntent, "مشاركة أرشيف المجلد"))
                        }
                    }
                    builder.show()
                } else {
                    Toast.makeText(this, "تعذر إنشاء أرشيف ZIP للمجلد", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun promptEditFolderTags(folder: PixivFolderRecord) {
        val et = EditText(this).apply {
            hint = "اكتب الوسوم مفصولة بمسافة أو فاصلة..."
            setText(folder.tags.joinToString(" ") { "#$it" })
            setSelection(text.length)
            minLines = 3
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle("تعديل وسوم — ${folder.title}")
            .setView(et)
            .setPositiveButton("حفظ") { _, _ ->
                val raw = et.text.toString()
                val parsed = raw.split(Regex("[\\s,،]+"))
                    .map { it.trim().removePrefix("#") }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .take(40)
                PixivFoldersStore.updateTags(this, folder.id, parsed)
                refreshList()
                Toast.makeText(this, "تم تحديث ${parsed.size} وسم للمجلد", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .create()
        dlg.setOnShowListener {
            et.requestFocus()
            et.postDelayed({
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT)
            }, 120L)
        }
        dlg.show()
    }

    private fun showFolderMoreActionsDialog(folder: PixivFolderRecord) {
        val items = mutableListOf(
            "إدارة ألبومات ImgBB وتصدير الروابط",
            "تعديل وسوم المجلد",
            "تعديل عنوان المجلد",
            "حذف المجلد من القائمة (مع بقاء الصور)"
        )
        if (folder.sourceUrl.isNotBlank()) {
            items.add(0, "فتح رابط المصدر في المتصفح")
        }
        AlertDialog.Builder(this)
            .setTitle(folder.title)
            .setItems(items.toTypedArray()) { _, which ->
                val offset = if (folder.sourceUrl.isNotBlank()) 1 else 0
                if (folder.sourceUrl.isNotBlank() && which == 0) {
                    startActivity(Intent(this, BrowserActivity::class.java).apply {
                        putExtra(BrowserActivity.EXTRA_INITIAL_URL, folder.sourceUrl)
                    })
                    return@setItems
                }
                when (which - offset) {
                    0 -> showImgbbAlbumsManagerDialog()
                    1 -> promptEditFolderTags(folder)
                    2 -> promptRenameFolder(folder)
                    3 -> confirmDeleteFolder(folder)
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun confirmDeleteFolder(folder: PixivFolderRecord) {
        AlertDialog.Builder(this)
            .setTitle("حذف المجلد")
            .setMessage("هل تريد إزالة مجلد «${folder.title}» من القائمة؟ ستبقى الصور المحفوظة على جهازك كما هي.")
            .setPositiveButton("حذف") { _, _ ->
                PixivFoldersStore.delete(this, folder.id)
                if (selectedFolderId == folder.id) selectedFolderId = null
                refreshList()
                Toast.makeText(this, "تم حذف المجلد من القائمة", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showImgbbAlbumsManagerDialog() {
        val albums = ImgbbAlbumsStore.getAlbums(this)
        val rows = mutableListOf("+ إنشاء ألبوم ImgBB جديد")
        albums.forEach { alb ->
            val count = ImgbbAlbumsStore.getItems(this, alb.id).size
            rows.add("${alb.title} ($count صورة)")
        }
        AlertDialog.Builder(this)
            .setTitle("ألبومات ImgBB (${albums.size})")
            .setItems(rows.toTypedArray()) { _, which ->
                if (which == 0) {
                    promptCreateImgbbAlbumDialog { showImgbbAlbumsManagerDialog() }
                } else {
                    showImgbbAlbumActionsDialog(albums[which - 1])
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun promptCreateImgbbAlbumDialog(onCreated: () -> Unit) {
        val density = resources.displayMetrics.density
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * density).toInt(), (10 * density).toInt(), (16 * density).toInt(), (6 * density).toInt())
        }
        val etTitle = EditText(this).apply { hint = "عنوان الألبوم" }
        val etDesc = EditText(this).apply { hint = "وصف أو وسوم إنجليزية (اختياري)" }
        box.addView(etTitle)
        box.addView(etDesc)
        AlertDialog.Builder(this)
            .setTitle("إنشاء ألبوم ImgBB جديد")
            .setView(box)
            .setPositiveButton("إنشاء") { _, _ ->
                val title = etTitle.text.toString().trim()
                if (title.isEmpty()) {
                    Toast.makeText(this, "أدخل عنوان الألبوم", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                ImgbbAlbumsStore.createAlbum(this, title, etDesc.text.toString().trim(), "public")
                Toast.makeText(this, "تم إنشاء الألبوم «$title»", Toast.LENGTH_SHORT).show()
                onCreated()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showImgbbAlbumActionsDialog(album: ImgbbAlbumRecord) {
        val items = ImgbbAlbumsStore.getItems(this, album.id)
        val actions = arrayOf(
            "تعديل عنوان الألبوم",
            "تعديل عناوين الصور (${items.size})",
            "تصدير ونسخ روابط الألبوم",
            "فتح ImgBB في المتصفح",
            "حذف الألبوم"
        )
        AlertDialog.Builder(this)
            .setTitle(album.title)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> {
                        val etRename = EditText(this).apply { setText(album.title) }
                        AlertDialog.Builder(this)
                            .setTitle("تعديل عنوان الألبوم")
                            .setView(etRename)
                            .setPositiveButton("حفظ") { _, _ ->
                                if (ImgbbAlbumsStore.renameAlbum(this, album.id, etRename.text.toString())) {
                                    Toast.makeText(this, "تم تعديل عنوان الألبوم", Toast.LENGTH_SHORT).show()
                                }
                                showImgbbAlbumsManagerDialog()
                            }
                            .setNegativeButton("إلغاء", null)
                            .show()
                    }
                    1 -> {
                        if (items.isEmpty()) {
                            Toast.makeText(this, "لا توجد صور داخل هذا الألبوم بعد", Toast.LENGTH_SHORT).show()
                        } else {
                            val labels = items.map { it.title }.toTypedArray()
                            AlertDialog.Builder(this)
                                .setTitle("اختر صورة لتعديل عنوانها")
                                .setItems(labels) { _, idx ->
                                    val chosen = items[idx]
                                    val etImgTitle = EditText(this).apply { setText(chosen.title) }
                                    AlertDialog.Builder(this)
                                        .setTitle("تعديل عنوان الصورة")
                                        .setView(etImgTitle)
                                        .setPositiveButton("حفظ") { _, _ ->
                                            if (ImgbbAlbumsStore.renameItemTitle(this, chosen.id, etImgTitle.text.toString())) {
                                                Toast.makeText(this, "تم تعديل عنوان الصورة", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                        .setNegativeButton("إلغاء", null)
                                        .show()
                                }
                                .setNegativeButton("رجوع", null)
                                .show()
                        }
                    }
                    2 -> showExportAlbumLinksDialog(album, items)
                    3 -> {
                        val destUrl = album.albumUrl.ifBlank { "https://imgbb.com/" }
                        startActivity(Intent(this, BrowserActivity::class.java).apply {
                            putExtra(BrowserActivity.EXTRA_INITIAL_URL, destUrl)
                        })
                    }
                    4 -> {
                        ImgbbAlbumsStore.deleteAlbum(this, album.id)
                        Toast.makeText(this, "تم حذف الألبوم مع الإبقاء على الصور", Toast.LENGTH_SHORT).show()
                        showImgbbAlbumsManagerDialog()
                    }
                }
            }
            .setNegativeButton("رجوع", null)
            .show()
    }

    private fun showExportAlbumLinksDialog(album: ImgbbAlbumRecord, items: List<ImgbbItemRecord>) {
        if (items.isEmpty()) {
            Toast.makeText(this, "لا توجد روابط لنسخها في هذا الألبوم", Toast.LENGTH_SHORT).show()
            return
        }
        val formats = arrayOf(
            "روابط مباشرة (Direct)" to "direct",
            "كود HTML (<img ... />)" to "html",
            "BBCode ([img]...[/img])" to "bbcode",
            "Markdown (![title](url))" to "markdown",
            "صفحات العرض / المصدر" to "viewer"
        )
        AlertDialog.Builder(this)
            .setTitle("تصدير روابط «${album.title}» (${items.size})")
            .setItems(formats.map { it.first }.toTypedArray()) { _, which ->
                val fmt = formats[which].second
                val formatted = ImgbbAlbumsStore.formatAlbumLinks(album.title, items, fmt)
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(album.title, formatted))
                Toast.makeText(this, "تم نسخ ${items.size} رابط بصيغة ${formats[which].first}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("رجوع", null)
            .show()
    }

    private fun uploadActiveViewBatchToImgBB() {
        if (localUris.isEmpty()) {
            Toast.makeText(this, "لا توجد صور معروضة حالياً لرفعها", Toast.LENGTH_SHORT).show()
            return
        }
        val active = folders.firstOrNull { it.id == selectedFolderId }
        val albumTitle = active?.let { ImgbbAlbumsStore.formatShortAlbumTitle(it.title) } ?: "OfoqImages"
        val albumDesc = active?.let { ImgbbAlbumsStore.filterEnglishTagsCsv(it.tags, albumTitle, 18) } ?: ""
        val sourceUrl = active?.sourceUrl.orEmpty()
        uploadBatchUrisToImgBB(localUris.toList(), albumTitle, albumDesc, sourceUrl)
    }

    private fun uploadBatchUrisToImgBB(
        uris: List<Uri>,
        albumTitle: String,
        albumDesc: String,
        sourceUrl: String
    ) {
        if (uris.isEmpty()) return
        if (!ImgBBUploader.isConfigured(this)) {
            configureImgBBKey { uploadBatchUrisToImgBB(uris, albumTitle, albumDesc, sourceUrl) }
            return
        }
        btnUploadImgBB.isEnabled = false
        btnUploadFolderImgbb.isEnabled = false
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("رفع جماعي إلى ImgBB")
            .setMessage("جارٍ التحضير لرفع ${uris.size} صورة...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        val targetAlbum = ImgbbAlbumsStore.findOrCreateAlbum(
            this,
            albumTitle,
            albumDesc,
            "public",
            "",
            sourceUrl
        )
        uploadWorker.execute {
            val uploadedLinks = mutableListOf<String>()
            val failedMessages = mutableListOf<String>()
            uris.forEachIndexed { idx, uri ->
                val step = idx + 1
                runOnUiThread {
                    if (progressDialog.isShowing) {
                        progressDialog.setMessage("جارٍ رفع الصورة $step من ${uris.size} عبر ImgBB API...")
                    }
                }
                val res = ImgBBUploader.uploadUri(this, uri)
                if (res.success) {
                    val mainLink = res.directUrl.ifBlank { res.displayUrl }
                    if (mainLink.isNotBlank()) {
                        uploadedLinks.add(mainLink)
                        ImgbbAlbumsStore.addItem(
                            this,
                            title = res.fileName.substringBeforeLast('.').ifBlank { "${albumTitle}_$step" },
                            imageUrl = mainLink,
                            albumId = targetAlbum?.id.orEmpty(),
                            sourceUrl = sourceUrl.ifBlank { mainLink }
                        )
                    }
                } else {
                    failedMessages.add("صورة $step: ${res.errorMessage.ifBlank { "فشل الرفع" }}")
                }
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    if (progressDialog.isShowing) progressDialog.dismiss()
                    btnUploadImgBB.isEnabled = true
                    btnUploadFolderImgbb.isEnabled = true
                    showBatchUploadResult(albumTitle, uris.size, uploadedLinks, failedMessages)
                }
            }
        }
    }

    private fun showBatchUploadResult(
        albumTitle: String,
        totalCount: Int,
        uploadedLinks: List<String>,
        failedMessages: List<String>
    ) {
        if (uploadedLinks.isNotEmpty()) {
            val allText = uploadedLinks.joinToString("\n")
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("ImgBB Batch URLs", allText))
        }
        val summary = buildString {
            append("تم رفع ${uploadedLinks.size} من أصل $totalCount صورة في «$albumTitle».")
            if (uploadedLinks.isNotEmpty()) {
                append("\n\nتم نسخ الروابط المباشرة إلى الحافظة:\n")
                append(uploadedLinks.take(5).joinToString("\n"))
                if (uploadedLinks.size > 5) append("\n... (+${uploadedLinks.size - 5} رابط)")
            }
            if (failedMessages.isNotEmpty()) {
                append("\n\nملاحظات الفشل:\n")
                append(failedMessages.take(4).joinToString("\n"))
            }
        }
        val builder = AlertDialog.Builder(this)
            .setTitle(if (uploadedLinks.isNotEmpty()) "نتيجة الرفع إلى ImgBB" else "تعذر رفع الصور")
            .setMessage(summary)
            .setPositiveButton("حسنًا", null)
        if (uploadedLinks.isNotEmpty()) {
            val allText = uploadedLinks.joinToString("\n")
            builder.setNeutralButton("مشاركة الروابط") { _, _ ->
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, allText)
                }
                startActivity(Intent.createChooser(shareIntent, "مشاركة روابط ImgBB"))
            }
        }
        builder.show()
    }

    private fun uploadToImgBB(uri: Uri) {
        if (!ImgBBUploader.isConfigured(this)) {
            configureImgBBKey { uploadToImgBB(uri) }
            return
        }
        btnUploadImgBB.isEnabled = false
        btnUploadFolderImgbb.isEnabled = false
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("رفع إلى ImgBB")
            .setMessage("جارٍ رفع الصورة...")
            .setCancelable(false)
            .create()
        progressDialog.show()
        val active = folders.firstOrNull { it.id == selectedFolderId }
        val targetAlbum = active?.let {
            val shortTitle = ImgbbAlbumsStore.formatShortAlbumTitle(it.title)
            val tagsDesc = ImgbbAlbumsStore.filterEnglishTagsCsv(it.tags, shortTitle, 18)
            ImgbbAlbumsStore.findOrCreateAlbum(this, shortTitle, tagsDesc, "public", "", it.sourceUrl)
        }
        uploadWorker.execute {
            val uploadResult = ImgBBUploader.uploadUri(this, uri)
            if (uploadResult.success) {
                val mainLink = uploadResult.directUrl.ifBlank { uploadResult.displayUrl }
                if (mainLink.isNotBlank()) {
                    ImgbbAlbumsStore.addItem(
                        this,
                        title = uploadResult.fileName.substringBeforeLast('.').ifBlank { "صورة" },
                        imageUrl = mainLink,
                        albumId = targetAlbum?.id.orEmpty(),
                        sourceUrl = active?.sourceUrl.orEmpty().ifBlank { mainLink }
                    )
                }
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    if (progressDialog.isShowing) progressDialog.dismiss()
                    btnUploadImgBB.isEnabled = true
                    btnUploadFolderImgbb.isEnabled = true
                    if (uploadResult.success) {
                        showUploadResult(uploadResult)
                    } else {
                        val message = uploadResult.errorMessage.take(500).ifBlank {
                            "تحقق من اتصال الإنترنت ومفتاح ImgBB."
                        }
                        AlertDialog.Builder(this)
                            .setTitle("تعذر رفع الصورة")
                            .setMessage(message)
                            .setPositiveButton("حسنًا", null)
                            .show()
                    }
                }
            }
        }
    }

    private fun showUploadResult(result: ImgBBUploader.UploadResult) {
        val mainLink = result.directUrl.ifBlank { result.displayUrl }
        AlertDialog.Builder(this)
            .setTitle("تم رفع الصورة")
            .setMessage("الرابط المباشر:\n$mainLink\n\nصفحة العرض:\n${result.viewerUrl}")
            .setPositiveButton("نسخ الرابط") { _, _ ->
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("ImgBB image URL", mainLink))
                Toast.makeText(this, "تم نسخ رابط الصورة", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("مشاركة") { _, _ ->
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, mainLink)
                }
                startActivity(Intent.createChooser(shareIntent, "مشاركة رابط الصورة"))
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun refreshList() {
        folders = PixivFoldersStore.getAll(this)
        if (selectedFolderId != null && folders.none { it.id == selectedFolderId }) {
            selectedFolderId = null
        }
        applyFiltersAndRender()
    }

    private fun applyFiltersAndRender() {
        val q = searchQuery.removePrefix("#").lowercase()
        val tagFilter = selectedTagFilter.removePrefix("#").lowercase()
        val authorFilter = selectedAuthorFilter.lowercase()
        filteredFolders = folders.filter { f ->
            val tagOk = tagFilter.isEmpty() || f.tags.any { it.lowercase() == tagFilter }
            val authorOk = authorFilter.isEmpty() || f.author.lowercase() == authorFilter
            val queryOk = q.isEmpty() ||
                f.title.lowercase().contains(q) ||
                f.author.lowercase().contains(q) ||
                f.tags.any { it.lowercase().contains(q) }
            tagOk && authorOk && queryOk
        }
        if (selectedFolderId != null && filteredFolders.none { it.id == selectedFolderId }) {
            selectedFolderId = filteredFolders.firstOrNull()?.id
        }
        renderFilterChips()
        renderFolderChips()
        renderSelectedFolderTags()
        loadSavedImages()
        adapter.notifyDataSetChanged()
        if (localUris.isEmpty()) {
            tvEmpty.visibility = View.VISIBLE
            rv.visibility = View.GONE
        } else {
            tvEmpty.visibility = View.GONE
            rv.visibility = View.VISIBLE
        }
    }

    private fun renderFilterChips() {
        llFilesFilterChips.removeAllViews()
        val density = resources.displayMetrics.density
        fun makeFilterChip(label: String, active: Boolean, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = label
                textSize = 11f
                setTextColor(if (active) Color.WHITE else Color.parseColor("#93C5FD"))
                setBackgroundResource(if (active) R.drawable.bg_active_chip else R.drawable.bg_dark_chip)
                setPadding((10 * density).toInt(), (5 * density).toInt(), (10 * density).toInt(), (5 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (6 * density).toInt() }
                setOnClickListener { onClick() }
            }
        }
        val authors = folders.map { it.author.trim() }.filter { it.isNotEmpty() }.distinct().take(12)
        val tags = folders.flatMap { it.tags }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(20)
        if (selectedTagFilter.isNotEmpty() || selectedAuthorFilter.isNotEmpty() || searchQuery.isNotEmpty()) {
            llFilesFilterChips.addView(makeFilterChip("مسح الفلتر ✕", true) {
                selectedTagFilter = ""
                selectedAuthorFilter = ""
                searchQuery = ""
                etFilesSearch.setText("")
                applyFiltersAndRender()
            })
        }
        for (author in authors) {
            val active = selectedAuthorFilter.equals(author, ignoreCase = true)
            llFilesFilterChips.addView(makeFilterChip("المؤلف: $author", active) {
                selectedAuthorFilter = if (active) "" else author
                applyFiltersAndRender()
            })
        }
        for (tag in tags) {
            val active = selectedTagFilter.equals(tag, ignoreCase = true)
            llFilesFilterChips.addView(makeFilterChip("#$tag", active) {
                selectedTagFilter = if (active) "" else tag
                applyFiltersAndRender()
            })
        }
    }

    private fun renderFolderChips() {
        llFoldersBar.removeAllViews()
        val density = resources.displayMetrics.density
        fun makeChip(label: String, active: Boolean, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = label
                textSize = 12f
                setTextColor(if (active) Color.WHITE else Color.parseColor("#D4D4D8"))
                setBackgroundResource(if (active) R.drawable.bg_active_chip else R.drawable.bg_dark_chip)
                setPadding((12 * density).toInt(), (7 * density).toInt(), (12 * density).toInt(), (7 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (6 * density).toInt() }
                setOnClickListener { onClick() }
            }
        }
        llFoldersBar.addView(makeChip("الكل (${filteredFolders.size})", selectedFolderId == null) {
            selectedFolderId = null
            applyFiltersAndRender()
        })
        for (folder in filteredFolders) {
            llFoldersBar.addView(makeChip("${folder.title} (${folder.imageCount})", selectedFolderId == folder.id) {
                selectedFolderId = folder.id
                applyFiltersAndRender()
            })
        }
    }

    private fun renderSelectedFolderTags() {
        val active = filteredFolders.firstOrNull { it.id == selectedFolderId }
            ?: folders.firstOrNull { it.id == selectedFolderId }
        if (active == null) {
            llFolderTagsPanel.visibility = View.GONE
            return
        }
        llFolderTagsPanel.visibility = View.VISIBLE
        tvFolderTitleHeader.text = active.title
        if (active.author.isNotBlank()) {
            tvFolderAuthorHeader.visibility = View.VISIBLE
            tvFolderAuthorHeader.text = "المؤلف: ${active.author}"
        } else {
            tvFolderAuthorHeader.visibility = View.GONE
        }
        tvFolderTags.text = if (active.tags.isNotEmpty()) {
            active.tags.joinToString("  ") { "#$it" }
        } else {
            "لا توجد وسوم محفوظة بعد"
        }
    }

    private fun promptCreateManualFolder() {
        val density = resources.displayMetrics.density
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * density).toInt(), (12 * density).toInt(), (16 * density).toInt(), (8 * density).toInt())
        }
        val etTitle = EditText(this).apply { hint = "عنوان المجلد الجديد" }
        val etAuthor = EditText(this).apply { hint = "اسم المؤلف (اختياري)" }
        val etTags = EditText(this).apply { hint = "الوسوم (اختياري، مفصولة بمسافة أو فاصلة)" }
        box.addView(etTitle)
        box.addView(etAuthor)
        box.addView(etTags)
        val dlg = AlertDialog.Builder(this)
            .setTitle("إنشاء مجلد جديد")
            .setView(box)
            .setPositiveButton("إنشاء") { _, _ ->
                val title = etTitle.text.toString().trim()
                if (title.isNotEmpty()) {
                    val author = etAuthor.text.toString().trim()
                    val tags = etTags.text.toString().split(Regex("[,\\s،]+")).filter { it.isNotBlank() }
                    val rec = PixivFoldersStore.saveOrUpdate(this, title, tags, "", 0, author)
                    selectedFolderId = rec.id
                    refreshList()
                }
            }
            .setNegativeButton("إلغاء", null)
            .create()
        dlg.setOnShowListener {
            etTitle.requestFocus()
            etTitle.postDelayed({
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(etTitle, InputMethodManager.SHOW_IMPLICIT)
            }, 120L)
        }
        dlg.show()
    }

    private fun promptRenameFolder(folder: PixivFolderRecord) {
        val et = EditText(this).apply {
            setText(folder.title)
            setSelection(folder.title.length)
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle("تعديل عنوان المجلد")
            .setView(et)
            .setPositiveButton("حفظ") { _, _ ->
                val next = et.text.toString().trim()
                if (next.isNotEmpty()) {
                    PixivFoldersStore.rename(this, folder.id, next)
                    refreshList()
                }
            }
            .setNegativeButton("إلغاء", null)
            .create()
        dlg.setOnShowListener {
            et.requestFocus()
            et.postDelayed({
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT)
            }, 120L)
        }
        dlg.show()
    }

    private fun loadSavedImages() {
        localUris.clear()
        val activeFolder = folders.firstOrNull { it.id == selectedFolderId }
        val folderFilter = if (activeFolder != null) {
            "%OfoqImages/${activeFolder.safeDirName}%"
        } else {
            "%OfoqImages%"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projection = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME)
            val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
            val args = arrayOf(folderFilter)
            try {
                contentResolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    args,
                    "${MediaStore.Downloads.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameCol) ?: ""
                        if (!name.endsWith(".zip", true) && !name.endsWith(".txt", true)) {
                            val id = cursor.getLong(idCol)
                            localUris.add(Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id.toString()))
                        }
                    }
                }
            } catch (_: Exception) {
            }
        } else {
            val subPath = if (activeFolder != null) "OfoqImages/${activeFolder.safeDirName}" else "OfoqImages"
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                subPath
            )
            dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".zip", true) && !it.name.endsWith(".txt", true) }
                ?.sortedByDescending { it.lastModified() }
                ?.forEach { file ->
                    val contentUri = try {
                        FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
                    } catch (_: Exception) {
                        Uri.fromFile(file)
                    }
                    localUris.add(contentUri)
                }
        }
    }

    private inner class FilesAdapter : RecyclerView.Adapter<FileViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FileViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_gallery_image, parent, false)
            return FileViewHolder(v)
        }

        override fun getItemCount(): Int = localUris.size

        override fun onBindViewHolder(holder: FileViewHolder, position: Int) {
            holder.btnCheck.visibility = View.GONE
            holder.tvDim.visibility = View.GONE
            holder.btnExpand?.visibility = View.GONE
            holder.tvTypeSize?.visibility = View.GONE
            holder.tvOrderNo?.visibility = View.GONE
            holder.viewSelectedBorder?.visibility = View.GONE
            val uri = localUris[position]
            try {
                contentResolver.openInputStream(uri)?.use { stream ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    holder.ivThumb.setImageBitmap(BitmapFactory.decodeStream(stream, null, opts))
                }
            } catch (_: Exception) {
            }

            holder.itemView.setOnClickListener {
                val options = arrayOf("عرض الصورة", "مشاركة عبر التطبيقات", "رفع مباشر إلى ImgBB", "فتح ImgBB في المتصفح")
                AlertDialog.Builder(this@FilesActivity)
                    .setItems(options) { _, which ->
                        when (which) {
                            0 -> {
                                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, "image/*")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                startActivity(Intent.createChooser(viewIntent, "عرض الصورة"))
                            }
                            1 -> {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/*"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                startActivity(Intent.createChooser(shareIntent, "مشاركة الصورة"))
                            }
                            2 -> uploadToImgBB(uri)
                            3 -> {
                                val browser = Intent(this@FilesActivity, BrowserActivity::class.java).apply {
                                    putExtra(BrowserActivity.EXTRA_INITIAL_URL, "https://imgbb.com/")
                                }
                                startActivity(browser)
                            }
                        }
                    }
                    .show()
            }
        }
    }

    private class FileViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivThumb: ImageView = view.findViewById(R.id.ivThumb)
        val tvDim: TextView = view.findViewById(R.id.tvDimensions)
        val btnCheck: ImageButton = view.findViewById(R.id.btnCheckOverlay)
        val btnExpand: ImageButton? = view.findViewById(R.id.btnExpandOverlay)
        val tvTypeSize: TextView? = view.findViewById(R.id.tvTypeSize)
        val tvOrderNo: TextView? = view.findViewById(R.id.tvOrderNo)
        val viewSelectedBorder: View? = view.findViewById(R.id.viewSelectedBorder)
    }
}
