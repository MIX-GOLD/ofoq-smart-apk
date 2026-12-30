package com.ofoq.imagedownloader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class HistoryActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"
    }

    private data class HistoryDisplayItem(
        val kind: String,
        val title: String,
        val url: String,
        val openTargetUrl: String,
        val meta: String,
        val rawVisitedAt: String = "",
        val rawImageUrl: String = "",
        val rawTimestamp: String = ""
    )

    private var activeTab = "visits"
    private val visits = mutableListOf<BrowsingVisitEntry>()
    private val downloads = mutableListOf<DownloadRecord>()
    private val bookmarks = mutableListOf<BookmarkEntry>()
    private val recentClosed = mutableListOf<RecentClosedTabEntry>()
    private val visibleItems = mutableListOf<HistoryDisplayItem>()

    private lateinit var adapter: HistoryAdapter
    private lateinit var tvEmpty: TextView
    private lateinit var etSearch: EditText
    private lateinit var btnTabVisits: Button
    private lateinit var btnTabDownloads: Button
    private lateinit var btnTabBookmarks: Button
    private lateinit var btnTabRecent: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        activeTab = intent.getStringExtra(EXTRA_INITIAL_TAB)
            ?.takeIf { it in listOf("visits", "downloads", "bookmarks", "recent") }
            ?: "visits"

        findViewById<ImageButton>(R.id.btnHistoryBack).setOnClickListener { finish() }
        tvEmpty = findViewById(R.id.tvHistoryEmpty)
        etSearch = findViewById(R.id.etHistorySearch)
        btnTabVisits = findViewById(R.id.btnHistoryTabVisits)
        btnTabDownloads = findViewById(R.id.btnHistoryTabDownloads)
        btnTabBookmarks = findViewById(R.id.btnHistoryTabBookmarks)
        btnTabRecent = findViewById(R.id.btnHistoryTabRecent)

        reloadAllStores()

        val rv = findViewById<RecyclerView>(R.id.rvHistory)
        rv.layoutManager = LinearLayoutManager(this)
        adapter = HistoryAdapter()
        rv.adapter = adapter

        btnTabVisits.setOnClickListener {
            activeTab = "visits"
            refreshTabUi()
        }
        btnTabDownloads.setOnClickListener {
            activeTab = "downloads"
            refreshTabUi()
        }
        btnTabBookmarks.setOnClickListener {
            activeTab = "bookmarks"
            refreshTabUi()
        }
        btnTabRecent.setOnClickListener {
            activeTab = "recent"
            refreshTabUi()
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                rebuildVisibleItems()
            }
        })

        findViewById<ImageButton>(R.id.btnClearHistory).setOnClickListener {
            val isEmpty = when (activeTab) {
                "downloads" -> downloads.isEmpty()
                "bookmarks" -> bookmarks.isEmpty()
                "recent" -> recentClosed.isEmpty()
                else -> visits.isEmpty()
            }
            if (isEmpty) return@setOnClickListener
            val msg = when (activeTab) {
                "downloads" -> "هل تريد مسح سجل التنزيلات بالكامل؟"
                "bookmarks" -> "هل تريد مسح كل الإشارات المرجعية؟"
                "recent" -> "هل تريد مسح قائمة التبويبات المغلقة؟"
                else -> "هل تريد مسح سجل الزيارات بالكامل؟"
            }
            AlertDialog.Builder(this)
                .setTitle("مسح السجل")
                .setMessage(msg)
                .setPositiveButton("مسح") { _, _ ->
                    when (activeTab) {
                        "downloads" -> {
                            DownloadHistoryStore.clear(this)
                            downloads.clear()
                        }
                        "bookmarks" -> {
                            BookmarksStore.clear(this)
                            bookmarks.clear()
                        }
                        "recent" -> {
                            RecentClosedStore.clear(this)
                            recentClosed.clear()
                        }
                        else -> {
                            BrowsingHistoryStore.clear(this)
                            visits.clear()
                        }
                    }
                    refreshTabUi()
                }
                .setNegativeButton("إلغاء", null)
                .show()
        }

        refreshTabUi()
    }

    override fun onResume() {
        super.onResume()
        reloadAllStores()
        refreshTabUi()
    }

    private fun reloadAllStores() {
        visits.clear()
        visits.addAll(BrowsingHistoryStore.getAll(this))
        downloads.clear()
        downloads.addAll(DownloadHistoryStore.getAll(this))
        bookmarks.clear()
        bookmarks.addAll(BookmarksStore.getAll(this))
        recentClosed.clear()
        recentClosed.addAll(RecentClosedStore.getAll(this))
    }

    private fun refreshTabUi() {
        val tabButtons = listOf(
            "visits" to btnTabVisits,
            "downloads" to btnTabDownloads,
            "bookmarks" to btnTabBookmarks,
            "recent" to btnTabRecent
        )
        tabButtons.forEach { (id, btn) ->
            val selected = id == activeTab
            btn.setBackgroundResource(if (selected) R.drawable.bg_active_chip else R.drawable.bg_dark_chip)
            btn.setTextColor(if (selected) Color.WHITE else Color.parseColor("#D4D4D8"))
        }
        btnTabVisits.text = "الزيارات (${visits.size})"
        btnTabDownloads.text = "التنزيلات (${downloads.size})"
        btnTabBookmarks.text = "الإشارات (${bookmarks.size})"
        btnTabRecent.text = "المغلقة (${recentClosed.size})"
        rebuildVisibleItems()
    }

    private fun rebuildVisibleItems() {
        val q = etSearch.text.toString().trim().lowercase()
        visibleItems.clear()
        when (activeTab) {
            "downloads" -> {
                downloads.forEach { rec ->
                    val target = rec.pageUrl.ifBlank { rec.imageUrl }
                    if (q.isEmpty() ||
                        rec.title.lowercase().contains(q) ||
                        target.lowercase().contains(q) ||
                        rec.format.lowercase().contains(q)
                    ) {
                        visibleItems.add(
                            HistoryDisplayItem(
                                kind = "downloads",
                                title = rec.title,
                                url = target,
                                openTargetUrl = target,
                                meta = "${rec.format} · ${rec.timestamp}",
                                rawImageUrl = rec.imageUrl,
                                rawTimestamp = rec.timestamp
                            )
                        )
                    }
                }
            }
            "bookmarks" -> {
                bookmarks.forEach { bm ->
                    if (q.isEmpty() ||
                        bm.title.lowercase().contains(q) ||
                        bm.url.lowercase().contains(q)
                    ) {
                        visibleItems.add(
                            HistoryDisplayItem(
                                kind = "bookmarks",
                                title = bm.title,
                                url = bm.url,
                                openTargetUrl = bm.url,
                                meta = "إشارة مرجعية · ${bm.createdAt}",
                                rawTimestamp = bm.createdAt
                            )
                        )
                    }
                }
            }
            "recent" -> {
                recentClosed.forEach { rec ->
                    if (q.isEmpty() ||
                        rec.title.lowercase().contains(q) ||
                        rec.url.lowercase().contains(q)
                    ) {
                        visibleItems.add(
                            HistoryDisplayItem(
                                kind = "recent",
                                title = rec.title,
                                url = rec.url,
                                openTargetUrl = rec.url,
                                meta = "استعادة · أُغلق ${rec.closedAt}",
                                rawTimestamp = rec.closedAt
                            )
                        )
                    }
                }
            }
            else -> {
                visits.forEach { visit ->
                    if (q.isEmpty() ||
                        visit.title.lowercase().contains(q) ||
                        visit.url.lowercase().contains(q)
                    ) {
                        visibleItems.add(
                            HistoryDisplayItem(
                                kind = "visits",
                                title = visit.title,
                                url = visit.url,
                                openTargetUrl = visit.url,
                                meta = "زيارة · ${visit.visitedAt}",
                                rawVisitedAt = visit.visitedAt
                            )
                        )
                    }
                }
            }
        }

        tvEmpty.text = when {
            q.isNotEmpty() -> "لا توجد نتائج مطابقة للبحث"
            activeTab == "downloads" -> "لا يوجد سجل تنزيلات بعد"
            activeTab == "bookmarks" -> "لا توجد إشارات مرجعية محفوظة بعد"
            activeTab == "recent" -> "لا توجد علامات تبويب مغلقة حديثاً"
            else -> "لا توجد زيارات مسجلة بعد"
        }
        tvEmpty.visibility = if (visibleItems.isEmpty()) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged()
    }

    private fun openInBrowser(item: HistoryDisplayItem) {
        val target = item.openTargetUrl.trim()
        if (!target.startsWith("http")) return
        if (item.kind == "recent") {
            RecentClosedStore.removeEntry(this, item.url, item.rawTimestamp)
        }
        val i = Intent(this, BrowserActivity::class.java)
        i.putExtra(BrowserActivity.EXTRA_INITIAL_URL, target)
        startActivity(i)
    }

    private fun copyRowUrl(item: HistoryDisplayItem) {
        val value = item.openTargetUrl.ifBlank { item.url }
        if (value.isBlank()) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Ofoq URL", value))
        Toast.makeText(this, "تم نسخ الرابط", Toast.LENGTH_SHORT).show()
    }

    private fun deleteRow(item: HistoryDisplayItem) {
        when (item.kind) {
            "downloads" -> DownloadHistoryStore.removeEntry(this, item.rawImageUrl, item.rawTimestamp)
            "bookmarks" -> BookmarksStore.removeByUrl(this, item.url)
            "recent" -> RecentClosedStore.removeEntry(this, item.url, item.rawTimestamp)
            else -> BrowsingHistoryStore.removeEntry(this, item.url, item.rawVisitedAt)
        }
        reloadAllStores()
        refreshTabUi()
        Toast.makeText(this, "تم حذف العنصر", Toast.LENGTH_SHORT).show()
    }

    private fun showRowActionsDialog(item: HistoryDisplayItem) {
        val target = item.openTargetUrl.ifBlank { item.url }
        val isBookmarked = target.startsWith("http") && BookmarksStore.isBookmarked(this, target)
        val actions = arrayOf(
            "فتح في المتصفح",
            "نسخ الرابط",
            if (isBookmarked) "إزالة من الإشارات المرجعية" else "حفظ في الإشارات المرجعية",
            "حذف هذا العنصر"
        )
        AlertDialog.Builder(this)
            .setTitle(item.title)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> openInBrowser(item)
                    1 -> copyRowUrl(item)
                    2 -> {
                        if (target.startsWith("http")) {
                            val added = BookmarksStore.toggle(this, item.title, target)
                            reloadAllStores()
                            refreshTabUi()
                            Toast.makeText(
                                this,
                                if (added) "تمت الإضافة للإشارات" else "تمت الإزالة من الإشارات",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    3 -> deleteRow(item)
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private inner class HistoryAdapter : RecyclerView.Adapter<HistoryViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HistoryViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_history_row, parent, false)
            return HistoryViewHolder(v)
        }

        override fun getItemCount(): Int = visibleItems.size

        override fun onBindViewHolder(holder: HistoryViewHolder, position: Int) {
            val item = visibleItems[position]
            holder.tvTitle.text = item.title
            holder.tvUrl.text = item.url
            holder.tvMeta.text = item.meta
            holder.itemView.setOnClickListener { openInBrowser(item) }
            holder.itemView.setOnLongClickListener {
                showRowActionsDialog(item)
                true
            }
            holder.btnCopy.setOnClickListener { copyRowUrl(item) }
            holder.btnDelete.setOnClickListener { deleteRow(item) }
        }
    }

    private class HistoryViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTitle: TextView = view.findViewById(R.id.tvHistoryTitle)
        val tvUrl: TextView = view.findViewById(R.id.tvHistoryUrl)
        val tvMeta: TextView = view.findViewById(R.id.tvHistoryMeta)
        val btnCopy: ImageButton = view.findViewById(R.id.btnHistoryRowCopy)
        val btnDelete: ImageButton = view.findViewById(R.id.btnHistoryRowDelete)
    }
}
