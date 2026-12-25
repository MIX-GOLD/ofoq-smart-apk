package com.ofoq.imagedownloader

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class HistoryActivity : AppCompatActivity() {

    private var activeTab = "visits"
    private val visits = mutableListOf<BrowsingVisitEntry>()
    private val downloads = mutableListOf<DownloadRecord>()
    private lateinit var adapter: HistoryAdapter
    private lateinit var tvEmpty: TextView
    private lateinit var btnTabVisits: Button
    private lateinit var btnTabDownloads: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        findViewById<ImageButton>(R.id.btnHistoryBack).setOnClickListener { finish() }
        tvEmpty = findViewById(R.id.tvHistoryEmpty)
        btnTabVisits = findViewById(R.id.btnHistoryTabVisits)
        btnTabDownloads = findViewById(R.id.btnHistoryTabDownloads)

        visits.addAll(BrowsingHistoryStore.getAll(this))
        downloads.addAll(DownloadHistoryStore.getAll(this))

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

        findViewById<ImageButton>(R.id.btnClearHistory).setOnClickListener {
            val isVisits = activeTab == "visits"
            if (isVisits && visits.isEmpty()) return@setOnClickListener
            if (!isVisits && downloads.isEmpty()) return@setOnClickListener
            AlertDialog.Builder(this)
                .setTitle("مسح السجل")
                .setMessage(if (isVisits) "هل تريد مسح سجل الزيارات بالكامل؟" else "هل تريد مسح سجل التنزيلات بالكامل؟")
                .setPositiveButton("مسح") { _, _ ->
                    if (isVisits) {
                        BrowsingHistoryStore.clear(this)
                        visits.clear()
                    } else {
                        DownloadHistoryStore.clear(this)
                        downloads.clear()
                    }
                    refreshTabUi()
                }
                .setNegativeButton("إلغاء", null)
                .show()
        }

        refreshTabUi()
    }

    private fun refreshTabUi() {
        val isVisits = activeTab == "visits"
        btnTabVisits.setBackgroundResource(if (isVisits) R.drawable.bg_active_chip else R.drawable.bg_dark_chip)
        btnTabVisits.setTextColor(if (isVisits) Color.WHITE else Color.parseColor("#D4D4D8"))
        btnTabDownloads.setBackgroundResource(if (!isVisits) R.drawable.bg_active_chip else R.drawable.bg_dark_chip)
        btnTabDownloads.setTextColor(if (!isVisits) Color.WHITE else Color.parseColor("#D4D4D8"))
        tvEmpty.text = if (isVisits) "لا توجد زيارات مسجلة بعد" else "لا يوجد سجل تنزيلات بعد"
        tvEmpty.visibility = if ((isVisits && visits.isEmpty()) || (!isVisits && downloads.isEmpty())) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged()
    }

    private inner class HistoryAdapter : RecyclerView.Adapter<HistoryViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HistoryViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_history_row, parent, false)
            return HistoryViewHolder(v)
        }

        override fun getItemCount(): Int = if (activeTab == "visits") visits.size else downloads.size

        override fun onBindViewHolder(holder: HistoryViewHolder, position: Int) {
            if (activeTab == "visits") {
                val visit = visits[position]
                holder.tvTitle.text = visit.title
                holder.tvUrl.text = visit.url
                holder.tvMeta.text = "زيارة · ${visit.visitedAt}"
                holder.itemView.setOnClickListener {
                    if (visit.url.startsWith("http")) {
                        val i = Intent(this@HistoryActivity, BrowserActivity::class.java)
                        i.putExtra(BrowserActivity.EXTRA_INITIAL_URL, visit.url)
                        startActivity(i)
                    }
                }
            } else {
                val rec = downloads[position]
                holder.tvTitle.text = rec.title
                holder.tvUrl.text = rec.pageUrl.ifBlank { rec.imageUrl }
                holder.tvMeta.text = "${rec.format} · ${rec.timestamp}"
                holder.itemView.setOnClickListener {
                    val target = rec.pageUrl.ifBlank { rec.imageUrl }
                    if (target.startsWith("http")) {
                        val i = Intent(this@HistoryActivity, BrowserActivity::class.java)
                        i.putExtra(BrowserActivity.EXTRA_INITIAL_URL, target)
                        startActivity(i)
                    }
                }
            }
        }
    }

    private class HistoryViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTitle: TextView = view.findViewById(R.id.tvHistoryTitle)
        val tvUrl: TextView = view.findViewById(R.id.tvHistoryUrl)
        val tvMeta: TextView = view.findViewById(R.id.tvHistoryMeta)
    }
}
