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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_files)

        selectedFolderId = intent.getStringExtra(EXTRA_SELECT_FOLDER_ID)

        findViewById<ImageButton>(R.id.btnFilesBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnImgBBSettings).setOnClickListener { configureImgBBKey() }
        btnUploadImgBB = findViewById(R.id.btnUploadImgBB)
        btnUploadImgBB.setOnClickListener {
            if (!ImgBBUploader.isConfigured(this)) {
                configureImgBBKey { imagePicker.launch(arrayOf("image/*")) }
            } else {
                imagePicker.launch(arrayOf("image/*"))
            }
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

    private fun uploadToImgBB(uri: Uri) {
        if (!ImgBBUploader.isConfigured(this)) {
            configureImgBBKey { uploadToImgBB(uri) }
            return
        }
        btnUploadImgBB.isEnabled = false
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("رفع إلى ImgBB")
            .setMessage("جارٍ رفع الصورة...")
            .setCancelable(false)
            .create()
        progressDialog.show()
        uploadWorker.execute {
            val uploadResult = ImgBBUploader.uploadUri(this, uri)
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    if (progressDialog.isShowing) progressDialog.dismiss()
                    btnUploadImgBB.isEnabled = true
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
