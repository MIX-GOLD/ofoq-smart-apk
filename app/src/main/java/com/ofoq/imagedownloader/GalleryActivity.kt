package com.ofoq.imagedownloader

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class GalleryActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_AUTO_SELECT_AND_OPEN_OPTIONS = "extra_auto_select_and_open_options"
        private const val REQUEST_CODE_SD_TREE = 4096
    }

    private val selectedUrls = linkedSetOf<String>()
    private val dimensionsMap = hashMapOf<String, Pair<Int, Int>>()
    private val sizeBytesMap = hashMapOf<String, Int>()
    private val formatMap = hashMapOf<String, String>()
    private val failedUrls = hashSetOf<String>()
    private val loadedUrls = hashSetOf<String>()
    private val originalIndexMap = hashMapOf<String, Int>()

    private var selectedFormat = "original"
    private var hideAdsAndIcons = true
    private var removeDuplicates = false
    private var duplicateQualityMode = "best"
    private var detectedDuplicateCount = 0
    private var minWidthPx = 200
    private var minHeightPx = 200
    private var sortKey = "order2"
    private var sortDirection = "asc"
    private var activeUrlToken = "ALL"
    private val allowedExtensions = linkedSetOf("jpg", "png", "webp", "gif", "avif")

    private var rangeMode = false
    private var rangeAnchorIndex: Int? = null
    private var spanColumns = 3
    private var isStaggeredLayout = false

    private var priorityMode = "speed"
    private var filenameRule = "default"
    private var customPrefix = ""
    private var customStartNum = 1
    private var customZeroPad = false
    private var filenameTemplate = "{site}_{date}_{n}"

    private var allImages: List<String> = emptyList()
    private var visibleImages: List<String> = emptyList()
    private lateinit var pageUrl: String
    private lateinit var pageTitle: String
    private lateinit var rvGallery: RecyclerView
    private lateinit var adapter: GalleryAdapter
    private lateinit var btnDownloadSelected: Button
    private lateinit var btnSelectAll: Button
    private lateinit var btnRangeSelect: ImageButton
    private lateinit var swGalleryDedupe: Switch
    private lateinit var tvGalleryDedupeCount: TextView
    private lateinit var btnGalleryDedupeBest: Button
    private lateinit var btnGalleryDedupeLowest: Button
    private lateinit var tvTitle: TextView
    private lateinit var llGalleryStatsStrip: View
    private lateinit var viewGalleryStatsDivider: View
    private lateinit var tvStats: TextView
    private lateinit var tvRetryFailed: TextView
    private lateinit var deepScanOverlay: View
    private lateinit var pbGalleryDeepRing: ProgressBar
    private lateinit var tvGalleryDeepPct: TextView
    private lateinit var tvGalleryDeepLabel: TextView
    private lateinit var btnAiTags: TextView
    private lateinit var btnGalleryAiAuto: TextView
    private lateinit var tvGalleryOfflineBanner: TextView
    private lateinit var llGalleryImgbbBanner: View
    private lateinit var tvGalleryImgbbStatus: TextView
    private lateinit var tvGalleryImgbbPct: TextView
    private lateinit var pbGalleryImgbb: ProgressBar
    private lateinit var llGalleryAiTaskStrip: View
    private lateinit var pbGalleryAiTask: ProgressBar
    private lateinit var tvGalleryAiTaskText: TextView
    private lateinit var galleryRootFrame: FrameLayout
    private lateinit var llGalleryAiCursorWrap: View
    private lateinit var viewGalleryAiRipple: View
    private lateinit var viewGalleryAiReticle: View
    private lateinit var viewGalleryAiCursor: ImageView
    private lateinit var tvGalleryAiCursorLabel: TextView
    private var pendingGalleryCursorArrival: Runnable? = null
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private val galleryAiFabAnimators = mutableListOf<ObjectAnimator>()
    private var aiAutoSaveInProgress = false
    private val deepRingHandler = Handler(Looper.getMainLooper())
    private var deepRingAnimator: ValueAnimator? = null
    private var deepRingDisplayedUnits = 0
    private var deepRingTargetUnits = 0
    private var deepRingTickerRunnable: Runnable? = null
    private var deepRingHiding = false
    private val worker = Executors.newFixedThreadPool(4)
    private val autoDownloadHandler = Handler(Looper.getMainLooper())
    private var noticeHideRunnable: Runnable? = null
    private var aiAutoWaitRunnable: Runnable? = null

    private var autoSelectAndOpenOptionsPending = false
    private var autoSelectAndOpenOptionsStarted = false
    private var humanAutoSelectionTargets: List<String> = emptyList()
    private var humanAutoSelectionIndex = 0
    private var humanAutoSelectionTask: Runnable? = null
    private var humanAutoSelectionRunning = false

    private var aiSuggestedPixivTitle = ""
    private var aiSuggestedPixivTags: List<String> = emptyList()
    private var aiVisionTags: List<String> = emptyList()
    private var pixivSourceTags: List<String> = emptyList()
    private var aiVisionModel = ""
    private var aiVisionError = ""
    private var aiSuggestedFilenamePrefix = ""
    private var aiAutoFilenameEditorPending = false
    private var aiAutoFilenameEditorOpened = false
    private var aiAutoTagsFileName = ""
    private var activeAutoNameEditor: AlertDialog? = null
    private var pendingAutoKeyboardText = ""
    private var autoKeyboardTypingStarted = false
    private var accessibilityPromptShown = false
    private var keyboardServiceStartRetries = 0
    private var pendingSdCardTargets: List<String> = emptyList()
    private var incognitoSaveEnabled = false
    private var lastSelectedSaveTarget = "NewFolder"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_gallery)

        autoSelectAndOpenOptionsPending = intent.getBooleanExtra(
            EXTRA_AUTO_SELECT_AND_OPEN_OPTIONS,
            false
        )
        if (autoSelectAndOpenOptionsPending) {
            AppSessionData.aiAutoTaskRunning = true
        }

        allImages = AppSessionData.pendingImages.toList()
        allImages.forEachIndexed { idx, url -> originalIndexMap[url] = idx + 1 }
        pageUrl = AppSessionData.pendingPageUrl
        pageTitle = AppSessionData.pendingPageTitle
        AppSessionData.isGalleryOpen = true
        AppSessionData.clearScanStateOnBrowserResume = false
        selectedFormat = AppSettingsStore.getDefaultFormat(this)
        loadSavedGalleryPrefs()

        findViewById<ImageButton>(R.id.btnGalleryBack).setOnClickListener { finish() }
        tvTitle = findViewById(R.id.tvGalleryTitle)
        llGalleryStatsStrip = findViewById(R.id.llGalleryStatsStrip)
        viewGalleryStatsDivider = findViewById(R.id.viewGalleryStatsDivider)
        tvStats = findViewById(R.id.tvGalleryStats)
        tvRetryFailed = findViewById(R.id.tvRetryFailed)
        btnDownloadSelected = findViewById(R.id.btnDownloadSelected)
        btnSelectAll = findViewById(R.id.btnSelectAll)
        btnRangeSelect = findViewById(R.id.btnRangeSelect)
        swGalleryDedupe = findViewById(R.id.swGalleryDedupe)
        tvGalleryDedupeCount = findViewById(R.id.tvGalleryDedupeCount)
        btnGalleryDedupeBest = findViewById(R.id.btnGalleryDedupeBest)
        btnGalleryDedupeLowest = findViewById(R.id.btnGalleryDedupeLowest)
        deepScanOverlay = findViewById(R.id.deepScanOverlay)
        pbGalleryDeepRing = findViewById(R.id.pbGalleryDeepRing)
        pbGalleryDeepRing.max = 1000
        tvGalleryDeepPct = findViewById(R.id.tvGalleryDeepPct)
        tvGalleryDeepLabel = findViewById(R.id.tvGalleryDeepLabel)
        btnAiTags = findViewById(R.id.btnAiTags)
        btnAiTags.visibility = View.GONE
        btnAiTags.setOnClickListener { showAiSuggestedTagsDialog() }

        btnGalleryAiAuto = findViewById(R.id.btnGalleryAiAuto)
        btnGalleryAiAuto.setOnClickListener { toggleGalleryAiAutoFlow() }
        btnGalleryAiAuto.contentDescription = "تشغيل AI Auto"
        tvGalleryOfflineBanner = findViewById(R.id.tvGalleryOfflineBanner)
        llGalleryImgbbBanner = findViewById(R.id.llGalleryImgbbBanner)
        tvGalleryImgbbStatus = findViewById(R.id.tvGalleryImgbbStatus)
        tvGalleryImgbbPct = findViewById(R.id.tvGalleryImgbbPct)
        pbGalleryImgbb = findViewById(R.id.pbGalleryImgbb)
        llGalleryAiTaskStrip = findViewById(R.id.llGalleryAiTaskStrip)
        pbGalleryAiTask = findViewById(R.id.pbGalleryAiTask)
        tvGalleryAiTaskText = findViewById(R.id.tvGalleryAiTaskText)
        galleryRootFrame = findViewById(R.id.galleryRootFrame)
        llGalleryAiCursorWrap = findViewById(R.id.llGalleryAiCursorWrap)
        viewGalleryAiRipple = findViewById(R.id.viewGalleryAiRipple)
        viewGalleryAiReticle = findViewById(R.id.viewGalleryAiReticle)
        viewGalleryAiCursor = findViewById(R.id.viewGalleryAiCursor)
        tvGalleryAiCursorLabel = findViewById(R.id.tvGalleryAiCursorLabel)
        val cursorDensity = resources.displayMetrics.density
        viewGalleryAiCursor.pivotX = 4.5f * cursorDensity
        viewGalleryAiCursor.pivotY = 3.5f * cursorDensity
        setupGalleryConnectivityMonitor()
        refreshGalleryAiAutoButton()
        startGalleryAiFabAnimation()
        if (isGalleryAiAutoFlowActive()) {
            ensureGalleryAiCursorVisible()
        }

        rvGallery = findViewById(R.id.rvGallery)
        adapter = GalleryAdapter()
        rvGallery.adapter = adapter
        applyGalleryLayoutManager()

        swGalleryDedupe.isChecked = removeDuplicates
        swGalleryDedupe.setOnCheckedChangeListener { _, isChecked ->
            if (removeDuplicates != isChecked) {
                removeDuplicates = isChecked
                saveGalleryPrefs()
                rebuildVisibleList()
            }
        }
        btnGalleryDedupeBest.setOnClickListener {
            removeDuplicates = true
            duplicateQualityMode = "best"
            saveGalleryPrefs()
            rebuildVisibleList()
        }
        btnGalleryDedupeLowest.setOnClickListener {
            removeDuplicates = true
            duplicateQualityMode = "lowest"
            saveGalleryPrefs()
            rebuildVisibleList()
        }

        btnRangeSelect.setOnClickListener { toggleRangeMode() }
        findViewById<ImageButton>(R.id.btnGalleryFilter).setOnClickListener { showFilterBottomDialog() }
        findViewById<ImageButton>(R.id.btnGalleryMore).setOnClickListener { anchor -> showOverflowMenu(anchor) }

        tvRetryFailed.setOnClickListener {
            failedUrls.clear()
            adapter.notifyDataSetChanged()
            updateStatsUi()
        }

        btnSelectAll.setOnClickListener {
            if (visibleImages.isEmpty()) return@setOnClickListener
            val allVisibleSelected = visibleImages.all { selectedUrls.contains(it) }
            if (allVisibleSelected) {
                selectedUrls.removeAll(visibleImages.toSet())
            } else {
                selectedUrls.addAll(visibleImages)
            }
            adapter.notifyDataSetChanged()
            updateSelectionUi()
        }

        btnDownloadSelected.setOnClickListener {
            val activeSelected = visibleImages.filter { selectedUrls.contains(it) }
            val targets = if (activeSelected.isNotEmpty()) activeSelected else visibleImages
            if (targets.isEmpty()) {
                showGalleryNotice("لا توجد صور متاحة للتحميل حالياً", 2400L)
                return@setOnClickListener
            }
            showDownloadOptionsDialog(targets)
        }

        findViewById<Button>(R.id.btnDownloadZip).setOnClickListener {
            val activeSelected = visibleImages.filter { selectedUrls.contains(it) }
            val targets = if (activeSelected.isNotEmpty()) activeSelected else visibleImages
            if (targets.isEmpty()) return@setOnClickListener
            runSaveZip(targets)
        }

        AppSessionData.liveScanListener = {
            runOnUiThread { syncFromLiveSession() }
        }

        syncFromLiveSession()
    }

    override fun onResume() {
        super.onResume()
        refreshGalleryAiAutoButton()
        if (pendingAutoKeyboardText.isNotBlank()) {
            autoDownloadHandler.postDelayed({ tryStartPendingKeyboardTyping() }, 650L)
        }
    }

    override fun finish() {
        if (!isChangingConfigurations) {
            AppSessionData.clearLiveScanState()
        }
        super.finish()
    }

    override fun onPause() {
        saveGalleryPrefs()
        if (isFinishing && !isChangingConfigurations) {
            AppSessionData.clearLiveScanState()
        }
        super.onPause()
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CODE_SD_TREE && resultCode == RESULT_OK) {
            val treeUri = data?.data ?: return
            try {
                val flags = (data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
                contentResolver.takePersistableUriPermission(treeUri, flags)
            } catch (_: Exception) {
            }
            val targets = pendingSdCardTargets.toList()
            pendingSdCardTargets = emptyList()
            if (targets.isNotEmpty()) {
                runSaveToTreeUri(treeUri, targets, incognitoSaveEnabled)
            }
        } else if (requestCode == REQUEST_CODE_SD_TREE) {
            pendingSdCardTargets = emptyList()
            showGalleryNotice("تم إلغاء اختيار مسار بطاقة SD", 2200L)
        }
    }

    override fun onDestroy() {
        saveGalleryPrefs()
        if (isFinishing) {
            AppSessionData.galleryAiAutoActive = false
            if (isGalleryAiAutoFlowActive() && !AppSessionData.pendingFreeimageAutoUpload) {
                AppSessionData.aiAutoTaskRunning = false
            }
            if (!isChangingConfigurations) {
                AppSessionData.clearLiveScanState()
            }
            worker.shutdownNow()
        }
        AppSessionData.liveScanListener = null
        deepRingAnimator?.cancel()
        deepRingAnimator = null
        stopDeepRingTicker()
        if (::deepScanOverlay.isInitialized) {
            deepScanOverlay.animate().cancel()
        }
        deepRingHandler.removeCallbacksAndMessages(null)
        noticeHideRunnable = null
        aiAutoWaitRunnable = null
        autoDownloadHandler.removeCallbacksAndMessages(null)
        galleryAiFabAnimators.forEach { it.cancel() }
        galleryAiFabAnimators.clear()
        humanAutoSelectionRunning = false
        humanAutoSelectionTask = null
        KeyboardTapAccessibilityService.cancelTyping()
        activeAutoNameEditor = null
        pendingAutoKeyboardText = ""
        networkCallback?.let { cb ->
            try {
                connectivityManager?.unregisterNetworkCallback(cb)
            } catch (_: Exception) {
            }
        }
        networkCallback = null
        super.onDestroy()
    }

    private fun setupGalleryConnectivityMonitor() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        connectivityManager = cm
        val updateUi = {
            val active = cm.activeNetwork
            val caps = active?.let { cm.getNetworkCapabilities(it) }
            val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            runOnUiThread {
                if (!isFinishing && !isDestroyed && ::tvGalleryOfflineBanner.isInitialized) {
                    tvGalleryOfflineBanner.visibility = if (online) View.GONE else View.VISIBLE
                }
            }
        }
        updateUi()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = updateUi()
            override fun onLost(network: Network) = updateUi()
        }
        networkCallback = cb
        try {
            cm.registerNetworkCallback(NetworkRequest.Builder().build(), cb)
        } catch (_: Exception) {
        }
    }

    private fun showAiTaskStrip(message: String) {
        if (!::llGalleryAiTaskStrip.isInitialized) return
        noticeHideRunnable?.let { autoDownloadHandler.removeCallbacks(it) }
        noticeHideRunnable = null
        if (::pbGalleryAiTask.isInitialized) pbGalleryAiTask.visibility = View.VISIBLE
        tvGalleryAiTaskText.text = message
        llGalleryAiTaskStrip.visibility = View.VISIBLE
    }

    private fun showGalleryNotice(message: String, durationMs: Long = 2800L, showSpinner: Boolean = false) {
        if (!::llGalleryAiTaskStrip.isInitialized || isFinishing || isDestroyed) return
        noticeHideRunnable?.let { autoDownloadHandler.removeCallbacks(it) }
        if (::pbGalleryAiTask.isInitialized) {
            pbGalleryAiTask.visibility = if (showSpinner) View.VISIBLE else View.GONE
        }
        tvGalleryAiTaskText.text = message
        llGalleryAiTaskStrip.visibility = View.VISIBLE
        if (durationMs > 0L) {
            val hideTask = Runnable {
                if (!isFinishing && !isDestroyed && !humanAutoSelectionRunning && !aiAutoSaveInProgress) {
                    hideAiTaskStrip()
                }
            }
            noticeHideRunnable = hideTask
            autoDownloadHandler.postDelayed(hideTask, durationMs)
        }
    }

    private fun hideAiTaskStrip() {
        noticeHideRunnable?.let { autoDownloadHandler.removeCallbacks(it) }
        noticeHideRunnable = null
        if (::llGalleryAiTaskStrip.isInitialized) llGalleryAiTaskStrip.visibility = View.GONE
        if (!isGalleryAiAutoFlowActive()) {
            hideGalleryAiCursor(force = true)
        }
    }

    private fun ensureGalleryAiCursorVisible(label: String = "جاهز · AI Auto") {
        if (!::llGalleryAiCursorWrap.isInitialized || isFinishing || isDestroyed) return
        val parent = if (::galleryRootFrame.isInitialized) galleryRootFrame else (llGalleryAiCursorWrap.parent as? View ?: return)
        val anchorAction = {
            if (!isFinishing && !isDestroyed && ::llGalleryAiCursorWrap.isInitialized) {
                if (llGalleryAiCursorWrap.visibility != View.VISIBLE) {
                    val anchor = if (::btnGalleryAiAuto.isInitialized && btnGalleryAiAuto.width > 0) btnGalleryAiAuto else parent
                    animateGalleryCursorTo(anchor, label, clicking = false)
                } else {
                    llGalleryAiCursorWrap.bringToFront()
                    if (::tvGalleryAiCursorLabel.isInitialized) tvGalleryAiCursorLabel.bringToFront()
                }
            }
        }
        if (parent.width > 0 && parent.height > 0) anchorAction() else parent.post { anchorAction() }
    }

    private fun hideGalleryAiCursor(force: Boolean = false) {
        pendingGalleryCursorArrival?.let { autoDownloadHandler.removeCallbacks(it) }
        pendingGalleryCursorArrival = null
        if (!force && isGalleryAiAutoFlowActive()) {
            ensureGalleryAiCursorVisible()
            return
        }
        if (::llGalleryAiCursorWrap.isInitialized) {
            llGalleryAiCursorWrap.animate().cancel()
            llGalleryAiCursorWrap.visibility = View.GONE
        }
        if (::tvGalleryAiCursorLabel.isInitialized) {
            tvGalleryAiCursorLabel.animate().cancel()
            tvGalleryAiCursorLabel.visibility = View.GONE
        }
    }

    private fun formatSmartCursorLabel(rawLabel: String): CharSequence {
        val parts = rawLabel.split("·", limit = 2)
        val phase = if (parts.size == 2 && parts[0].isNotBlank()) parts[0].trim() else "تحديد الهدف"
        val action = if (parts.size == 2) parts[1].trim() else rawLabel.trim()
        val ssb = SpannableStringBuilder()
        ssb.append(phase)
        ssb.setSpan(
            ForegroundColorSpan(Color.parseColor("#38BDF8")),
            0,
            phase.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        ssb.setSpan(
            StyleSpan(Typeface.BOLD),
            0,
            phase.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        if (action.isNotEmpty()) {
            val sepStart = ssb.length
            ssb.append(" · ")
            ssb.setSpan(
                ForegroundColorSpan(Color.parseColor("#52525B")),
                sepStart,
                ssb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            val actionStart = ssb.length
            ssb.append(action)
            ssb.setSpan(
                ForegroundColorSpan(Color.parseColor("#F4F4F5")),
                actionStart,
                ssb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return ssb
    }

    private fun triggerCursorRipple(ripple: View) {
        ripple.animate().cancel()
        ripple.scaleX = 0.45f
        ripple.scaleY = 0.45f
        ripple.alpha = 0.95f
        ripple.visibility = View.VISIBLE
        ripple.animate()
            .scaleX(1.55f)
            .scaleY(1.55f)
            .alpha(0f)
            .setDuration(460L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun animateCursorOverlayTo(
        targetView: View,
        wrap: View,
        ripple: View?,
        reticle: View,
        cursorImg: ImageView,
        labelView: TextView?,
        label: String,
        clicking: Boolean,
        onArrived: (() -> Unit)? = null
    ) {
        if (isFinishing || isDestroyed) return
        val parent = wrap.parent as? View ?: return
        val density = resources.displayMetrics.density
        val parentLoc = IntArray(2)
        val targetLoc = IntArray(2)
        parent.getLocationOnScreen(parentLoc)
        targetView.getLocationOnScreen(targetLoc)
        val cursorSize = wrap.width.takeIf { it > 0 }?.toFloat() ?: (52f * density)
        val targetCenterX = (targetLoc[0] - parentLoc[0]) + targetView.width / 2f
        val targetCenterY = (targetLoc[1] - parentLoc[1]) + targetView.height / 2f
        val tx = targetCenterX - cursorSize / 2f
        val ty = targetCenterY - cursorSize / 2f

        cursorImg.pivotX = 4.5f * density
        cursorImg.pivotY = 3.5f * density
        cursorImg.setImageResource(R.drawable.ic_smart_cursor)
        reticle.setBackgroundResource(R.drawable.bg_smart_reticle)
        wrap.animate().cancel()
        wrap.bringToFront()
        labelView?.bringToFront()

        if (labelView != null) {
            labelView.text = formatSmartCursorLabel(label)
            val maxLabelW = (parent.width - 16f * density).toInt().coerceAtLeast(60)
            labelView.measure(
                View.MeasureSpec.makeMeasureSpec(maxLabelW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val lw = labelView.measuredWidth.toFloat()
            val lh = labelView.measuredHeight.toFloat()
            val gap = 8f * density
            val lx = (targetCenterX - lw / 2f)
                .coerceIn(8f * density, (parent.width - lw - 8f * density).coerceAtLeast(8f * density))
            val belowY = ty + cursorSize + gap
            val fitsBelow = (belowY + lh) <= (parent.height - 8f * density)
            val ly = if (fitsBelow) {
                belowY
            } else {
                (ty - lh - gap).coerceIn(8f * density, (parent.height - lh - 8f * density).coerceAtLeast(8f * density))
            }
            if (labelView.visibility != View.VISIBLE) {
                labelView.x = lx
                labelView.y = ly
                labelView.visibility = View.VISIBLE
            } else {
                labelView.animate()
                    .x(lx)
                    .y(ly)
                    .setDuration(260L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }
            labelView.bringToFront()
        }

        val performArrival = {
            if (!isFinishing && !isDestroyed) {
                if (clicking) {
                    cursorImg.setImageResource(R.drawable.ic_smart_cursor_active)
                    reticle.setBackgroundResource(R.drawable.bg_smart_reticle_active)
                    reticle.animate().scaleX(1.12f).scaleY(1.12f).setDuration(120L).start()
                    cursorImg.animate().scaleX(0.88f).scaleY(0.88f).setDuration(85L).start()
                    if (ripple != null) triggerCursorRipple(ripple)
                    val task = Runnable {
                        pendingGalleryCursorArrival = null
                        if (isFinishing || isDestroyed) return@Runnable
                        onArrived?.invoke()
                        wrap.postDelayed({
                            if (!isFinishing && !isDestroyed) {
                                cursorImg.setImageResource(R.drawable.ic_smart_cursor)
                                reticle.setBackgroundResource(R.drawable.bg_smart_reticle)
                                reticle.animate().scaleX(1.0f).scaleY(1.0f).setDuration(130L).start()
                                cursorImg.animate().scaleX(1.0f).scaleY(1.0f).setDuration(110L).start()
                            }
                        }, 160L)
                    }
                    pendingGalleryCursorArrival = task
                    autoDownloadHandler.postDelayed(task, 65L)
                } else {
                    onArrived?.invoke()
                }
            }
        }

        if (wrap.visibility != View.VISIBLE) {
            wrap.x = tx
            wrap.y = ty
            wrap.alpha = 0f
            wrap.visibility = View.VISIBLE
            wrap.bringToFront()
            labelView?.bringToFront()
            wrap.animate()
                .alpha(1f)
                .setDuration(140L)
                .withEndAction { performArrival() }
                .start()
        } else {
            val dist = Math.hypot((tx - wrap.x).toDouble(), (ty - wrap.y).toDouble()).toFloat()
            val durationMs = if (dist < 4f) 0L else (180L + (dist / density * 0.42f).toLong()).coerceIn(180L, 340L)
            if (durationMs == 0L) {
                wrap.x = tx
                wrap.y = ty
                performArrival()
            } else {
                wrap.animate()
                    .x(tx)
                    .y(ty)
                    .setDuration(durationMs)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction { performArrival() }
                    .start()
            }
        }
    }

    private fun animateGalleryCursorTo(
        targetView: View,
        label: String = "تحديد الهدف · تحديد الصورة",
        clicking: Boolean = true,
        onArrived: (() -> Unit)? = null
    ) {
        if (!::llGalleryAiCursorWrap.isInitialized || isFinishing || isDestroyed) return
        animateCursorOverlayTo(
            targetView = targetView,
            wrap = llGalleryAiCursorWrap,
            ripple = if (::viewGalleryAiRipple.isInitialized) viewGalleryAiRipple else null,
            reticle = viewGalleryAiReticle,
            cursorImg = viewGalleryAiCursor,
            labelView = if (::tvGalleryAiCursorLabel.isInitialized) tvGalleryAiCursorLabel else null,
            label = label,
            clicking = clicking,
            onArrived = onArrived
        )
    }

    private fun clickViewWithWindowCursor(
        window: Window?,
        targetView: View?,
        label: String,
        onAfterClick: (() -> Unit)? = null
    ) {
        if (targetView == null || isFinishing || isDestroyed) {
            onAfterClick?.invoke()
            return
        }
        val decor = window?.decorView as? FrameLayout
        if (decor == null) {
            targetView.performClick()
            onAfterClick?.invoke()
            return
        }
        val density = resources.displayMetrics.density
        val cursorSize = (52f * density).toInt()
        val overlayTag = "ofoq_dialog_smart_cursor"
        var overlay: FrameLayout? = decor.findViewWithTag<FrameLayout>(overlayTag)
        if (overlay == null) {
            overlay = FrameLayout(this).apply {
                this.tag = overlayTag
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                clipChildren = false
                clipToPadding = false
                isClickable = false
                isFocusable = false
                elevation = 96f * density
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
            val arrow = ImageView(this).apply {
                this.tag = "arrow"
                setImageResource(R.drawable.ic_smart_cursor)
                pivotX = 4.5f * density
                pivotY = 3.5f * density
            }
            val arrowLp = FrameLayout.LayoutParams((26f * density).toInt(), (26f * density).toInt()).apply {
                gravity = Gravity.TOP or Gravity.LEFT
                leftMargin = (21.5f * density).toInt()
                topMargin = (22.5f * density).toInt()
            }
            val reticle = View(this).apply {
                this.tag = "reticle"
                setBackgroundResource(R.drawable.bg_smart_reticle)
            }
            val reticleLp = FrameLayout.LayoutParams((36f * density).toInt(), (36f * density).toInt(), Gravity.CENTER)
            overlay.addView(reticle, reticleLp)
            overlay.addView(arrow, arrowLp)
            val lp = FrameLayout.LayoutParams(cursorSize, cursorSize, Gravity.TOP or Gravity.LEFT)
            decor.addView(overlay, lp)
            overlay.x = (decor.width * 0.5f - cursorSize / 2f).coerceAtLeast(0f)
            overlay.y = (decor.height * 0.72f - cursorSize / 2f).coerceAtLeast(0f)
        }
        val activeOverlay = overlay
        activeOverlay.bringToFront()
        val decorLoc = IntArray(2)
        val targetLoc = IntArray(2)
        decor.getLocationOnScreen(decorLoc)
        targetView.getLocationOnScreen(targetLoc)
        val tx = (targetLoc[0] - decorLoc[0]) + targetView.width / 2f - cursorSize / 2f
        val ty = (targetLoc[1] - decorLoc[1]) + targetView.height / 2f - cursorSize / 2f
        val arrowImg = activeOverlay.findViewWithTag<ImageView>("arrow")
        val reticleView = activeOverlay.findViewWithTag<View>("reticle")
        activeOverlay.animate().cancel()
        activeOverlay.animate()
            .x(tx)
            .y(ty)
            .setDuration(260L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                arrowImg?.setImageResource(R.drawable.ic_smart_cursor_active)
                reticleView?.setBackgroundResource(R.drawable.bg_smart_reticle_active)
                arrowImg?.animate()?.scaleX(0.88f)?.scaleY(0.88f)?.setDuration(80L)?.start()
                activeOverlay.postDelayed({
                    if (!isFinishing && !isDestroyed) {
                        targetView.performClick()
                        onAfterClick?.invoke()
                        arrowImg?.setImageResource(R.drawable.ic_smart_cursor)
                        reticleView?.setBackgroundResource(R.drawable.bg_smart_reticle)
                        arrowImg?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(100L)?.start()
                    }
                }, 80L)
            }
            .start()
    }

    private fun showImgbbPrepBanner(done: Int, total: Int, statusText: String) {
        if (!::llGalleryImgbbBanner.isInitialized) return
        val pct = if (total > 0) ((done * 100) / total).coerceIn(0, 100) else 0
        llGalleryImgbbBanner.visibility = View.VISIBLE
        tvGalleryImgbbStatus.text = statusText
        tvGalleryImgbbPct.text = "$pct%"
        pbGalleryImgbb.progress = pct
    }

    private fun hideImgbbPrepBanner() {
        if (::llGalleryImgbbBanner.isInitialized) llGalleryImgbbBanner.visibility = View.GONE
    }

    private fun showCardContextMenu(position: Int, url: String) {
        val isSel = selectedUrls.contains(url)
        val actions = arrayOf(
            "معاينة الصورة مكبّرة",
            if (isSel) "إلغاء تحديد الصورة" else "تحديد الصورة",
            "رفع إلى ImgBB",
            "نسخ رابط الصورة",
            "فتح الرابط في المتصفح",
            "مشاركة رابط الصورة"
        )
        AlertDialog.Builder(this)
            .setTitle("خيارات الصورة No. ${originalIndexMap[url] ?: (position + 1)}")
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> openLightbox(position)
                    1 -> handleCardSelectOrRange(position, url)
                    2 -> runUnifiedImgbbUpload(listOf(url))
                    3 -> {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Image URL", url))
                        showGalleryNotice("تم نسخ رابط الصورة", 2200L)
                    }
                    4 -> {
                        val intent = Intent(this, BrowserActivity::class.java).apply {
                            putExtra(BrowserActivity.EXTRA_INITIAL_URL, url)
                            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                        startActivity(intent)
                    }
                    5 -> {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, url)
                        }
                        startActivity(Intent.createChooser(shareIntent, "مشاركة رابط الصورة"))
                    }
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun loadSavedGalleryPrefs() {
        val saved = AppSettingsStore.getGalleryPrefs(this)
        hideAdsAndIcons = saved.hideAdsAndIcons
        removeDuplicates = saved.removeDuplicates
        duplicateQualityMode = saved.duplicateQualityMode
        minWidthPx = saved.minWidthPx
        minHeightPx = saved.minHeightPx
        sortKey = saved.sortKey
        sortDirection = saved.sortDirection
        allowedExtensions.clear()
        allowedExtensions.addAll(saved.allowedExtensions)
        spanColumns = saved.spanColumns
        isStaggeredLayout = saved.isStaggeredLayout
        priorityMode = saved.priorityMode
        filenameRule = saved.filenameRule
        customPrefix = saved.customPrefix
        customStartNum = saved.customStartNum
        customZeroPad = saved.customZeroPad
        filenameTemplate = saved.filenameTemplate
    }

    private fun saveGalleryPrefs() {
        AppSettingsStore.saveGalleryPrefs(
            this,
            AppSettingsStore.GalleryPrefs(
                hideAdsAndIcons = hideAdsAndIcons,
                removeDuplicates = removeDuplicates,
                duplicateQualityMode = duplicateQualityMode,
                minWidthPx = minWidthPx,
                minHeightPx = minHeightPx,
                sortKey = sortKey,
                sortDirection = sortDirection,
                allowedExtensions = allowedExtensions.toList(),
                spanColumns = spanColumns,
                isStaggeredLayout = isStaggeredLayout,
                priorityMode = priorityMode,
                filenameRule = filenameRule,
                customPrefix = customPrefix,
                customStartNum = customStartNum,
                customZeroPad = customZeroPad,
                filenameTemplate = filenameTemplate
            )
        )
    }

    private fun syncFromLiveSession() {
        val incoming = AppSessionData.pendingImages.toList()
        if (incoming.size != allImages.size || incoming != allImages) {
            allImages = incoming
            allImages.forEachIndexed { idx, url ->
                if (!originalIndexMap.containsKey(url)) {
                    originalIndexMap[url] = idx + 1
                }
            }
        }
        rebuildVisibleList()
        updateStatsUi()
        updateDeepScanRingUi()
        maybeStartAutoSelectAndOpenOptions()
    }

    private fun isGalleryAiAutoFlowActive(): Boolean =
        autoSelectAndOpenOptionsPending ||
            autoSelectAndOpenOptionsStarted ||
            aiAutoSaveInProgress ||
            AppSessionData.aiAutoTaskRunning

    private fun refreshGalleryAiAutoButton() {
        if (!::btnGalleryAiAuto.isInitialized) return
        val galleryActive = isGalleryAiAutoFlowActive()
        val browserCleanerActive = AppSettingsStore.isAiAutoCleanEnabled(this)
        AppSessionData.galleryAiAutoActive = galleryActive
        AppSessionData.browserAiAutoActive = browserCleanerActive
        val active = galleryActive || browserCleanerActive || AppSessionData.aiAutoTaskRunning
        btnGalleryAiAuto.text = if (active) "AI AUTO ●" else "AI AUTO"
        btnGalleryAiAuto.setBackgroundResource(
            if (active) R.drawable.bg_ai_auto_pill_active else R.drawable.bg_ai_auto_pill
        )
        btnGalleryAiAuto.setTextColor(
            Color.parseColor(if (active) "#D1FAE5" else "#E0F2FE")
        )
        btnGalleryAiAuto.contentDescription = if (active) {
            "AI Auto مفعّل — اضغط لإيقافه"
        } else {
            "AI Auto متوقف — اضغط لتشغيله"
        }
        btnGalleryAiAuto.alpha = if (aiAutoSaveInProgress) 0.88f else 1.0f
    }

    private fun toggleGalleryAiAutoFlow() {
        if (aiAutoSaveInProgress) {
            showGalleryNotice(
                "جاري حفظ الصور؛ سيكمل AI Auto بعدها إلى Freeimage.",
                3200L,
                showSpinner = true
            )
            return
        }
        if (isGalleryAiAutoFlowActive()) {
            stopGalleryAiAutoFlow()
            showGalleryNotice("تم إيقاف AI Auto", 2200L)
            return
        }
        if (visibleImages.isEmpty() && !AppSessionData.isLiveScanning) {
            showGalleryNotice("لا توجد صور جاهزة لتشغيل AI Auto.", 2600L)
            return
        }

        autoSelectAndOpenOptionsPending = true
        autoSelectAndOpenOptionsStarted = false
        AppSessionData.aiAutoTaskRunning = true
        refreshGalleryAiAutoButton()
        maybeStartAutoSelectAndOpenOptions()
        if (AppSessionData.isLiveScanning) {
            showGalleryNotice("تم تشغيل AI Auto؛ ينتظر اكتمال تحميل الصور.", 3200L, showSpinner = true)
        }
    }

    private fun stopGalleryAiAutoFlow() {
        autoSelectAndOpenOptionsPending = false
        autoSelectAndOpenOptionsStarted = false
        aiAutoSaveInProgress = false
        AppSessionData.aiAutoTaskRunning = false
        AppSessionData.resetPendingFreeimageUpload()
        aiAutoWaitRunnable?.let { autoDownloadHandler.removeCallbacks(it) }
        aiAutoWaitRunnable = null
        humanAutoSelectionTask?.let { autoDownloadHandler.removeCallbacks(it) }
        humanAutoSelectionTask = null
        humanAutoSelectionRunning = false
        humanAutoSelectionTargets = emptyList()
        activeAutoNameEditor?.dismiss()
        activeAutoNameEditor = null
        pendingAutoKeyboardText = ""
        autoKeyboardTypingStarted = false
        KeyboardTapAccessibilityService.cancelTyping()
        hideAiTaskStrip()
        hideGalleryAiCursor(force = true)
        refreshGalleryAiAutoButton()
    }

    private fun finishGalleryAiAutoFlow() {
        autoSelectAndOpenOptionsPending = false
        autoSelectAndOpenOptionsStarted = false
        aiAutoSaveInProgress = false
        AppSessionData.aiAutoTaskRunning = false
        aiAutoWaitRunnable?.let { autoDownloadHandler.removeCallbacks(it) }
        aiAutoWaitRunnable = null
        humanAutoSelectionTask = null
        humanAutoSelectionRunning = false
        aiAutoFilenameEditorOpened = false
        aiAutoFilenameEditorPending = false
        hideAiTaskStrip()
        hideGalleryAiCursor(force = false)
        refreshGalleryAiAutoButton()
    }

    private fun humanPauseMillis(minMs: Long, maxMs: Long): Long =
        kotlin.random.Random.nextLong(minMs, maxMs + 1L)

    private fun startGalleryAiFabAnimation() {
        if (!::btnGalleryAiAuto.isInitialized) return
        btnGalleryAiAuto.post {
            if (isFinishing || isDestroyed) return@post
            galleryAiFabAnimators.forEach { it.cancel() }
            galleryAiFabAnimators.clear()

            val scaleX = ObjectAnimator.ofFloat(
                btnGalleryAiAuto, View.SCALE_X, 1.0f, 1.03f, 1.0f
            ).apply {
                duration = 2400L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                interpolator = AccelerateDecelerateInterpolator()
            }
            val scaleY = ObjectAnimator.ofFloat(
                btnGalleryAiAuto, View.SCALE_Y, 1.0f, 1.03f, 1.0f
            ).apply {
                duration = 2400L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                interpolator = AccelerateDecelerateInterpolator()
            }
            galleryAiFabAnimators.addAll(listOf(scaleX, scaleY))
            galleryAiFabAnimators.forEach { it.start() }
        }
    }

    private fun maybeStartAutoSelectAndOpenOptions() {
        if (!autoSelectAndOpenOptionsPending ||
            autoSelectAndOpenOptionsStarted ||
            AppSessionData.isLiveScanning
        ) return

        if (visibleImages.isEmpty()) {
            autoSelectAndOpenOptionsStarted = false
            autoSelectAndOpenOptionsPending = false
            refreshGalleryAiAutoButton()
            showGalleryNotice(
                "AI Auto: لم يتم العثور على صور قابلة للتحميل",
                3200L
            )
            return
        }

        autoSelectAndOpenOptionsStarted = true
        autoSelectAndOpenOptionsPending = false
        refreshGalleryAiAutoButton()
        val waitTask = Runnable {
            if (isFinishing || isDestroyed || !autoSelectAndOpenOptionsStarted) return@Runnable

            val preferredAiQuality = AppSettingsStore.getAiAutoQualityMode(this)
            priorityMode = "order"
            filenameRule = "custom"
            selectedFormat = "original"
            hideAdsAndIcons = true
            removeDuplicates = true
            duplicateQualityMode = preferredAiQuality

            AppSettingsStore.setDefaultFormat(this, selectedFormat)
            saveGalleryPrefs()

            val mergedCandidates = (AppSessionData.pendingPixivArtworkImageUrls + allImages).distinct()
            val probeCandidates = prefilterCandidatesForDimensionProbe(mergedCandidates, preferredAiQuality)
            awaitBatchDimensionsThenProceed(
                candidates = probeCandidates,
                preferOriginalWait = preferredAiQuality != "lowest"
            ) {
                if (isFinishing || isDestroyed || !autoSelectAndOpenOptionsStarted) return@awaitBatchDimensionsThenProceed

                val targets = filterCleanTargetsForAiAuto(mergedCandidates, preferredAiQuality)
                if (targets.isEmpty()) {
                    finishGalleryAiAutoFlow()
                    showGalleryNotice("AI Auto: لا توجد صور صالحة بعد تنقية الإعلانات والأيقونات", 3400L)
                    return@awaitBatchDimensionsThenProceed
                }

                rebuildVisibleList()
                visibleImages = targets
                selectedUrls.clear()
                adapter.notifyDataSetChanged()
                syncDedupeQuickBarUi()
                updateHeaderTitle()
                updateSelectionUi()
                updateStatsUi()
                val qualityBadge = if (preferredAiQuality == "lowest") "أقل جودة · توفير البيانات" else "أعلى جودة"
                showAiTaskStrip("تنقية الدفعة: ${targets.size} صورة ($qualityBadge)")

                tvTitle.text = "AI Auto: فحص الصور..."
                analyzePixivImageSet(targets) {
                    if (isFinishing || isDestroyed || !autoSelectAndOpenOptionsStarted) return@analyzePixivImageSet
                    startHumanAutoSelection(targets)
                }
            }
        }
        aiAutoWaitRunnable = waitTask
        autoDownloadHandler.postDelayed(waitTask, 900L)
    }

    private fun prefilterCandidatesForDimensionProbe(
        rawUrls: List<String>,
        qualityMode: String = AppSettingsStore.getAiAutoQualityMode(this)
    ): List<String> {
        val unique = rawUrls.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (unique.isEmpty()) return emptyList()
        val activeArtworkId = extractPixivArtworkId(pageUrl)
        val scoped = if (!activeArtworkId.isNullOrBlank()) {
            val exactArtwork = unique.filter { isPixivArtworkImageUrl(it, activeArtworkId) }
            if (exactArtwork.isNotEmpty()) {
                exactArtwork
            } else {
                val anyArtwork = unique.filter { isPixivArtworkImageUrl(it) }
                if (anyArtwork.isNotEmpty()) anyArtwork else unique
            }
        } else {
            unique
        }
        val cleaned = scoped.filterNot { isLikelyAdOrIcon(it) }
        val pool = if (cleaned.isNotEmpty()) cleaned else scoped
        // Data-saver mode: skip probing multi-MB img-original URLs and avoid square crops when regular preview exists
        val lightFiltered = if (qualityMode == "lowest") {
            val groups = pool.groupBy { getDuplicateGroupKey(it).ifEmpty { it } }
            groups.values.flatMap { bucket ->
                val uncroppedLight = bucket.filter { inferUrlQualityTier(it) in 2..3 && !isPixivSquareThumb(it) }
                val lighter = bucket.filter { inferUrlQualityTier(it) < 4 }
                when {
                    uncroppedLight.isNotEmpty() -> uncroppedLight
                    lighter.isNotEmpty() -> lighter
                    else -> bucket
                }
            }
        } else {
            pool
        }
        return lightFiltered.take(60)
    }

    private fun awaitBatchDimensionsThenProceed(
        candidates: List<String>,
        maxWaitMs: Long = 12000L,
        preferOriginalWait: Boolean = true,
        onReady: () -> Unit
    ) {
        if (candidates.isEmpty()) {
            onReady()
            return
        }

        val pendingToProbe = candidates.filter { url ->
            val dims = dimensionsMap[url]
            (dims == null || dims.first <= 0 || dims.second <= 0) && !failedUrls.contains(url)
        }
        if (pendingToProbe.isEmpty()) {
            onReady()
            return
        }

        // Reuse the same 480px cache key used by GalleryAdapter so zero redundant downloads occur.
        pendingToProbe.forEach { url ->
            ImageNetworkHelper.loadBitmapWithMeta(url, pageUrl, 480) { meta ->
                if (isFinishing || isDestroyed) return@loadBitmapWithMeta
                val bmp = meta?.bitmap
                if (bmp != null && meta != null) {
                    loadedUrls.add(url)
                    failedUrls.remove(url)
                    val trueW = if (meta.fullWidth > 0) meta.fullWidth else bmp.width
                    val trueH = if (meta.fullHeight > 0) meta.fullHeight else bmp.height
                    dimensionsMap[url] = Pair(trueW, trueH)
                    if (meta.sizeBytes > 0) sizeBytesMap[url] = meta.sizeBytes
                    if (meta.formatLabel.isNotBlank()) formatMap[url] = meta.formatLabel
                } else {
                    failedUrls.add(url)
                }
                updateStatsUi()
            }
        }

        val total = candidates.size
        val startMs = System.currentTimeMillis()
        var finished = false
        val poll = object : Runnable {
            override fun run() {
                if (finished || isFinishing || isDestroyed || !autoSelectAndOpenOptionsStarted) return
                val unresolved = candidates.filter { url ->
                    val dims = dimensionsMap[url]
                    (dims == null || dims.first <= 0 || dims.second <= 0) && !failedUrls.contains(url)
                }
                val resolved = total - unresolved.size
                val hasPendingOriginal = preferOriginalWait && unresolved.any { inferUrlQualityTier(it) >= 4 }
                val effectiveMaxWaitMs = if (hasPendingOriginal) maxOf(maxWaitMs, 20000L) else maxWaitMs
                val elapsed = System.currentTimeMillis() - startMs
                tvTitle.text = "تحميل: \u202A$resolved / $total\u202C"
                showAiTaskStrip("تجهيز الأبعاد... (\u202A$resolved / $total\u202C)")
                if (resolved >= total || elapsed >= effectiveMaxWaitMs) {
                    finished = true
                    aiAutoWaitRunnable = null
                    onReady()
                } else {
                    aiAutoWaitRunnable = this
                    autoDownloadHandler.postDelayed(this, 350L)
                }
            }
        }
        aiAutoWaitRunnable = poll
        autoDownloadHandler.post(poll)
    }

    private fun analyzePixivImageSet(
        galleryImageUrls: List<String>,
        onComplete: () -> Unit
    ) {
        val originalTitle = AppSessionData.pendingPixivOriginalTitle.ifBlank { pageTitle }
        val sourceUrl = AppSessionData.pendingPixivSourceUrl.ifBlank { pageUrl }
        val author = AppSessionData.pendingPixivAuthor
        val pixivTags = AppSessionData.pendingPixivOriginalTags
        val pixivPageImages = AppSessionData.pendingPixivArtworkImageUrls
        val completeImageSet = filterCleanTargetsForAiAuto(pixivPageImages + galleryImageUrls)

        if (completeImageSet.isEmpty()) {
            showGalleryNotice("لم تصل صور للتحليل من الصفحة", 3000L)
            aiSuggestedFilenamePrefix = ""
            onComplete()
            return
        }

        val cloudEnabled = OpenRouterVisionAnalyzer.isConfigured(this)
        showAiTaskStrip(
            if (cloudEnabled) {
                "OpenRouter AI يحلل ${completeImageSet.size} صورة..."
            } else {
                "تحليل محلي لـ ${completeImageSet.size} صورة (بدون مفتاح OpenRouter)"
            }
        )

        worker.execute {
            val visualResult = PixivVisualAnalyzer.analyze(
                context = this,
                imageUrls = completeImageSet,
                sourcePageUrl = sourceUrl
            ) { finished, total, _ ->
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        tvTitle.text = "تحليل محلي: \u202A$finished / $total\u202C"
                        showAiTaskStrip("التحليل المحلي الاحتياطي: \u202A$finished / $total\u202C")
                    }
                }
            }

            val cloudResult = if (cloudEnabled) {
                OpenRouterVisionAnalyzer.analyze(
                    context = this,
                    imageUrls = completeImageSet,
                    sourcePageUrl = sourceUrl,
                    sourceTitle = originalTitle,
                    pixivTags = pixivTags
                ) { finished, total ->
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            tvTitle.text = "AI سحابي: \u202A$finished / $total\u202C"
                            showAiTaskStrip("OpenRouter AI يحلل الصور: \u202A$finished / $total\u202C")
                        }
                    }
                }
            } else null

            val cloudTags = cloudResult?.tags.orEmpty()
            val visualTags = if (cloudTags.isNotEmpty()) cloudTags else visualResult.labels.map { it.text }
            val cleanVisionTags = PixivFoldersStore.extractEnglishOnlyTags(visualTags, 40)
                .ifEmpty { visualTags.take(40) }
            val cleanPixivSourceTags = PixivFoldersStore.extractEnglishOnlyTags(pixivTags, 40)
                .ifEmpty { pixivTags.take(40) }
            val mergedRawTags = (visualTags + pixivTags)
                .map { it.trim().removePrefix("#") }
                .filter { it.isNotBlank() }
                .distinct()
            val cleanTags = PixivFoldersStore.extractEnglishOnlyTags(mergedRawTags, 40)
                .ifEmpty { mergedRawTags.take(40) }

            val hasVisualAnalysis = cloudResult?.analyzedImages?.let { it > 0 }
                ?: (visualResult.analyzedCount > 0)
            val analyzedImageCount = cloudResult?.analyzedImages?.takeIf { it > 0 }
                ?: visualResult.analyzedCount

            val resolvedTitle = when {
                visualResult.analyzedCount > 0 ->
                    PixivVisualAnalyzer.buildSuggestedTitle(visualResult.labels, originalTitle)
                cloudTags.isNotEmpty() ->
                    PixivVisualAnalyzer.buildSuggestedTitle(
                        cloudTags.take(5).map { PixivVisualLabelScore(it.replace("_", " "), 1, 1f) },
                        originalTitle
                    )
                else -> originalTitle
            }.replace(Regex("\\s+"), " ").trim().take(80)

            val keyboardTitle = if (hasVisualAnalysis) {
                PixivVisualAnalyzer.toKeyboardSafeTitle(resolvedTitle)
            } else {
                ""
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread

                aiSuggestedPixivTitle = resolvedTitle
                aiSuggestedPixivTags = cleanTags
                aiVisionTags = cleanVisionTags
                pixivSourceTags = cleanPixivSourceTags
                aiVisionModel = cloudResult?.modelUsed.orEmpty()
                aiVisionError = cloudResult?.errorMessage.orEmpty()
                btnAiTags.visibility = if (cleanTags.isNotEmpty()) View.VISIBLE else View.GONE
                btnAiTags.contentDescription = "عرض الوسوم المستخرجة (" + cleanTags.size + ")"
                aiSuggestedFilenamePrefix = keyboardTitle
                aiAutoFilenameEditorPending = keyboardTitle.isNotBlank()
                aiAutoFilenameEditorOpened = false
                aiAutoTagsFileName = PixivFoldersStore.toSafeDirName(resolvedTitle).take(48) + "_tags.txt"

                AppSessionData.pendingPixivAnalyzedTitle = resolvedTitle
                AppSessionData.pendingPixivAnalyzedTags = cleanTags

                if (hasVisualAnalysis) {
                    PixivFoldersStore.saveOrUpdate(
                        context = this,
                        title = resolvedTitle,
                        tags = cleanTags,
                        sourceUrl = sourceUrl,
                        imageCount = analyzedImageCount,
                        author = author
                    )
                    val analysisLabel = if (cloudResult?.tags?.isNotEmpty() == true) {
                        "OpenRouter AI المجاني"
                    } else {
                        "التحليل المحلي"
                    }
                    val savedSamples = cloudResult?.savedTrainingSamples ?: 0
                    val sampleNote = if (savedSamples > 0) " · +$savedSamples عينة" else ""
                    showGalleryNotice(
                        "اكتمل ($analysisLabel): $analyzedImageCount/${visualResult.requestedCount} · ${cleanTags.size} وسم$sampleNote",
                        3400L,
                        showSpinner = false
                    )
                } else {
                    val reason = cloudResult?.errorMessage.orEmpty()
                    showGalleryNotice(
                        "تعذر التحليل البصري" + if (reason.isNotBlank()) " ($reason)" else " — سيتم استخدام بيانات Pixiv فقط",
                        3400L,
                        showSpinner = false
                    )
                }
                onComplete()
            }
        }
    }

    private fun startHumanAutoSelection(targets: List<String>) {
        if (targets.isEmpty() || humanAutoSelectionRunning) return

        humanAutoSelectionTargets = targets
        humanAutoSelectionIndex = 0
        humanAutoSelectionRunning = true
        selectedUrls.clear()
        btnSelectAll.isEnabled = false
        btnDownloadSelected.isEnabled = false
        tvTitle.text = "AI Auto: جاهز (${targets.size})"
        showAiTaskStrip("تحديد تدريجي لـ ${targets.size} صورة بفاصل بشري...")

        scheduleNextHumanAutoSelection(1800L)
    }

    private fun scheduleNextHumanAutoSelection(delayMs: Long) {
        humanAutoSelectionTask?.let { autoDownloadHandler.removeCallbacks(it) }
        val task = Runnable { runNextHumanAutoSelection() }
        humanAutoSelectionTask = task
        autoDownloadHandler.postDelayed(task, delayMs)
    }

    private fun runNextHumanAutoSelection() {
        if (!humanAutoSelectionRunning || isFinishing || isDestroyed) return

        val total = humanAutoSelectionTargets.size
        if (humanAutoSelectionIndex >= total) {
            finishHumanAutoSelection()
            return
        }

        val imageUrl = humanAutoSelectionTargets[humanAutoSelectionIndex]
        val position = visibleImages.indexOf(imageUrl)
        if (position < 0) {
            humanAutoSelectionIndex++
            tvTitle.text = "تخطي: \u202A$humanAutoSelectionIndex / $total\u202C"
            showAiTaskStrip("تخطي صورة غير ظاهرة (\u202A$humanAutoSelectionIndex / $total\u202C)")
            scheduleNextHumanAutoSelection(2200L)
            return
        }

        rvGallery.smoothScrollToPosition(position)
        var settleAttempts = 0
        val tapTask = object : Runnable {
            override fun run() {
                if (!humanAutoSelectionRunning || isFinishing || isDestroyed) return
                if (rvGallery.scrollState != RecyclerView.SCROLL_STATE_IDLE && settleAttempts < 5) {
                    settleAttempts++
                    humanAutoSelectionTask = this
                    autoDownloadHandler.postDelayed(this, 140L)
                    return
                }
                val currentPosition = visibleImages.indexOf(imageUrl)
                if (currentPosition < 0 || selectedUrls.contains(imageUrl)) {
                    humanAutoSelectionIndex++
                    tvTitle.text = "تحديد: \u202A$humanAutoSelectionIndex / $total\u202C"
                    showAiTaskStrip("AI Auto يحدد الصور... (\u202A$humanAutoSelectionIndex / $total\u202C)")
                    val humanPauseMs = 1800L + ((humanAutoSelectionIndex * 173L) % 601L)
                    scheduleNextHumanAutoSelection(humanPauseMs)
                    return
                }

                val holder = rvGallery.findViewHolderForAdapterPosition(currentPosition) as? GalleryViewHolder
                if (holder != null && holder.boundUrl == imageUrl) {
                    animateGalleryCursorTo(holder.ivThumb, "نقر · صورة رقم ${currentPosition + 1}", clicking = true, onArrived = {
                        if (!humanAutoSelectionRunning || isFinishing || isDestroyed) return@animateGalleryCursorTo
                        handleCardSelectOrRange(currentPosition, imageUrl)
                        humanAutoSelectionIndex++
                        tvTitle.text = "تحديد: \u202A$humanAutoSelectionIndex / $total\u202C"
                        showAiTaskStrip("AI Auto يحدد الصور... (\u202A$humanAutoSelectionIndex / $total\u202C)")
                        val humanPauseMs = 1500L + ((humanAutoSelectionIndex * 173L) % 601L)
                        scheduleNextHumanAutoSelection(humanPauseMs)
                    })
                } else if (settleAttempts < 8) {
                    settleAttempts++
                    rvGallery.scrollToPosition(currentPosition)
                    humanAutoSelectionTask = this
                    autoDownloadHandler.postDelayed(this, 180L)
                } else {
                    humanAutoSelectionIndex++
                    tvTitle.text = "تحديد: \u202A$humanAutoSelectionIndex / $total\u202C"
                    showAiTaskStrip("تعذر الوصول للصورة (\u202A$humanAutoSelectionIndex / $total\u202C)")
                    scheduleNextHumanAutoSelection(800L)
                }
            }
        }
        humanAutoSelectionTask = tapTask
        autoDownloadHandler.postDelayed(tapTask, 450L)
    }

    private fun finishHumanAutoSelection() {
        humanAutoSelectionRunning = false
        humanAutoSelectionTask = null
        btnSelectAll.isEnabled = true
        btnDownloadSelected.isEnabled = true
        updateSelectionUi()

        val targets = humanAutoSelectionTargets.filter { selectedUrls.contains(it) }
        tvTitle.text = "تم التحديد: ${targets.size}"
        showGalleryNotice(
            "تم تحديد ${targets.size} — فتح الخيارات...",
            2600L,
            showSpinner = true
        )

        animateGalleryCursorTo(
            btnDownloadSelected,
            "نقر · فتح خيارات التحميل",
            clicking = true,
            onArrived = {
                if (!isFinishing && !isDestroyed && targets.isNotEmpty()) {
                    hideAiTaskStrip()
                    showDownloadOptionsDialog(targets)
                }
            }
        )
    }

    private fun animateDeepRingTo(targetPct: Int, durationMs: Long = 260L, onDone: (() -> Unit)? = null) {
        val clampedUnits = targetPct.coerceIn(0, 100) * 10
        if (clampedUnits == deepRingTargetUnits && deepRingAnimator?.isRunning == true && onDone == null) {
            return
        }
        deepRingTargetUnits = clampedUnits
        deepRingAnimator?.cancel()
        val startUnits = deepRingDisplayedUnits
        if (startUnits == clampedUnits) {
            pbGalleryDeepRing.progress = clampedUnits
            tvGalleryDeepPct.text = "\u202A% ${clampedUnits / 10}\u202C"
            onDone?.invoke()
            return
        }
        deepRingAnimator = ValueAnimator.ofInt(startUnits, clampedUnits).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val value = anim.animatedValue as Int
                deepRingDisplayedUnits = value
                pbGalleryDeepRing.progress = value
                val shownPct = (value / 10).coerceIn(0, 100)
                tvGalleryDeepPct.text = "\u202A% $shownPct\u202C"
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }
                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled && !isFinishing && !isDestroyed) {
                        onDone?.invoke()
                    }
                }
            })
            start()
        }
    }

    private fun startDeepRingSmoothTicker() {
        if (deepRingTickerRunnable != null) return
        val ticker = object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed || !AppSessionData.isLiveScanning) {
                    deepRingTickerRunnable = null
                    return
                }
                val currentPct = (deepRingTargetUnits / 10).coerceIn(0, 100)
                val serverPct = AppSessionData.liveScanPct.coerceIn(0, 100)
                val nextTarget = when {
                    serverPct > currentPct -> serverPct
                    currentPct < 88 -> currentPct + if (currentPct < 30) 3 else 2
                    else -> currentPct
                }
                if (nextTarget > currentPct) {
                    animateDeepRingTo(nextTarget.coerceAtMost(92), 260L)
                }
                deepRingHandler.postDelayed(this, 260L)
            }
        }
        deepRingTickerRunnable = ticker
        deepRingHandler.postDelayed(ticker, 220L)
    }

    private fun stopDeepRingTicker() {
        deepRingTickerRunnable?.let { deepRingHandler.removeCallbacks(it) }
        deepRingTickerRunnable = null
    }

    private fun updateDeepScanRingUi() {
        val scanning = AppSessionData.isLiveScanning
        val pct = AppSessionData.liveScanPct.coerceIn(0, 100)
        if (scanning && pct < 100) {
            stopDeepRingTicker()
            deepRingHandler.removeCallbacksAndMessages(null)
            deepRingHiding = false
            deepScanOverlay.animate().cancel()
            deepScanOverlay.alpha = 1f
            if (deepScanOverlay.visibility != View.VISIBLE) {
                deepScanOverlay.visibility = View.VISIBLE
                deepRingDisplayedUnits = 0
                deepRingTargetUnits = 0
                pbGalleryDeepRing.progress = 0
                tvGalleryDeepPct.text = "\u202A% 0\u202C"
            }
            tvGalleryDeepLabel.text = "متعمق"
            val effectiveTarget = max(pct, deepRingTargetUnits / 10)
            val delta = abs(effectiveTarget - (deepRingDisplayedUnits / 10))
            val animDuration = (200L + delta * 10L).coerceIn(220L, 650L)
            animateDeepRingTo(effectiveTarget.coerceAtMost(99), animDuration)
            startDeepRingSmoothTicker()
        } else if (deepScanOverlay.visibility == View.VISIBLE && !deepRingHiding) {
            stopDeepRingTicker()
            deepRingHiding = true
            tvGalleryDeepLabel.text = "متعمق"
            val remaining = (100 - (deepRingDisplayedUnits / 10)).coerceAtLeast(0)
            val finishDuration = (200L + remaining * 6L).coerceIn(220L, 520L)
            animateDeepRingTo(100, finishDuration) {
                deepRingHandler.postDelayed({
                    if (isFinishing || isDestroyed || AppSessionData.isLiveScanning) return@postDelayed
                    deepScanOverlay.animate()
                        .alpha(0f)
                        .setDuration(220L)
                        .withEndAction {
                            if (!AppSessionData.isLiveScanning) {
                                deepScanOverlay.visibility = View.GONE
                                deepScanOverlay.alpha = 1f
                                deepRingDisplayedUnits = 0
                                deepRingTargetUnits = 0
                                deepRingHiding = false
                                updateStatsUi()
                            }
                        }
                        .start()
                }, if (visibleImages.isNotEmpty()) 220L else 340L)
            }
        } else if (!scanning && deepScanOverlay.visibility != View.VISIBLE) {
            stopDeepRingTicker()
            deepRingHiding = false
            updateStatsUi()
        }
    }

    private fun toggleRangeMode() {
        rangeMode = !rangeMode
        rangeAnchorIndex = null
        btnRangeSelect.setColorFilter(if (rangeMode) Color.parseColor("#38BDF8") else Color.parseColor("#E4E4E7"))
        if (rangeMode) {
            showGalleryNotice("وضع تحديد النطاق: اضغط أول صورة ثم آخر صورة", 2800L)
        }
        updateHeaderTitle()
    }

    private fun updateHeaderTitle() {
        if (rangeMode) {
            val cnt = selectedUrls.count { visibleImages.contains(it) }
            tvTitle.text = "تحديد النطاق: \u202A$cnt\u202C"
        } else {
            tvTitle.text = "تصفية: \u202A${visibleImages.size} / ${allImages.size}\u202C"
        }
    }

    private fun updateStatsUi() {
        tvStats.text = "تم تحميل ${loadedUrls.size} من ${allImages.size} صورة"
        if (failedUrls.isNotEmpty()) {
            tvRetryFailed.visibility = View.VISIBLE
            tvRetryFailed.text = "إعادة محاولة ${failedUrls.size} فاشلة"
        } else {
            tvRetryFailed.visibility = View.GONE
        }
        val stillLoading = allImages.isEmpty() ||
            (loadedUrls.size + failedUrls.size) < allImages.size ||
            AppSessionData.isLiveScanning
        val showStrip = stillLoading || failedUrls.isNotEmpty() ||
            (this::deepScanOverlay.isInitialized && deepScanOverlay.visibility == View.VISIBLE)
        if (::llGalleryStatsStrip.isInitialized) {
            llGalleryStatsStrip.visibility = if (showStrip) View.VISIBLE else View.GONE
        }
        if (::viewGalleryStatsDivider.isInitialized) {
            viewGalleryStatsDivider.visibility = if (showStrip) View.VISIBLE else View.GONE
        }
    }

    private fun inferExt(url: String): String {
        val probed = formatMap[url]
        if (!probed.isNullOrBlank()) return probed.lowercase(Locale.US)
        val clean = url.substringBefore("?").substringBefore("#").lowercase(Locale.US)
        return when {
            clean.endsWith(".png") -> "png"
            clean.endsWith(".webp") -> "webp"
            clean.endsWith(".gif") -> "gif"
            clean.endsWith(".avif") -> "avif"
            else -> "jpg"
        }
    }

    private fun formatSizeBytes(bytes: Int): String {
        if (bytes <= 0) return ""
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> "${Math.round(bytes / 1024.0)} KB"
            else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        }
    }

    private fun extractPixivArtworkId(rawUrl: String): String? {
        if (!rawUrl.contains("pixiv.net", ignoreCase = true)) return null
        return Regex("/artworks/(\\d+)", RegexOption.IGNORE_CASE).find(rawUrl)?.groupValues?.getOrNull(1)
    }

    private fun isPixivSquareThumb(rawUrl: String): Boolean {
        val low = rawUrl.lowercase(Locale.US)
        return low.contains("pximg.net") &&
            Regex("/(?:custom-thumb|c/\\d+x\\d+[^/]*)/|_(?:square|custom)\\d+\\.").containsMatchIn(low)
    }

    private fun isPixivArtworkImageUrl(rawUrl: String, requiredArtworkId: String? = null): Boolean {
        return try {
            val parsed = URL(rawUrl)
            val host = parsed.host.lowercase(Locale.US)
            val path = parsed.path.orEmpty()
            val isPixivCdn = host == "pximg.net" || host.endsWith(".pximg.net")
            if (!isPixivCdn) return false
            val idPattern = if (!requiredArtworkId.isNullOrBlank()) Regex.escape(requiredArtworkId) else "\\d+"
            Regex(
                "(?:^|/)${idPattern}_(?:p\\d+(?:_[a-z0-9]+)?|master\\d+|ugoira\\d+|square\\d+|custom\\d+)\\.(?:jpe?g|png|webp|gif|avif)$",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(path)
        } catch (_: Exception) {
            false
        }
    }

    private fun isLikelyAdOrIcon(url: String): Boolean {
        val low = url.lowercase(Locale.US)
        if (Regex("doubleclick|googlesyndication|adservice|adsystem|banner|adsense|sponsor|tracking|pixel|beacon|spacer|favicon|sprite|emoji|avatar_icon|badge_|logo_small|logo_|icon_|sticker|/stamp|/ads/|embed\\.pixiv\\.net|s\\.pximg\\.net|/common/images/|/user-profile/|source\\.pixiv\\.net").containsMatchIn(low)) {
            return true
        }
        val dims = dimensionsMap[url]
        if (dims != null && dims.first > 0 && dims.second > 0) {
            if (dims.first < 72 && dims.second < 72) return true
            val minSide = minOf(dims.first, dims.second)
            val maxSide = max(dims.first, dims.second)
            if (maxSide < 120) return true
            if (minSide > 0 && maxSide.toDouble() / minSide.toDouble() > 5.5 && minSide <= 130) return true
        }
        return false
    }

    private fun filterCleanTargetsForAiAuto(
        rawUrls: List<String>,
        qualityMode: String = AppSettingsStore.getAiAutoQualityMode(this)
    ): List<String> {
        val unique = rawUrls.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (unique.isEmpty()) return emptyList()
        val activeArtworkId = extractPixivArtworkId(pageUrl)

        val artworkOnly = if (!activeArtworkId.isNullOrBlank()) {
            val exactArtwork = unique.filter { isPixivArtworkImageUrl(it, activeArtworkId) }
            if (exactArtwork.isNotEmpty()) {
                exactArtwork
            } else {
                val strict = unique.filter { isPixivArtworkImageUrl(it) }
                if (strict.isNotEmpty()) strict else unique
            }
        } else {
            unique
        }

        val noJunk = artworkOnly.filterNot { isLikelyAdOrIcon(it) }
        val pool = if (noJunk.isNotEmpty()) noJunk else artworkOnly
        val (deduped, removedCount) = deduplicateUrls(pool, qualityMode)
        detectedDuplicateCount = removedCount
        return if (deduped.isNotEmpty()) deduped else pool
    }

    private fun extractUrlHost(url: String): String {
        return try {
            URL(url).host.lowercase(Locale.US)
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractUrlTokenChips(urls: List<String>, maxTokens: Int = 18): List<Pair<String, Int>> {
        val counts = linkedMapOf<String, MutableSet<String>>()
        for (raw in urls) {
            try {
                val parsed = URL(raw)
                val host = parsed.host.lowercase(Locale.US)
                if (host.isNotEmpty()) {
                    counts.getOrPut(host) { mutableSetOf() }.add(raw)
                }
                parsed.path.orEmpty()
                    .split('/')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && it.length <= 42 }
                    .forEach { seg ->
                        counts.getOrPut(seg) { mutableSetOf() }.add(raw)
                    }
            } catch (_: Exception) {
                // ignore invalid url
            }
        }
        return counts.entries
            .map { (token, set) -> token to set.size }
            .filter { it.second >= 2 || urls.size <= 4 }
            .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.lowercase(Locale.US) })
            .take(maxTokens)
    }

    private fun matchesUrlToken(rawUrl: String, token: String): Boolean {
        if (token.isBlank() || token == "ALL") return true
        return try {
            val parsed = URL(rawUrl)
            if (parsed.host.equals(token, ignoreCase = true)) return true
            parsed.path.orEmpty().split('/').any { it == token }
        } catch (_: Exception) {
            rawUrl.contains(token, ignoreCase = true)
        }
    }

    private fun sanitizeFilePart(raw: String, maxLen: Int = 48): String {
        val cleaned = raw.trim()
            .replace(Regex("[^\\w\\u0600-\\u06FF\\-.\\s]+"), "")
            .replace(Regex("\\s+"), "_")
            .trim('_', '-', '.')
        return cleaned.take(maxLen).ifBlank { "image" }
    }

    private fun getDuplicateGroupKey(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        return try {
            val parsed = URL(trimmed)
            val host = parsed.host.lowercase(Locale.US).removePrefix("www.")
            val path = parsed.path ?: ""
            if (host.endsWith("pximg.net") || host.endsWith("pixiv.net")) {
                val pageMatch = Regex("/(\\d{5,})_p(\\d+)(?:_[a-z0-9]+)?(?:\\.[a-z0-9]{2,5})?$", RegexOption.IGNORE_CASE).find(path)
                if (pageMatch != null) {
                    return "pixiv:${pageMatch.groupValues[1]}_p${pageMatch.groupValues[2]}"
                }
                val singleMatch = Regex("/(\\d{5,})_(?:ugoira\\d+|master\\d+|square\\d+|custom\\d+)(?:\\.[a-z0-9]{2,5})?$", RegexOption.IGNORE_CASE).find(path)
                if (singleMatch != null) {
                    return "pixiv:${singleMatch.groupValues[1]}_p0"
                }
                val query = parsed.query ?: ""
                val illustParam = Regex("(?:^|&)illust_id=(\\d{5,})(?:&|$)").find(query)
                if (illustParam != null) {
                    return "pixiv:${illustParam.groupValues[1]}_p0"
                }
            }
            val ignoredSegments = setOf(
                "c", "resize", "fit-in", "thumb", "thumbs", "thumbnail", "thumbnails",
                "small", "medium", "large", "original", "orig", "full", "preview",
                "master", "img-original", "img-master", "custom-thumb"
            )
            val segments = path.split('/').filter { it.isNotEmpty() }
            val cleaned = mutableListOf<String>()
            segments.forEachIndexed { idx, seg ->
                val lower = seg.lowercase(Locale.US)
                if (idx < segments.lastIndex) {
                    if (lower in ignoredSegments) return@forEachIndexed
                    if (Regex("^\\d{2,4}x\\d{2,4}(?:_[a-z0-9]+)*$").matches(lower)) return@forEachIndexed
                    cleaned.add(lower)
                } else {
                    var stem = lower.replace(Regex("\\.(?:jpe?g|png|webp|avif|gif|bmp)$"), "")
                    var prev = ""
                    while (stem.isNotEmpty() && stem != prev) {
                        prev = stem
                        stem = stem
                            .replace(Regex("[-_]\\d{2,4}x\\d{2,4}(?:_[a-z0-9]+)?$"), "")
                            .replace(Regex("[-_](?:thumb|thumbnail|small|sm|medium|med|md|large|lg|xl|xxl|orig|original|full|hd|sd|scaled|preview|mini|tiny|master\\d+|square\\d+|custom\\d+|\\d{2,4}w|\\d{2,4}h|\\d{2,4}p|@[234]x)$"), "")
                    }
                    cleaned.add(stem.ifEmpty { lower })
                }
            }
            val ignoredQueryKeys = setOf(
                "w", "width", "h", "height", "q", "quality", "size", "s", "dpr",
                "fit", "auto", "fm", "format", "name", "resize", "crop", "scale",
                "zoom", "v", "ver", "version", "t", "ts", "cb", "_r", "token", "sig", "expires"
            )
            val keptParams = (parsed.query ?: "")
                .split('&')
                .mapNotNull { pair ->
                    val eq = pair.indexOf('=')
                    if (eq <= 0) return@mapNotNull null
                    val k = pair.substring(0, eq).lowercase(Locale.US)
                    if (k in ignoredQueryKeys) null else "$k=${pair.substring(eq + 1).lowercase(Locale.US)}"
                }
                .sorted()
            val qPart = if (keptParams.isNotEmpty()) "?" + keptParams.joinToString("&") else ""
            "$host/${cleaned.joinToString("/")}$qPart"
        } catch (_: Exception) {
            trimmed.lowercase(Locale.US)
        }
    }

    private fun inferUrlQualityTier(rawUrl: String): Int {
        val lower = rawUrl.lowercase(Locale.US)
        if (Regex("img-original|[?&]name=orig\\b|[-_](?:orig|original|full)(?:\\.|[-_]|$)|/original/").containsMatchIn(lower)) return 4
        if (Regex("img-master|master1200|[?&]name=large\\b|[-_](?:large|scaled|hd)(?:\\.|$)").containsMatchIn(lower)) return 3
        if (Regex("/c/(?:1\\d{2}|2[0-9]{2})x|[?&]name=thumb\\b|[-_](?:mini|tiny|micro)(?:\\.|$)").containsMatchIn(lower)) return 0
        if (Regex("/c/\\d{3,4}x|embed\\.pixiv\\.net|[?&]name=small\\b|[-_](?:small|thumb|thumbnail|preview|square\\d+)(?:\\.|$)").containsMatchIn(lower)) return 1
        return 2
    }

    private fun compareDuplicateCandidates(a: String, b: String, mode: String): Int {
        val dA = dimensionsMap[a]
        val dB = dimensionsMap[b]
        val areaA = if (dA != null && dA.first > 0 && dA.second > 0) dA.first.toLong() * dA.second.toLong() else 0L
        val areaB = if (dB != null && dB.first > 0 && dB.second > 0) dB.first.toLong() * dB.second.toLong() else 0L
        val bytesA = (sizeBytesMap[a] ?: 0).toLong()
        val bytesB = (sizeBytesMap[b] ?: 0).toLong()
        val tierA = inferUrlQualityTier(a)
        val tierB = inferUrlQualityTier(b)

        return if (mode == "lowest") {
            val sqA = isPixivSquareThumb(a)
            val sqB = isPixivSquareThumb(b)
            if (sqA != sqB && (!sqA && tierA < 4 || !sqB && tierB < 4)) {
                return if (!sqA) -1 else 1
            }
            val effAreaA = if (areaA > 0L) areaA else Long.MAX_VALUE
            val effAreaB = if (areaB > 0L) areaB else Long.MAX_VALUE
            if (effAreaA != effAreaB) effAreaA.compareTo(effAreaB)
            else {
                val effBytesA = if (bytesA > 0L) bytesA else Long.MAX_VALUE
                val effBytesB = if (bytesB > 0L) bytesB else Long.MAX_VALUE
                if (effBytesA != effBytesB) effBytesA.compareTo(effBytesB)
                else tierA.compareTo(tierB)
            }
        } else {
            // Never let a smaller preview (e.g. master1200) beat an img-original URL simply
            // because the full-res original has not finished downloading its dimensions yet.
            if (tierA != tierB && (areaA == 0L || areaB == 0L) && (tierA >= 4 || tierB >= 4)) {
                tierB.compareTo(tierA)
            } else if (areaA != areaB) areaB.compareTo(areaA)
            else if (bytesA != bytesB) bytesB.compareTo(bytesA)
            else tierB.compareTo(tierA)
        }
    }

    private fun deduplicateUrls(urls: List<String>, mode: String): Pair<List<String>, Int> {
        val groups = linkedMapOf<String, MutableList<String>>()
        for (url in urls) {
            val key = getDuplicateGroupKey(url).ifEmpty { url }
            groups.getOrPut(key) { mutableListOf() }.add(url)
        }
        val winners = mutableListOf<String>()
        for (bucket in groups.values) {
            if (bucket.size == 1) {
                winners.add(bucket[0])
            } else {
                var best = bucket[0]
                for (i in 1 until bucket.size) {
                    if (compareDuplicateCandidates(bucket[i], best, mode) < 0) {
                        best = bucket[i]
                    }
                }
                winners.add(best)
            }
        }
        return Pair(winners, max(0, urls.size - winners.size))
    }

    private fun syncDedupeQuickBarUi() {
        if (swGalleryDedupe.isChecked != removeDuplicates) {
            swGalleryDedupe.isChecked = removeDuplicates
        }
        tvGalleryDedupeCount.text = if (detectedDuplicateCount > 0) "($detectedDuplicateCount)" else ""
        tvGalleryDedupeCount.setTextColor(Color.parseColor(if (removeDuplicates) "#38BDF8" else "#A1A1AA"))
        val bestActive = removeDuplicates && duplicateQualityMode != "lowest"
        val lowestActive = removeDuplicates && duplicateQualityMode == "lowest"
        btnGalleryDedupeBest.setBackgroundResource(
            if (bestActive) R.drawable.bg_dedupe_seg_best_active else android.R.color.transparent
        )
        btnGalleryDedupeLowest.setBackgroundResource(
            if (lowestActive) R.drawable.bg_dedupe_seg_lowest_active else android.R.color.transparent
        )
        btnGalleryDedupeBest.setTextColor(Color.parseColor(if (bestActive) "#FFFFFF" else "#D4D4D8"))
        btnGalleryDedupeLowest.setTextColor(Color.parseColor(if (lowestActive) "#FFFFFF" else "#D4D4D8"))
        btnGalleryDedupeBest.alpha = if (removeDuplicates) 1.0f else 0.65f
        btnGalleryDedupeLowest.alpha = if (removeDuplicates) 1.0f else 0.65f
    }

    private fun rebuildVisibleList() {
        val activeArtworkId = extractPixivArtworkId(pageUrl)
        val hasExactArtwork = !activeArtworkId.isNullOrBlank() &&
            allImages.any { isPixivArtworkImageUrl(it, activeArtworkId) }

        val filtered = allImages.filter { url ->
            if (!activeArtworkId.isNullOrBlank()) {
                val matchesArtwork = if (hasExactArtwork) {
                    isPixivArtworkImageUrl(url, activeArtworkId)
                } else {
                    isPixivArtworkImageUrl(url)
                }
                if (!matchesArtwork) return@filter false
            }
            if (hideAdsAndIcons && isLikelyAdOrIcon(url)) return@filter false
            val dims = dimensionsMap[url]
            if (dims != null) {
                if (minWidthPx > 0 && dims.first < minWidthPx) return@filter false
                if (minHeightPx > 0 && dims.second < minHeightPx) return@filter false
            }
            if (!matchesUrlToken(url, activeUrlToken)) {
                return@filter false
            }
            val ext = inferExt(url)
            if (allowedExtensions.isNotEmpty() && !allowedExtensions.contains(ext)) {
                return@filter false
            }
            true
        }

        val (dedupedList, removedDupes) = deduplicateUrls(filtered, duplicateQualityMode)
        detectedDuplicateCount = removedDupes
        val afterDedupe = if (removeDuplicates) dedupedList else filtered

        val sorted = when (sortKey) {
            "order1" -> afterDedupe.sortedBy { originalIndexMap[it] ?: 0 }
            "order2" -> afterDedupe.sortedWith(compareByDescending<String> {
                val d = dimensionsMap[it]
                if (d != null) d.first.toLong() * d.second.toLong() else -1L
            }.thenBy { originalIndexMap[it] ?: 0 })
            "area" -> afterDedupe.sortedBy {
                val d = dimensionsMap[it]
                if (d != null) d.first * d.second else 0
            }
            "bytes" -> afterDedupe.sortedBy { sizeBytesMap[it] ?: 0 }
            "width" -> afterDedupe.sortedBy { dimensionsMap[it]?.first ?: 0 }
            "height" -> afterDedupe.sortedBy { dimensionsMap[it]?.second ?: 0 }
            "url" -> afterDedupe.sortedBy { it.lowercase(Locale.US) }
            "format" -> afterDedupe.sortedBy { inferExt(it) }
            else -> afterDedupe
        }

        visibleImages = if (sortDirection == "desc") sorted.reversed() else sorted
        syncDedupeQuickBarUi()
        updateHeaderTitle()
        adapter.notifyDataSetChanged()
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        val count = selectedUrls.count { visibleImages.contains(it) }
        btnDownloadSelected.text = if (count > 0) {
            "خيارات التحميل ($count)"
        } else {
            "تحميل الكل (${visibleImages.size})"
        }
        btnSelectAll.text = if (visibleImages.isNotEmpty() && visibleImages.all { selectedUrls.contains(it) }) {
            "إلغاء الكل"
        } else {
            "تحديد الكل"
        }
        updateHeaderTitle()
    }

    private fun showOverflowMenu(anchor: View) {
        val content = LayoutInflater.from(this).inflate(R.layout.popup_gallery_menu, null)
        val widthPx = (235f * resources.displayMetrics.density).toInt()
        val popup = PopupWindow(content, widthPx, ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = 16f * resources.displayMetrics.density
        }

        val allSel = visibleImages.isNotEmpty() && visibleImages.all { selectedUrls.contains(it) }
        val tvSelectAll = content.findViewById<TextView>(R.id.tvMenuSelectAll)
        val tvRange = content.findViewById<TextView>(R.id.tvMenuRangeMode)
        val ivLayoutIcon = content.findViewById<ImageView>(R.id.ivMenuLayoutIcon)
        val tvLayout = content.findViewById<TextView>(R.id.tvMenuLayoutToggle)
        val tvColSize = content.findViewById<TextView>(R.id.tvMenuColumnSize)
        val colRow = content.findViewById<LinearLayout>(R.id.rowMenuColumnOptions)

        tvSelectAll.text = if (allSel) "إلغاء تحديد الكل" else "تحديد الكل"
        tvRange.text = if (rangeMode) "إنهاء تحديد النطاق" else "وضع تحديد النطاق"
        ivLayoutIcon.setImageResource(if (isStaggeredLayout) R.drawable.ic_layout_grid else R.drawable.ic_layout_staggered)
        tvLayout.text = if (isStaggeredLayout) "شبكة" else "متدرج"
        tvColSize.text = "حجم العمود ($spanColumns)"

        val colButtons = listOf(
            2 to content.findViewById<Button>(R.id.btnColOpt2),
            3 to content.findViewById<Button>(R.id.btnColOpt3),
            4 to content.findViewById<Button>(R.id.btnColOpt4),
            5 to content.findViewById<Button>(R.id.btnColOpt5)
        )
        fun refreshColChips() {
            colButtons.forEach { (cols, btn) ->
                btn.setBackgroundResource(if (spanColumns == cols) R.drawable.bg_active_chip else R.drawable.bg_dark_chip)
            }
        }
        refreshColChips()

        content.findViewById<View>(R.id.rowMenuSelectAll).setOnClickListener {
            popup.dismiss()
            btnSelectAll.performClick()
        }
        content.findViewById<View>(R.id.rowMenuRangeMode).setOnClickListener {
            popup.dismiss()
            toggleRangeMode()
        }
        content.findViewById<View>(R.id.rowMenuLayoutToggle).setOnClickListener {
            popup.dismiss()
            isStaggeredLayout = !isStaggeredLayout
            saveGalleryPrefs()
            applyGalleryLayoutManager()
        }
        content.findViewById<View>(R.id.rowMenuColumnSize).setOnClickListener {
            colRow.visibility = if (colRow.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        colButtons.forEach { (cols, btn) ->
            btn.setOnClickListener {
                popup.dismiss()
                setGridColumns(cols)
            }
        }
        content.findViewById<View>(R.id.rowMenuReportUrl).setOnClickListener {
            popup.dismiss()
            showReportUrlDialog()
        }
        val tvMenuAiAuto = content.findViewById<TextView>(R.id.tvMenuAiAuto)
        val aiActive = AppSessionData.galleryAiAutoActive || AppSessionData.aiAutoTaskRunning
        tvMenuAiAuto.text = if (aiActive) "AI Auto (مفعّل — اضغط لإدارة)" else "تشغيل AI Auto"
        content.findViewById<View>(R.id.rowMenuAiAuto).setOnClickListener {
            popup.dismiss()
            toggleGalleryAiAutoFlow()
        }
        content.findViewById<View>(R.id.rowMenuDownloadZip).setOnClickListener {
            popup.dismiss()
            findViewById<Button>(R.id.btnDownloadZip).performClick()
        }
        val rowMenuKeyboardTyping = content.findViewById<View>(R.id.rowMenuKeyboardTyping)
        val tvMenuKeyboardTyping = content.findViewById<TextView>(R.id.tvMenuKeyboardTyping)
        fun refreshMenuKeyboardLabel() {
            val kbOn = AppSettingsStore.isKeyboardTypingEnabled(this)
            tvMenuKeyboardTyping?.text = if (kbOn) {
                "الكتابة بالكيبورد: مفعّل"
            } else {
                "الكتابة بالكيبورد: مقفول (بدون كيبورد)"
            }
            tvMenuKeyboardTyping?.setTextColor(
                Color.parseColor(if (kbOn) "#6EE7B7" else "#D4D4D8")
            )
        }
        refreshMenuKeyboardLabel()
        rowMenuKeyboardTyping?.setOnClickListener {
            val next = !AppSettingsStore.isKeyboardTypingEnabled(this)
            AppSettingsStore.setKeyboardTypingEnabled(this, next)
            refreshMenuKeyboardLabel()
            showGalleryNotice(
                if (next) "تم تفعيل الكتابة بالكيبورد" else "تم قفل الكتابة بالكيبورد (بدون كيبورد)",
                2200L
            )
        }

        val rowMenuAiTags = content.findViewById<View>(R.id.rowMenuAiTags)
        rowMenuAiTags.visibility = if (btnAiTags.visibility == View.VISIBLE) View.VISIBLE else View.GONE
        rowMenuAiTags.setOnClickListener {
            popup.dismiss()
            showAiSuggestedTagsDialog()
        }

        popup.showAsDropDown(anchor, 0, (6f * resources.displayMetrics.density).toInt())
    }

    private fun applyGalleryLayoutManager() {
        rvGallery.layoutManager = if (isStaggeredLayout) {
            StaggeredGridLayoutManager(spanColumns, StaggeredGridLayoutManager.VERTICAL)
        } else {
            GridLayoutManager(this, spanColumns)
        }
        adapter.notifyDataSetChanged()
    }

    private fun setGridColumns(cols: Int) {
        spanColumns = cols
        saveGalleryPrefs()
        applyGalleryLayoutManager()
    }

    private fun showReportUrlDialog() {
        val summary = "الرابط: $pageUrl\nعدد الصور المكتشفة: ${allImages.size}\nالفاشلة: ${failedUrls.size}"
        AlertDialog.Builder(this)
            .setTitle("الإبلاغ عن الرابط")
            .setMessage(summary)
            .setPositiveButton("نسخ التقرير") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Ofoq Report", summary))
                Toast.makeText(this, "تم نسخ تقرير الصفحة", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun showFilterBottomDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_gallery_filter)
        dialog.window?.apply {
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
        }

        val swHideAds = dialog.findViewById<Switch>(R.id.swHideAds)
        val tvAdsHiddenCount = dialog.findViewById<TextView>(R.id.tvAdsHiddenCount)
        val swFilterDedupe = dialog.findViewById<Switch>(R.id.swFilterDedupe)
        val tvFilterDedupeCount = dialog.findViewById<TextView>(R.id.tvFilterDedupeCount)
        val btnFilterDedupeBest = dialog.findViewById<Button>(R.id.btnFilterDedupeBest)
        val btnFilterDedupeLowest = dialog.findViewById<Button>(R.id.btnFilterDedupeLowest)
        val btnAsc = dialog.findViewById<Button>(R.id.btnSortAsc)
        val btnDesc = dialog.findViewById<Button>(R.id.btnSortDesc)
        val seekW = dialog.findViewById<SeekBar>(R.id.seekMinWidth)
        val seekH = dialog.findViewById<SeekBar>(R.id.seekMinHeight)
        val tvW = dialog.findViewById<TextView>(R.id.tvMinWidthVal)
        val tvH = dialog.findViewById<TextView>(R.id.tvMinHeightVal)
        val llTokens = dialog.findViewById<LinearLayout>(R.id.llUrlTokens)

        val sortButtons = listOf(
            "order1" to dialog.findViewById<Button>(R.id.btnSortOrder1),
            "order2" to dialog.findViewById<Button>(R.id.btnSortOrder2),
            "area" to dialog.findViewById<Button>(R.id.btnSortArea),
            "bytes" to dialog.findViewById<Button>(R.id.btnSortBytes),
            "url" to dialog.findViewById<Button>(R.id.btnSortUrl),
            "format" to dialog.findViewById<Button>(R.id.btnSortFormat),
            "width" to dialog.findViewById<Button>(R.id.btnSortWidth),
            "height" to dialog.findViewById<Button>(R.id.btnSortHeight)
        )

        val extButtons = listOf(
            "jpg" to dialog.findViewById<Button>(R.id.btnExtJpg),
            "png" to dialog.findViewById<Button>(R.id.btnExtPng),
            "webp" to dialog.findViewById<Button>(R.id.btnExtWebp),
            "gif" to dialog.findViewById<Button>(R.id.btnExtGif),
            "avif" to dialog.findViewById<Button>(R.id.btnExtAvif)
        )

        val btnApplyFilter = dialog.findViewById<Button>(R.id.btnFilterApply)

        fun computeFilteredPool(includeExtensions: Boolean): List<String> {
            return allImages.filter { url ->
                if (hideAdsAndIcons && isLikelyAdOrIcon(url)) return@filter false
                val dims = dimensionsMap[url]
                if (dims != null) {
                    if (minWidthPx > 0 && dims.first < minWidthPx) return@filter false
                    if (minHeightPx > 0 && dims.second < minHeightPx) return@filter false
                }
                if (!matchesUrlToken(url, activeUrlToken)) return@filter false
                if (includeExtensions && allowedExtensions.isNotEmpty() && !allowedExtensions.contains(inferExt(url))) {
                    return@filter false
                }
                true
            }
        }

        fun refreshDialogControls() {
            val hiddenEstimate = allImages.count { isLikelyAdOrIcon(it) }
            val preExtPool = computeFilteredPool(includeExtensions = false)
            val filteredPool = computeFilteredPool(includeExtensions = true)
            val (dedupedPool, dupeEstimate) = deduplicateUrls(filteredPool, duplicateQualityMode)
            detectedDuplicateCount = dupeEstimate
            val finalMatchCount = if (removeDuplicates) dedupedPool.size else filteredPool.size
            btnApplyFilter.text = "تطبيق التصفية ($finalMatchCount)"

            swHideAds.isChecked = hideAdsAndIcons
            tvAdsHiddenCount.text = "($hiddenEstimate)"
            swFilterDedupe.isChecked = removeDuplicates
            tvFilterDedupeCount.text = "($dupeEstimate)"
            val bestActive = removeDuplicates && duplicateQualityMode != "lowest"
            val lowestActive = removeDuplicates && duplicateQualityMode == "lowest"
            btnFilterDedupeBest.setBackgroundResource(if (bestActive) R.drawable.bg_teal_chip else R.drawable.bg_dark_chip)
            btnFilterDedupeLowest.setBackgroundResource(if (lowestActive) R.drawable.bg_teal_chip else R.drawable.bg_dark_chip)
            btnAsc.setBackgroundResource(if (sortDirection == "asc") R.drawable.bg_teal_chip else R.drawable.bg_dark_chip)
            btnDesc.setBackgroundResource(if (sortDirection == "desc") R.drawable.bg_teal_chip else R.drawable.bg_dark_chip)
            sortButtons.forEach { (k, b) ->
                b.setBackgroundResource(if (sortKey == k) R.drawable.bg_teal_chip else R.drawable.bg_dark_chip)
            }
            seekW.progress = minWidthPx
            seekH.progress = minHeightPx
            tvW.text = "${minWidthPx}px"
            tvH.text = "${minHeightPx}px"
            extButtons.forEach { (ext, b) ->
                val count = preExtPool.count { inferExt(it) == ext }
                b.text = "${ext.uppercase(Locale.US)}($count)"
                val active = allowedExtensions.contains(ext)
                b.setBackgroundResource(if (active) R.drawable.bg_teal_chip else R.drawable.bg_dark_chip)
            }
        }

        val tokenChips = extractUrlTokenChips(allImages, maxTokens = 18)
        fun buildTokenChips() {
            llTokens.removeAllViews()
            val chipMargin = (4f * resources.displayMetrics.density).toInt()
            val allChip = Button(this).apply {
                text = "الكل (${allImages.size})"
                textSize = 11f
                isAllCaps = false
                setTextColor(Color.WHITE)
                setBackgroundResource(if (activeUrlToken == "ALL") R.drawable.bg_teal_chip else R.drawable.bg_dark_chip)
                setOnClickListener {
                    activeUrlToken = "ALL"
                    buildTokenChips()
                    refreshDialogControls()
                }
            }
            llTokens.addView(allChip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, (34f * resources.displayMetrics.density).toInt()
            ).apply { marginEnd = chipMargin })
            tokenChips.forEach { (token, cnt) ->
                val chip = Button(this).apply {
                    text = "($cnt) $token"
                    textSize = 11f
                    isAllCaps = false
                    setTextColor(Color.WHITE)
                    setBackgroundResource(if (activeUrlToken == token) R.drawable.bg_teal_chip else R.drawable.bg_dark_chip)
                    setOnClickListener {
                        activeUrlToken = if (activeUrlToken == token) "ALL" else token
                        buildTokenChips()
                        refreshDialogControls()
                    }
                }
                llTokens.addView(chip, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, (34f * resources.displayMetrics.density).toInt()
                ).apply { marginEnd = chipMargin })
            }
        }

        swHideAds.setOnCheckedChangeListener { _, isChecked ->
            hideAdsAndIcons = isChecked
            saveGalleryPrefs()
            refreshDialogControls()
        }
        swFilterDedupe.setOnCheckedChangeListener { _, isChecked ->
            removeDuplicates = isChecked
            saveGalleryPrefs()
            refreshDialogControls()
        }
        btnFilterDedupeBest.setOnClickListener {
            removeDuplicates = true
            duplicateQualityMode = "best"
            saveGalleryPrefs()
            refreshDialogControls()
        }
        btnFilterDedupeLowest.setOnClickListener {
            removeDuplicates = true
            duplicateQualityMode = "lowest"
            saveGalleryPrefs()
            refreshDialogControls()
        }
        btnAsc.setOnClickListener { sortDirection = "asc"; saveGalleryPrefs(); refreshDialogControls() }
        btnDesc.setOnClickListener { sortDirection = "desc"; saveGalleryPrefs(); refreshDialogControls() }
        sortButtons.forEach { (k, b) ->
            b.setOnClickListener { sortKey = k; saveGalleryPrefs(); refreshDialogControls() }
        }
        extButtons.forEach { (ext, b) ->
            b.setOnClickListener {
                if (allowedExtensions.contains(ext)) {
                    if (allowedExtensions.size > 1) allowedExtensions.remove(ext)
                } else {
                    allowedExtensions.add(ext)
                }
                saveGalleryPrefs()
                refreshDialogControls()
            }
        }
        seekW.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                minWidthPx = (p / 20) * 20
                tvW.text = "${minWidthPx}px"
                if (fromUser) refreshDialogControls()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) { saveGalleryPrefs() }
        })
        seekH.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                minHeightPx = (p / 20) * 20
                tvH.text = "${minHeightPx}px"
                if (fromUser) refreshDialogControls()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) { saveGalleryPrefs() }
        })

        dialog.findViewById<Button>(R.id.btnFilterReset).setOnClickListener {
            hideAdsAndIcons = false
            removeDuplicates = false
            duplicateQualityMode = "best"
            minWidthPx = 0
            minHeightPx = 0
            sortKey = "order2"
            sortDirection = "asc"
            activeUrlToken = "ALL"
            allowedExtensions.clear()
            allowedExtensions.addAll(listOf("jpg", "png", "webp", "gif", "avif"))
            saveGalleryPrefs()
            buildTokenChips()
            refreshDialogControls()
        }

        dialog.setOnDismissListener {
            saveGalleryPrefs()
            rebuildVisibleList()
        }

        dialog.findViewById<ImageButton>(R.id.btnFilterClose).setOnClickListener { dialog.dismiss() }
        dialog.findViewById<Button>(R.id.btnFilterApply).setOnClickListener {
            saveGalleryPrefs()
            dialog.dismiss()
        }

        buildTokenChips()
        refreshDialogControls()
        dialog.show()
    }

    private fun renderTemplateBaseName(
        patternInput: String,
        url: String,
        positionIndex: Int,
        nowDate: Date = Date()
    ): String {
        val dateOnly = SimpleDateFormat("yyyyMMdd", Locale.US).format(nowDate)
        val timeOnly = SimpleDateFormat("HHmmss", Locale.US).format(nowDate)
        val nVal = customStartNum + positionIndex
        val nStr = if (customZeroPad) nVal.toString().padStart(3, '0') else nVal.toString()
        val origRaw = url.substringBefore("?").substringAfterLast("/").substringBeforeLast(".").ifBlank { "img_$nVal" }
        val orig = sanitizeFilePart(origRaw, 64)
        val host = extractUrlHost(url).ifBlank { "site" }
        val titlePart = sanitizeFilePart(pageTitle.ifBlank { host }, 36)
        val rendered = patternInput.trim().ifEmpty { "{site}_{date}_{n}" }
            .replace("{site}", host, ignoreCase = true)
            .replace("{date}", dateOnly, ignoreCase = true)
            .replace("{time}", timeOnly, ignoreCase = true)
            .replace("{n}", nStr, ignoreCase = true)
            .replace("{num}", nStr, ignoreCase = true)
            .replace("{orig}", orig, ignoreCase = true)
            .replace("{title}", titlePart, ignoreCase = true)
        return sanitizeFilePart(rendered, 80)
    }

    private fun buildFormattedBaseName(url: String, positionIndex: Int): String {
        val nowDate = Date()
        val nowStamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(nowDate)
        val nVal = customStartNum + positionIndex
        val orig = sanitizeFilePart(
            url.substringBefore("?").substringAfterLast("/").substringBeforeLast(".").ifBlank { "img_$nVal" },
            64
        )

        return when (filenameRule) {
            "original" -> orig
            "custom" -> {
                val nStr = if (customZeroPad) nVal.toString().padStart(3, '0') else nVal.toString()
                "${sanitizeFilePart(customPrefix.ifBlank { "prefix" }, 40)}${nStr}"
            }
            "template" -> renderTemplateBaseName(filenameTemplate, url, positionIndex, nowDate)
            else -> "${nowStamp}${positionIndex + 1}"
        }
    }

    private fun showDownloadOptionsDialog(targets: List<String>) {
        hideAiTaskStrip()
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_download_options)
        dialog.window?.apply {
            val maxHeight = (resources.displayMetrics.heightPixels * 0.88f).toInt()
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, maxHeight)
            setGravity(Gravity.BOTTOM)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }

        dialog.findViewById<TextView>(R.id.tvOptionsTargetCount)?.text = "${targets.size} صورة"

        val rowOrder = dialog.findViewById<View>(R.id.rowPriorityOrder)
        val rowSpeed = dialog.findViewById<View>(R.id.rowPrioritySpeed)
        val rowDef = dialog.findViewById<View>(R.id.rowNameDefault)
        val rowOrig = dialog.findViewById<View>(R.id.rowNameOriginal)
        val rowCustom = dialog.findViewById<View>(R.id.rowNameCustom)
        val rowTemplate = dialog.findViewById<View>(R.id.rowNameTemplate)

        val rowExtOrig = dialog.findViewById<View>(R.id.rowExtOriginal)
        val rowExtJpg = dialog.findViewById<View>(R.id.rowExtJpg)
        val rowExtPng = dialog.findViewById<View>(R.id.rowExtPng)
        val rowExtWebp = dialog.findViewById<View>(R.id.rowExtWebp)

        val ivRadioOrder = dialog.findViewById<ImageView>(R.id.ivRadioPriorityOrder)
        val ivRadioSpeed = dialog.findViewById<ImageView>(R.id.ivRadioPrioritySpeed)
        val ivRadioDef = dialog.findViewById<ImageView>(R.id.ivRadioNameDefault)
        val ivRadioOrig = dialog.findViewById<ImageView>(R.id.ivRadioNameOriginal)
        val ivRadioCustom = dialog.findViewById<ImageView>(R.id.ivRadioNameCustom)
        val ivRadioTemplate = dialog.findViewById<ImageView>(R.id.ivRadioNameTemplate)

        val ivRadioExtOrig = dialog.findViewById<ImageView>(R.id.ivRadioExtOriginal)
        val ivRadioExtJpg = dialog.findViewById<ImageView>(R.id.ivRadioExtJpg)
        val ivRadioExtPng = dialog.findViewById<ImageView>(R.id.ivRadioExtPng)
        val ivRadioExtWebp = dialog.findViewById<ImageView>(R.id.ivRadioExtWebp)

        val tvPrevDef = dialog.findViewById<TextView>(R.id.tvPreviewDefault)
        val tvPrevOrig = dialog.findViewById<TextView>(R.id.tvPreviewOriginal)
        val tvPrevCustom = dialog.findViewById<TextView>(R.id.tvPreviewCustom)
        val tvPrevTemplate = dialog.findViewById<TextView>(R.id.tvPreviewTemplate)

        fun setOptionRowState(row: View, radio: ImageView, selected: Boolean, highlightCard: Boolean = true) {
            radio.setImageResource(
                if (selected) R.drawable.bg_radio_selected else R.drawable.bg_radio_unselected
            )
            if (highlightCard) {
                if (selected) {
                    row.setBackgroundResource(R.drawable.bg_options_row_selected)
                } else {
                    row.setBackgroundColor(Color.TRANSPARENT)
                }
            }
        }

        fun refreshOptionPreviews() {
            val sampleUrl = targets.firstOrNull() ?: "https://i.pximg.net/p0_master1200.jpg"
            val extLabel = if (selectedFormat == "original") inferExt(sampleUrl) else if (selectedFormat == "jpeg") "jpg" else selectedFormat
            val stamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date())
            val nStr = if (customZeroPad) customStartNum.toString().padStart(3, '0') else customStartNum.toString()
            tvPrevDef.text = "${stamp}1.$extLabel"
            tvPrevOrig.text = sampleUrl.substringBefore("?").substringAfterLast("/").ifBlank { "image.$extLabel" }
            tvPrevCustom.text = "${sanitizeFilePart(customPrefix.ifBlank { "prefix" }, 40)}${nStr}.$extLabel"
            tvPrevTemplate.text = renderTemplateBaseName(filenameTemplate, sampleUrl, 0) + ".$extLabel"

            setOptionRowState(rowOrder, ivRadioOrder, priorityMode == "order", highlightCard = false)
            setOptionRowState(rowSpeed, ivRadioSpeed, priorityMode == "speed", highlightCard = false)

            setOptionRowState(rowDef, ivRadioDef, filenameRule == "default", highlightCard = true)
            setOptionRowState(rowOrig, ivRadioOrig, filenameRule == "original", highlightCard = true)
            setOptionRowState(rowCustom, ivRadioCustom, filenameRule == "custom", highlightCard = true)
            setOptionRowState(rowTemplate, ivRadioTemplate, filenameRule == "template", highlightCard = true)

            setOptionRowState(rowExtOrig, ivRadioExtOrig, selectedFormat == "original", highlightCard = true)
            setOptionRowState(rowExtJpg, ivRadioExtJpg, selectedFormat == "jpeg", highlightCard = true)
            setOptionRowState(rowExtPng, ivRadioExtPng, selectedFormat == "png", highlightCard = true)
            setOptionRowState(rowExtWebp, ivRadioExtWebp, selectedFormat == "webp", highlightCard = true)
        }

        rowOrder.setOnClickListener { priorityMode = "order"; saveGalleryPrefs(); refreshOptionPreviews() }
        rowSpeed.setOnClickListener { priorityMode = "speed"; saveGalleryPrefs(); refreshOptionPreviews() }
        rowDef.setOnClickListener { filenameRule = "default"; saveGalleryPrefs(); refreshOptionPreviews() }
        rowOrig.setOnClickListener { filenameRule = "original"; saveGalleryPrefs(); refreshOptionPreviews() }
        rowCustom.setOnClickListener { filenameRule = "custom"; saveGalleryPrefs(); refreshOptionPreviews() }
        rowTemplate.setOnClickListener { filenameRule = "template"; saveGalleryPrefs(); refreshOptionPreviews() }

        rowExtOrig.setOnClickListener { selectedFormat = "original"; AppSettingsStore.setDefaultFormat(this, selectedFormat); refreshOptionPreviews() }
        rowExtJpg.setOnClickListener { selectedFormat = "jpeg"; AppSettingsStore.setDefaultFormat(this, selectedFormat); refreshOptionPreviews() }
        rowExtPng.setOnClickListener { selectedFormat = "png"; AppSettingsStore.setDefaultFormat(this, selectedFormat); refreshOptionPreviews() }
        rowExtWebp.setOnClickListener { selectedFormat = "webp"; AppSettingsStore.setDefaultFormat(this, selectedFormat); refreshOptionPreviews() }

        dialog.findViewById<ImageButton>(R.id.btnEditCustomName).setOnClickListener {
            filenameRule = "custom"
            saveGalleryPrefs()
            refreshOptionPreviews()
            val generatedPrefix = if (autoSelectAndOpenOptionsStarted && aiAutoFilenameEditorPending) {
                aiAutoFilenameEditorPending = false
                aiSuggestedFilenamePrefix
            } else {
                null
            }
            showCustomPrefixEditorDialog(generatedPrefix) {
                filenameRule = "custom"
                saveGalleryPrefs()
                refreshOptionPreviews()
                if (autoSelectAndOpenOptionsStarted) {
                    autoDownloadHandler.postDelayed({
                        if (!isFinishing && !isDestroyed && dialog.isShowing) {
                            val chooseBtn = dialog.findViewById<Button>(R.id.btnOptionsChooseFolder)
                            clickViewWithWindowCursor(dialog.window, chooseBtn, "نقر · فتح مجلد الحفظ")
                        }
                    }, humanPauseMillis(950L, 1250L))
                }
            }
        }
        dialog.findViewById<ImageButton>(R.id.btnEditTemplateName).setOnClickListener {
            filenameRule = "template"
            saveGalleryPrefs()
            refreshOptionPreviews()
            showTemplateEditorDialog {
                filenameRule = "template"
                saveGalleryPrefs()
                refreshOptionPreviews()
            }
        }

        dialog.findViewById<ImageButton>(R.id.btnOptionsBack).setOnClickListener {
            dialog.dismiss()
            if (autoSelectAndOpenOptionsStarted && isGalleryAiAutoFlowActive()) {
                stopGalleryAiAutoFlow()
            }
        }
        dialog.setOnCancelListener {
            if (autoSelectAndOpenOptionsStarted && isGalleryAiAutoFlowActive()) {
                stopGalleryAiAutoFlow()
            }
        }
        dialog.findViewById<Button>(R.id.btnOptionsChooseFolder).setOnClickListener {
            dialog.dismiss()
            showDownloadDestinationDialog(targets)
        }
        dialog.findViewById<Button>(R.id.btnOptionsImgbb).setOnClickListener {
            dialog.dismiss()
            if (isGalleryAiAutoFlowActive()) stopGalleryAiAutoFlow()
            runUnifiedImgbbUpload(targets)
        }
        dialog.findViewById<Button>(R.id.btnOptionsZip).setOnClickListener {
            dialog.dismiss()
            runSaveZip(targets)
        }

        val optCursorWrap = dialog.findViewById<View>(R.id.llOptionsAiCursorWrap)
        val optCursorRipple = dialog.findViewById<View>(R.id.viewOptionsAiRipple)
        val optCursorReticle = dialog.findViewById<View>(R.id.viewOptionsAiReticle)
        val optCursorImg = dialog.findViewById<ImageView>(R.id.viewOptionsAiCursor)
        val optCursorLabel = dialog.findViewById<TextView>(R.id.tvOptionsAiCursorLabel)

        fun animateDialogCursorTo(
            targetView: View?,
            label: String,
            clicking: Boolean,
            onArrived: (() -> Unit)? = null
        ) {
            if (targetView == null || optCursorWrap == null || optCursorReticle == null || optCursorImg == null) {
                onArrived?.invoke()
                return
            }
            if (!dialog.isShowing || isFinishing || isDestroyed) return
            animateCursorOverlayTo(
                targetView = targetView,
                wrap = optCursorWrap,
                ripple = optCursorRipple,
                reticle = optCursorReticle,
                cursorImg = optCursorImg,
                labelView = optCursorLabel,
                label = label,
                clicking = clicking,
                onArrived = onArrived
            )
        }

        val btnChooseFolder = dialog.findViewById<Button>(R.id.btnOptionsChooseFolder)
        val btnEditCustom = dialog.findViewById<ImageButton>(R.id.btnEditCustomName)

        refreshOptionPreviews()
        dialog.show()

        if (autoSelectAndOpenOptionsStarted && !aiAutoFilenameEditorOpened &&
            aiSuggestedFilenamePrefix.isNotBlank()
        ) {
            aiAutoFilenameEditorOpened = true
            autoDownloadHandler.postDelayed({
                if (!isFinishing && !isDestroyed && dialog.isShowing) {
                    animateDialogCursorTo(rowCustom, "نقر · تفعيل الاسم المخصص", true) {
                        if (!isFinishing && !isDestroyed && dialog.isShowing && autoSelectAndOpenOptionsStarted) {
                            rowCustom.performClick()
                            autoDownloadHandler.postDelayed({
                                if (!isFinishing && !isDestroyed && dialog.isShowing && autoSelectAndOpenOptionsStarted) {
                                    animateDialogCursorTo(btnEditCustom, "نقر · فتح محرر الاسم", true) {
                                        if (!isFinishing && !isDestroyed && dialog.isShowing && autoSelectAndOpenOptionsStarted) {
                                            btnEditCustom.performClick()
                                        }
                                    }
                                }
                            }, humanPauseMillis(280L, 420L))
                        }
                    }
                }
            }, humanPauseMillis(550L, 800L))
        } else if (autoSelectAndOpenOptionsStarted && aiSuggestedFilenamePrefix.isBlank()) {
            autoDownloadHandler.postDelayed({
                if (!isFinishing && !isDestroyed && dialog.isShowing) {
                    animateDialogCursorTo(rowOrder, "تحديد الهدف · أولوية ترتيب الصور", false) {
                        autoDownloadHandler.postDelayed({
                            if (!isFinishing && !isDestroyed && dialog.isShowing && autoSelectAndOpenOptionsStarted) {
                                animateDialogCursorTo(btnChooseFolder, "نقر · فتح مجلد الحفظ", true) {
                                    if (!isFinishing && !isDestroyed && dialog.isShowing) {
                                        btnChooseFolder?.performClick()
                                    }
                                }
                            }
                        }, humanPauseMillis(320L, 520L))
                    }
                }
            }, humanPauseMillis(480L, 720L))
        }
    }

    private fun showCustomPrefixEditorDialog(
        autoTypedPrefix: String? = null,
        onSaved: () -> Unit
    ) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(20), dp(18), dp(20), dp(10))
            background = roundedBackground("#1B1C24", 20, "#3F3F46", 1)
        }
        val tvTitle = TextView(this).apply {
            text = "تخصيص اسم الملف والترقيم"
            textSize = 15.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#FFFFFF"))
            gravity = Gravity.START
            setPadding(0, 0, 0, dp(12))
        }
        val initialKeyboardTypingEnabled = AppSettingsStore.isKeyboardTypingEnabled(this)
        val etStart = EditText(this).apply {
            hint = "1"
            inputType = InputType.TYPE_CLASS_NUMBER
            gravity = Gravity.CENTER
            typeface = Typeface.MONOSPACE
            setText(customStartNum.toString())
            setTextColor(Color.parseColor("#FFFFFF"))
            setHintTextColor(Color.parseColor("#71717A"))
            setPadding(dp(8), dp(10), dp(8), dp(10))
            background = roundedBackground("#121318", 12, "#3F3F46", 1)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                showSoftInputOnFocus = initialKeyboardTypingEnabled
            }
        }
        val tvNumToken = TextView(this).apply {
            text = "+num$"
            typeface = Typeface.MONOSPACE
            textDirection = View.TEXT_DIRECTION_LTR
            textSize = 13f
            setTextColor(Color.parseColor("#E4E4E7"))
            setPadding(dp(8), 0, dp(8), 0)
        }
        val etPrefix = EditText(this).apply {
            hint = "اسم الملف"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            isSingleLine = true
            setText(if (customPrefix == "prefix") "" else customPrefix)
            setTextColor(Color.parseColor("#FFFFFF"))
            setHintTextColor(Color.parseColor("#71717A"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundedBackground("#121318", 12, "#3F3F46", 1)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                showSoftInputOnFocus = initialKeyboardTypingEnabled
            }
        }
        val topInputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            addView(etStart, LinearLayout.LayoutParams(dp(72), dp(44)))
            addView(tvNumToken, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(etPrefix, LinearLayout.LayoutParams(0, dp(44), 1f))
        }
        val btnAutoFill = TextView(this).apply {
            text = "إكمال الإدخال"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#7DD3FC"))
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = roundedBackground("#1A0EA5E9", 8, "#660EA5E9", 1)
            setOnClickListener {
                val safe = pageTitle.replace(Regex("[^\\w\\u0600-\\u06FF]+"), " ").trim()
                if (safe.isNotEmpty()) etPrefix.setText(safe.take(24))
            }
        }
        val tvPageHint = TextView(this).apply {
            text = pageTitle.ifBlank { pageUrl }
            textSize = 11f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(Color.parseColor("#A1A1AA"))
            gravity = Gravity.END
        }
        val autoFillRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            addView(btnAutoFill)
            addView(tvPageHint, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) })
        }
        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#27272A"))
        }
        val tvLivePreview = TextView(this).apply {
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#7DD3FC"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundedBackground("#121318", 12, "#27272A", 1)
        }
        val cbZeroPad = CheckBox(this).apply {
            text = "حشو بالأصفار (sample001.png)"
            isChecked = customZeroPad
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(Color.parseColor("#E4E4E7"))
        }
        fun refreshCustomPreview() {
            val sampleExt = if (selectedFormat == "original") {
                inferExt(visibleImages.firstOrNull() ?: "sample.jpg")
            } else if (selectedFormat == "jpeg") "jpg" else selectedFormat
            val pfx = sanitizeFilePart(etPrefix.text.toString().trim().ifEmpty { "prefix" }, 40)
            val start = etStart.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 1
            val pad = cbZeroPad.isChecked
            fun fmt(offset: Int): String {
                val n = start + offset
                val ns = if (pad) n.toString().padStart(3, '0') else n.toString()
                return "${pfx}${ns}.$sampleExt"
            }
            tvLivePreview.text = "${fmt(0)}\n${fmt(1)}\n⋮\n${fmt(2)}"
        }
        var keyboardTypingEnabled = AppSettingsStore.isKeyboardTypingEnabled(this)
        val accEnabledForAuto = keyboardTypingEnabled &&
            !autoTypedPrefix.isNullOrBlank() &&
            KeyboardTapAccessibilityService.isEnabled(this)
        var autoConfirmTask: Runnable? = null

        val tvInlineAutoStatus = TextView(this).apply {
            textSize = 11.5f
            textDirection = View.TEXT_DIRECTION_RTL
            setTextColor(Color.parseColor("#7DD3FC"))
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundedBackground("#10232D", 10, "#24566A", 1)
            visibility = View.GONE
        }

        val tvKeyboardModeStatus = TextView(this).apply {
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            textDirection = View.TEXT_DIRECTION_RTL
        }
        val btnKeyboardLockToggle = TextView(this).apply {
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val keyboardToggleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundedBackground("#141822", 12, "#2E3548", 1)
            addView(tvKeyboardModeStatus, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            })
            addView(btnKeyboardLockToggle, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        fun refreshKeyboardLockUi() {
            keyboardTypingEnabled = AppSettingsStore.isKeyboardTypingEnabled(this)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                etPrefix.showSoftInputOnFocus = keyboardTypingEnabled
                etStart.showSoftInputOnFocus = keyboardTypingEnabled
            }
            if (keyboardTypingEnabled) {
                tvKeyboardModeStatus.text = "الكتابة بالكيبورد: مفعّل"
                tvKeyboardModeStatus.setTextColor(Color.parseColor("#6EE7B7"))
                btnKeyboardLockToggle.text = "قفل (بدون كيبورد)"
                btnKeyboardLockToggle.setTextColor(Color.parseColor("#FCA5A5"))
                btnKeyboardLockToggle.background = roundedBackground("#33EF4444", 10, "#66F87171", 1)
            } else {
                tvKeyboardModeStatus.text = "الكتابة بالكيبورد: مقفول (بدون كيبورد)"
                tvKeyboardModeStatus.setTextColor(Color.parseColor("#D4D4D8"))
                btnKeyboardLockToggle.text = "تفعيل بالكيبورد"
                btnKeyboardLockToggle.setTextColor(Color.parseColor("#BAE6FD"))
                btnKeyboardLockToggle.background = roundedBackground("#260EA5E9", 10, "#4D38BDF8", 1)
            }
        }
        refreshKeyboardLockUi()

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { refreshCustomPreview() }
        }
        etPrefix.addTextChangedListener(watcher)
        etStart.addTextChangedListener(watcher)
        cbZeroPad.setOnCheckedChangeListener { _, _ -> refreshCustomPreview() }
        if (!autoTypedPrefix.isNullOrBlank() && autoSelectAndOpenOptionsStarted) {
            cbZeroPad.isChecked = true
        }
        refreshCustomPreview()

        layout.addView(tvTitle)
        layout.addView(topInputRow)
        layout.addView(autoFillRow)
        layout.addView(keyboardToggleRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })
        layout.addView(divider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { bottomMargin = dp(10) })
        layout.addView(tvLivePreview, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })
        layout.addView(cbZeroPad, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(6)
        })
        layout.addView(tvInlineAutoStatus, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        val btnAccessibilityTap = if (!autoTypedPrefix.isNullOrBlank()) {
            TextView(this).apply {
                text = if (KeyboardTapAccessibilityService.isEnabled(this@GalleryActivity)) {
                    "إعادة النقر على مفاتيح الكيبورد"
                } else {
                    "تفعيل نقر الكيبورد الفعلي (اختياري)"
                }
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#BAE6FD"))
                setPadding(dp(12), dp(9), dp(12), dp(9))
                background = roundedBackground("#260EA5E9", 12, "#4D38BDF8", 1)
                visibility = if (keyboardTypingEnabled) View.VISIBLE else View.GONE
                setOnClickListener {
                    autoConfirmTask?.let { t -> autoDownloadHandler.removeCallbacks(t) }
                    autoConfirmTask = null
                    if (!AppSettingsStore.isKeyboardTypingEnabled(this@GalleryActivity)) {
                        AppSettingsStore.setKeyboardTypingEnabled(this@GalleryActivity, true)
                        refreshKeyboardLockUi()
                    }
                    if (KeyboardTapAccessibilityService.isEnabled(this@GalleryActivity)) {
                        etPrefix.text.clear()
                        pendingAutoKeyboardText = autoTypedPrefix
                        autoKeyboardTypingStarted = false
                        accessibilityPromptShown = false
                        keyboardServiceStartRetries = 0
                        tryStartPendingKeyboardTyping()
                    } else {
                        tvInlineAutoStatus.visibility = View.VISIBLE
                        tvInlineAutoStatus.text = "افتح إعدادات إمكانية الوصول لتفعيل Ofoq Keyboard Tapper عند الرغبة."
                        try {
                            startActivity(Intent(this@GalleryActivity, KeyboardSetupActivity::class.java))
                        } catch (_: Exception) {
                            showGalleryNotice("تعذر فتح إعدادات إمكانية الوصول", 2800L)
                        }
                    }
                }
            }
        } else null
        if (btnAccessibilityTap != null) {
            layout.addView(btnAccessibilityTap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        var editorSaved = false
        val editor = AlertDialog.Builder(this)
            .setView(layout)
            .setPositiveButton("حفظ") { _, _ ->
                autoConfirmTask?.let { t -> autoDownloadHandler.removeCallbacks(t) }
                autoConfirmTask = null
                editorSaved = true
                customPrefix = etPrefix.text.toString().trim().let { if (it == "prefix") "" else it }
                customStartNum = etStart.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 1
                customZeroPad = cbZeroPad.isChecked
                pendingAutoKeyboardText = ""
                autoKeyboardTypingStarted = false
                onSaved()
            }
            .setNegativeButton("إلغاء", null)
            .create()

        btnKeyboardLockToggle.setOnClickListener {
            autoConfirmTask?.let { t -> autoDownloadHandler.removeCallbacks(t) }
            autoConfirmTask = null
            val nextEnabled = !AppSettingsStore.isKeyboardTypingEnabled(this@GalleryActivity)
            AppSettingsStore.setKeyboardTypingEnabled(this@GalleryActivity, nextEnabled)
            refreshKeyboardLockUi()
            btnAccessibilityTap?.visibility = if (nextEnabled && !autoTypedPrefix.isNullOrBlank()) View.VISIBLE else View.GONE
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            if (nextEnabled) {
                editor.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
                etPrefix.requestFocus()
                etPrefix.postDelayed({
                    imm?.showSoftInput(etPrefix, InputMethodManager.SHOW_IMPLICIT)
                }, 180L)
                if (!autoTypedPrefix.isNullOrBlank() && KeyboardTapAccessibilityService.isEnabled(this@GalleryActivity)) {
                    etPrefix.text.clear()
                    pendingAutoKeyboardText = autoTypedPrefix
                    autoKeyboardTypingStarted = false
                    accessibilityPromptShown = false
                    keyboardServiceStartRetries = 0
                    tvInlineAutoStatus.visibility = View.VISIBLE
                    tvInlineAutoStatus.text = "تم تفعيل الكتابة بالكيبورد — جاري الكتابة على لوحة المفاتيح..."
                    autoDownloadHandler.postDelayed({ tryStartPendingKeyboardTyping() }, 500L)
                } else {
                    tvInlineAutoStatus.visibility = View.VISIBLE
                    tvInlineAutoStatus.text = "تم تفعيل الكتابة بالكيبورد."
                }
            } else {
                pendingAutoKeyboardText = ""
                autoKeyboardTypingStarted = false
                KeyboardTapAccessibilityService.cancelTyping()
                imm?.hideSoftInputFromWindow(etPrefix.windowToken, 0)
                etPrefix.clearFocus()
                editor.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
                tvInlineAutoStatus.visibility = View.VISIBLE
                tvInlineAutoStatus.text = "الكتابة بالكيبورد مقفولة."
            }
        }

        val cancelAutoConfirmOnUserEdit = View.OnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
                autoConfirmTask?.let { t ->
                    autoDownloadHandler.removeCallbacks(t)
                    autoConfirmTask = null
                    tvInlineAutoStatus.text = "وضع التعديل اليدوي — اضغط «حفظ» عند الانتهاء."
                }
            }
            false
        }
        etPrefix.setOnTouchListener(cancelAutoConfirmOnUserEdit)
        etStart.setOnTouchListener(cancelAutoConfirmOnUserEdit)
        cbZeroPad.setOnTouchListener(cancelAutoConfirmOnUserEdit)

        editor.setOnShowListener {
            activeAutoNameEditor = editor
            editor.window?.setBackgroundDrawable(roundedBackground("#1B1C24", 20, "#3F3F46", 1))
            applyDarkDialogButtonContrast(editor)

            if (autoSelectAndOpenOptionsStarted && !autoTypedPrefix.isNullOrBlank()) {
                if (keyboardTypingEnabled && accEnabledForAuto) {
                    editor.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
                    etPrefix.requestFocus()
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    etPrefix.postDelayed({
                        imm?.showSoftInput(etPrefix, InputMethodManager.SHOW_IMPLICIT)
                    }, 260L)
                    etPrefix.text.clear()
                    pendingAutoKeyboardText = autoTypedPrefix
                    autoKeyboardTypingStarted = false
                    accessibilityPromptShown = false
                    keyboardServiceStartRetries = 0
                    autoDownloadHandler.postDelayed({
                        tryStartPendingKeyboardTyping()
                    }, 900L)
                } else {
                    if (!keyboardTypingEnabled) {
                        editor.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
                        etPrefix.clearFocus()
                    } else {
                        editor.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
                        etPrefix.requestFocus()
                        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                        etPrefix.postDelayed({
                            imm?.showSoftInput(etPrefix, InputMethodManager.SHOW_IMPLICIT)
                        }, 240L)
                    }
                    val preparedPrefix = autoTypedPrefix.replace(Regex("\\s+"), " ").trim().take(36)
                    etPrefix.setText(preparedPrefix)
                    etPrefix.setSelection(etPrefix.text.length)
                    tvInlineAutoStatus.visibility = View.VISIBLE
                    if (autoSelectAndOpenOptionsStarted) {
                        tvInlineAutoStatus.text = if (keyboardTypingEnabled) {
                            "الكتابة بالكيبورد مفعّلة — تم إدخال الاسم وجاري الاعتماد..."
                        } else {
                            "وضع بدون كيبورد: تم إدخال الاسم مباشرة تلقائياً — جاري المتابعة..."
                        }
                        val task = Runnable {
                            if (!isFinishing && !isDestroyed && editor.isShowing && !editorSaved) {
                                clickViewWithWindowCursor(editor.window, editor.getButton(AlertDialog.BUTTON_POSITIVE), "نقر · حفظ الاسم")
                            }
                        }
                        autoConfirmTask = task
                        autoDownloadHandler.postDelayed(task, humanPauseMillis(1200L, 1550L))
                    } else {
                        tvInlineAutoStatus.text = "تم إدخال الاسم المقترح تلقائياً. يمكنك تعديله أو الحفظ مباشرة."
                    }
                }
            } else if (keyboardTypingEnabled) {
                editor.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
                etPrefix.requestFocus()
                etPrefix.setSelection(etPrefix.text.length)
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                etPrefix.postDelayed({
                    imm?.showSoftInput(etPrefix, InputMethodManager.SHOW_IMPLICIT)
                }, 260L)
            } else {
                editor.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
                etPrefix.clearFocus()
            }
        }
        editor.setOnDismissListener {
            autoConfirmTask?.let { t -> autoDownloadHandler.removeCallbacks(t) }
            autoConfirmTask = null
            if (activeAutoNameEditor === editor) activeAutoNameEditor = null
            if (!editorSaved && autoSelectAndOpenOptionsStarted && isGalleryAiAutoFlowActive()) {
                stopGalleryAiAutoFlow()
            }
            pendingAutoKeyboardText = ""
            autoKeyboardTypingStarted = false
            KeyboardTapAccessibilityService.cancelTyping()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(etPrefix.windowToken, 0)
        }
        editor.show()
    }

    private fun tryStartPendingKeyboardTyping() {
        val titleToType = pendingAutoKeyboardText
        val editor = activeAutoNameEditor
        if (titleToType.isBlank() || editor == null || !editor.isShowing || autoKeyboardTypingStarted) return

        if (!AppSettingsStore.isKeyboardTypingEnabled(this)) {
            pendingAutoKeyboardText = ""
            autoKeyboardTypingStarted = false
            return
        }

        if (!KeyboardTapAccessibilityService.isEnabled(this)) {
            val fallbackPrefix = titleToType.replace(Regex("\\s+"), " ").trim().take(36)
            pendingAutoKeyboardText = ""
            if (fallbackPrefix.isNotBlank() && autoSelectAndOpenOptionsStarted) {
                clickViewWithWindowCursor(editor.window, editor.getButton(AlertDialog.BUTTON_POSITIVE), "نقر · حفظ الاسم")
            }
            showGalleryNotice("فعّل Ofoq Keyboard Tapper عند الحاجة للنقر الحرفي، أو اعتمد الاسم المباشر", 2800L)
            return
        }

        autoKeyboardTypingStarted = true
        val started = KeyboardTapAccessibilityService.startTyping(titleToType) { success, message ->
            runOnUiThread {
                autoKeyboardTypingStarted = false
                if (success) {
                    pendingAutoKeyboardText = ""
                    Toast.makeText(this, "اكتملت كتابة العنوان بالنقر على أزرار الكيبورد فعلياً", Toast.LENGTH_LONG).show()
                    val posBtn = activeAutoNameEditor?.getButton(AlertDialog.BUTTON_POSITIVE)
                    clickViewWithWindowCursor(activeAutoNameEditor?.window, posBtn, "نقر · حفظ الاسم")
                } else {
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                }
            }
        }

        if (!started) {
            autoKeyboardTypingStarted = false
            keyboardServiceStartRetries++
            if (keyboardServiceStartRetries <= 6) {
                autoDownloadHandler.postDelayed({
                    tryStartPendingKeyboardTyping()
                }, 700L)
            } else {
                keyboardServiceStartRetries = 0
                Toast.makeText(
                    this,
                    "خدمة نقر لوحة المفاتيح لم تبدأ بعد. افتح إعداد إمكانية الوصول وتأكد من تفعيل Ofoq Keyboard Tapper، ثم اضغط إعادة النقر.",
                    Toast.LENGTH_LONG
                ).show()
            }
        } else {
            keyboardServiceStartRetries = 0
        }
    }

    private fun applyDarkDialogButtonContrast(dialog: AlertDialog) {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(Color.parseColor("#38BDF8"))
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(Color.parseColor("#E4E4E7"))
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(Color.parseColor("#94A3B8"))
    }

    private fun showAiSuggestedTagsDialog() {
        if (aiSuggestedPixivTags.isEmpty()) {
            Toast.makeText(this, "لم يتم استخراج وسوم بعد", Toast.LENGTH_SHORT).show()
            return
        }

        val activeModel = OpenRouterKeyStore.getModel(this)
        val hasOpenRouterKey = OpenRouterVisionAnalyzer.isConfigured(this)
        val message = buildString {
            append("نموذج OpenRouter المُعد: ")
            append(aiVisionModel.ifBlank { activeModel })
            append(if (hasOpenRouterKey) " ✓" else " (غير مفعّل — أضف المفتاح)")
            append("\n\n")
            append(
                if (aiVisionModel.isNotBlank()) "وسوم تحليل OpenRouter AI:"
                else "وسوم التصنيف المحلي الاحتياطي (ML Kit):"
            )
            append("\n")
            if (aiVisionError.isNotBlank()) {
                append("ملاحظة التحليل: ")
                append(aiVisionError)
                append("\n\n")
            }
            append(
                if (aiVisionTags.isEmpty()) "لا توجد وسوم بصرية من النموذج."
                else aiVisionTags.joinToString("  ") { "#$it" }
            )
            append("\n\nوسوم صفحة Pixiv الأصلية:")
            append("\n")
            append(
                if (pixivSourceTags.isEmpty()) "لا توجد وسوم أصلية من الصفحة."
                else pixivSourceTags.joinToString("  ") { "#$it" }
            )
            append("\n\nالوسوم النهائية المستخدمة:")
            append("\n")
            append(aiSuggestedPixivTags.joinToString("  ") { "#$it" })
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 8, 20, 8)
            addView(TextView(this@GalleryActivity).apply {
                text = message
                textSize = 14f
                setTextColor(Color.WHITE)
                setPadding(4, 8, 4, 8)
                setTextIsSelectable(true)
            })
        }

        val content = ScrollView(this).apply {
            isFillViewport = false
            addView(container)
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("الوسوم المستخرجة (" + aiSuggestedPixivTags.size + ")")
            .setView(content)
            .setPositiveButton("نسخ الوسوم النهائية") { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(
                    ClipData.newPlainText(
                        "Ofoq AI tags",
                        aiSuggestedPixivTags.joinToString(" ") { "#$it" }
                    )
                )
                Toast.makeText(this, "تم نسخ الوسوم", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("نسخ وسوم AI فقط") { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(
                    ClipData.newPlainText("Ofoq AI visual tags", aiVisionTags.joinToString(" ") { "#$it" })
                )
                Toast.makeText(this, "تم نسخ وسوم AI فقط", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إغلاق", null)
            .create()

        container.addView(TextView(this).apply {
            text = if (hasOpenRouterKey) "⚙️ تغيير مفتاح أو نموذج OpenRouter AI" else "⚙️ إعداد مفتاح ونموذج OpenRouter AI الآن"
            textSize = 13f
            setTextColor(Color.parseColor("#38BDF8"))
            setPadding(4, 14, 4, 6)
            setOnClickListener {
                dialog.dismiss()
                startActivity(Intent(this@GalleryActivity, SettingsActivity::class.java))
            }
        })
        dialog.show()
    }

    private fun showTemplateEditorDialog(onSaved: () -> Unit) {
        val sampleUrl = visibleImages.firstOrNull() ?: "https://i.pximg.net/148061237_p0_master1200.jpg"
        val sampleExt = if (selectedFormat == "original") inferExt(sampleUrl) else if (selectedFormat == "jpeg") "jpg" else selectedFormat

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(6))
        }
        val hintView = TextView(this).apply {
            text = "المتغيرات المتاحة: {site}، {date}، {time}، {n}، {orig}، {title}"
            textSize = 11.5f
            setTextColor(Color.parseColor("#9CA3AF"))
        }
        val etTemplate = EditText(this).apply {
            hint = "{site}_{date}_{n}"
            textDirection = View.TEXT_DIRECTION_LTR
            typeface = Typeface.MONOSPACE
            textSize = 12.5f
            setText(filenameTemplate)
        }
        val chipRow = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        val chipLinear = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        chipRow.addView(chipLinear)

        val tvPreview = TextView(this).apply {
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#7DD3FC"))
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = roundedBackground("#181920", 10, "#334155", 1)
        }
        fun refreshPreview() {
            val pat = etTemplate.text.toString().trim().ifEmpty { "{site}_{date}_{n}" }
            tvPreview.text = renderTemplateBaseName(pat, sampleUrl, 0) + ".$sampleExt"
        }
        etTemplate.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { refreshPreview() }
        })

        listOf("{site}", "{date}", "{time}", "{n}", "{orig}", "{title}").forEach { tok ->
            val chip = Button(this).apply {
                text = "+$tok"
                isAllCaps = false
                textSize = 11f
                setTextColor(Color.parseColor("#7DD3FC"))
                setBackgroundResource(R.drawable.bg_dark_chip)
                setOnClickListener {
                    val cur = etTemplate.text.toString()
                    etTemplate.setText(cur + tok)
                    etTemplate.setSelection(etTemplate.text.length)
                }
            }
            chipLinear.addView(chip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(32)
            ).apply { marginEnd = dp(6) })
        }

        container.addView(hintView)
        container.addView(etTemplate, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })
        container.addView(chipRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6); bottomMargin = dp(8) })
        container.addView(tvPreview, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        refreshPreview()

        AlertDialog.Builder(this)
            .setTitle("تعديل قالب التسمية")
            .setView(container)
            .setPositiveButton("حفظ") { _, _ ->
                filenameTemplate = etTemplate.text.toString().trim().ifEmpty { "{site}_{date}_{n}" }
                onSaved()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showDownloadDestinationDialog(targets: List<String>) {
        if (targets.isEmpty()) return

        val autoChooseNewFolder = autoSelectAndOpenOptionsStarted
        var activeTargetId = if (autoChooseNewFolder) "NewFolder" else lastSelectedSaveTarget
        var customFolderDraft = ""

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundResource(R.drawable.bg_save_sheet_surface)
        }

        // Top Bar matching Web SaveFolderSheet: Right (EyeOff + Help), Center (sky pill handle), Left (Back arrow)
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(12))
        }

        val rightControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val btnIncognito = ImageButton(this).apply {
            setImageResource(R.drawable.ic_eye_off)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(10), dp(10), dp(10), dp(10))
            contentDescription = "حفظ بدون تسجيل في السجل"
        }
        fun refreshIncognitoBtn() {
            btnIncognito.background = if (incognitoSaveEnabled) {
                roundedBackground("#33A855F7", 20, "#C084FC", 1)
            } else {
                roundedBackground("#22242E", 20, "#3F3F46", 1)
            }
            btnIncognito.setColorFilter(Color.parseColor(if (incognitoSaveEnabled) "#D8B4FE" else "#D4D4D8"))
        }
        refreshIncognitoBtn()
        btnIncognito.setOnClickListener {
            incognitoSaveEnabled = !incognitoSaveEnabled
            refreshIncognitoBtn()
            showGalleryNotice(
                if (incognitoSaveEnabled) "وضع الحفظ الخفي مفعّل (بدون سجل)" else "تم تعطيل وضع الحفظ الخفي",
                2000L
            )
        }
        rightControls.addView(btnIncognito, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            marginEnd = dp(8)
        })

        val helpBox = TextView(this).apply {
            textDirection = View.TEXT_DIRECTION_RTL
            text = "اختر وجهة الحفظ ثم اضغط «تنزيل وحفظ الصور». خيار «مجلد جديد» ينشئ مجلدًا مباشرًا داخل \u202ADownloads\u202C بدون تنزيل ملف وسوم، ومجلد \u202AWebImage\u202C مستقل داخل \u202ADownloads\u202C، و«\u202ADownload\u202C» يحفظ مباشرة في جذر التنزيلات، و«بطاقة \u202ASD\u202C» تفتح منتقي المجلدات الرسمي."
            setTextColor(Color.parseColor("#D4D4D8"))
            textSize = 11.5f
            setLineSpacing(dp(2).toFloat(), 1.15f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundedBackground("#121318", 12, "#3F3F46", 1)
            visibility = View.GONE
        }

        val btnHelp = ImageButton(this).apply {
            setImageResource(R.drawable.ic_help_circle)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = roundedBackground("#00000000", 18)
            contentDescription = "مساعدة حول مجلدات الحفظ"
            setOnClickListener {
                helpBox.visibility = if (helpBox.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }
        rightControls.addView(btnHelp, LinearLayout.LayoutParams(dp(36), dp(36)))

        val handleWrap = FrameLayout(this)
        val handle = View(this).apply {
            background = roundedBackground("#990369A1", 4)
        }
        handleWrap.addView(handle, FrameLayout.LayoutParams(dp(40), dp(6), Gravity.CENTER))

        val btnBack = ImageButton(this).apply {
            setImageResource(R.drawable.ic_arrow_left)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(7), dp(7), dp(7), dp(7))
            background = roundedBackground("#00000000", 10)
            contentDescription = "رجوع"
            setOnClickListener {
                dialog.dismiss()
                if (autoChooseNewFolder && isGalleryAiAutoFlowActive()) {
                    stopGalleryAiAutoFlow()
                }
            }
        }

        topBar.addView(rightControls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        topBar.addView(handleWrap, LinearLayout.LayoutParams(0, dp(24), 1f))
        topBar.addView(btnBack, LinearLayout.LayoutParams(dp(36), dp(36)))
        root.addView(topBar)

        val topDivider = View(this).apply {
            setBackgroundColor(Color.parseColor("#27272A"))
        }
        root.addView(topDivider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            isFillViewport = false
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(12))
        }
        body.addView(helpBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        val grid = GridLayout(this).apply {
            columnCount = 3
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            useDefaultMargins = false
        }
        body.addView(grid, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val newFolderBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(12))
            background = roundedBackground("#121318", 12, "#3F3F46", 1)
            visibility = if (activeTargetId == "NewFolder") View.VISIBLE else View.GONE
        }
        val newFolderLabel = TextView(this).apply {
            text = "اسم المجلد الجديد:"
            setTextColor(Color.parseColor("#D4D4D8"))
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            textDirection = View.TEXT_DIRECTION_RTL
        }
        val etNewFolder = EditText(this).apply {
            hint = "اسم المجلد الجديد"
            setText("")
            clearFocus()
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#71717A"))
            textSize = 13f
            isSingleLine = true
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundedBackground("#1C1E26", 8, "#3F3F46", 1)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                showSoftInputOnFocus = AppSettingsStore.isKeyboardTypingEnabled(this@GalleryActivity)
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    customFolderDraft = s?.toString().orEmpty()
                }
            })
        }
        newFolderBox.addView(newFolderLabel, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })
        newFolderBox.addView(etNewFolder, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(42)
        ))
        body.addView(newFolderBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })

        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        data class SaveCardRefs(
            val id: String,
            val container: FrameLayout,
            val checkBadge: FrameLayout,
            val labelView: TextView
        )
        val cardRefs = mutableListOf<SaveCardRefs>()

        fun refreshCardSelection() {
            cardRefs.forEach { ref ->
                val isSelected = ref.id == activeTargetId
                ref.container.setBackgroundResource(
                    if (isSelected) R.drawable.bg_save_card_selected else R.drawable.bg_save_card_default
                )
                ref.checkBadge.visibility = if (isSelected) View.VISIBLE else View.GONE
                ref.labelView.setTextColor(Color.parseColor(if (isSelected) "#FFFFFF" else "#E4E4E7"))
            }
            newFolderBox.visibility = if (activeTargetId == "NewFolder") View.VISIBLE else View.GONE
        }

        // Default first card: مجلد جديد (pinned), بطاقة SD, WebImage
        // Row 2: Download (pinned), ملف ZIP, ImgBB سحابي
        // Row 3: OfoqImages, مشاركة
        data class SaveOptionSpec(
            val id: String,
            val label: String,
            val iconRes: Int,
            val pinned: Boolean = false,
            val iconTint: String? = null
        )
        val optionSpecs = listOf(
            SaveOptionSpec("NewFolder", "مجلد جديد", R.drawable.ic_folder_plus, pinned = true),
            SaveOptionSpec("SDCard", "بطاقة SD", R.drawable.ic_sd_card),
            SaveOptionSpec("WebImage", "WebImage", R.drawable.ic_folder_open),
            SaveOptionSpec("Download", "Download", R.drawable.ic_download, pinned = true),
            SaveOptionSpec("ZipArchive", "ملف ZIP", R.drawable.ic_file_archive),
            SaveOptionSpec("ImgBB", "ImgBB سحابي", R.drawable.ic_upload_cloud, iconTint = "#38BDF8"),
            SaveOptionSpec("OfoqImages", "OfoqImages", R.drawable.ic_folder_ofoq),
            SaveOptionSpec("Share", "مشاركة", R.drawable.ic_share)
        )

        optionSpecs.forEachIndexed { index, spec ->
            val card = FrameLayout(this).apply {
                isClickable = true
                isFocusable = true
                setBackgroundResource(R.drawable.bg_save_card_default)
            }

            val inner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(14), dp(8), dp(12))
            }
            val iconView = ImageView(this).apply {
                setImageResource(spec.iconRes)
                scaleType = ImageView.ScaleType.FIT_CENTER
                if (!spec.iconTint.isNullOrBlank()) {
                    setColorFilter(Color.parseColor(spec.iconTint))
                } else {
                    setColorFilter(Color.parseColor("#E4E4E7"))
                }
            }
            inner.addView(iconView, LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                bottomMargin = dp(8)
            })
            val labelView = TextView(this).apply {
                text = spec.label
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                maxLines = 2
                setTextColor(Color.parseColor("#E4E4E7"))
            }
            inner.addView(labelView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            card.addView(inner, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))

            if (spec.pinned) {
                val pinBadge = FrameLayout(this).apply {
                    background = roundedBackground("#B318181B", 12)
                }
                val pinIcon = ImageView(this).apply {
                    setImageResource(R.drawable.ic_pin)
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                }
                pinBadge.addView(pinIcon, FrameLayout.LayoutParams(dp(12), dp(12), Gravity.CENTER))
                card.addView(pinBadge, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.TOP or Gravity.LEFT).apply {
                    setMargins(dp(7), dp(7), dp(7), dp(7))
                })
            }

            val checkBadge = FrameLayout(this).apply {
                background = roundedBackground("#0EA5E9", 10)
                visibility = View.GONE
            }
            val checkIcon = ImageView(this).apply {
                setImageResource(R.drawable.ic_check_dark)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }
            checkBadge.addView(checkIcon, FrameLayout.LayoutParams(dp(12), dp(12), Gravity.CENTER))
            card.addView(checkBadge, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.TOP or Gravity.RIGHT).apply {
                setMargins(dp(7), dp(7), dp(7), dp(7))
            })

            card.setOnClickListener {
                activeTargetId = spec.id
                lastSelectedSaveTarget = spec.id
                refreshCardSelection()
            }

            cardRefs.add(SaveCardRefs(spec.id, card, checkBadge, labelView))

            val lp = GridLayout.LayoutParams(
                GridLayout.spec(index / 3, 1f),
                GridLayout.spec(index % 3, 1f)
            ).apply {
                width = 0
                height = dp(104)
                setMargins(dp(5), dp(5), dp(5), dp(5))
            }
            grid.addView(card, lp)
        }
        refreshCardSelection()

        // Bottom Footer Bar matching Web (#14151B + #27272A top divider + gradient pill CTA)
        val footerDivider = View(this).apply {
            setBackgroundColor(Color.parseColor("#27272A"))
        }
        root.addView(footerDivider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))

        val footerBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#14151B"))
            setPadding(dp(16), dp(12), dp(16), dp(16))
        }

        val btnExecute = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setBackgroundResource(R.drawable.bg_save_cta_pill)
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        val ctaIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_download)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setColorFilter(Color.WHITE)
        }
        val ctaText = TextView(this).apply {
            text = "تنزيل وحفظ الصور (${targets.size})"
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            textDirection = View.TEXT_DIRECTION_RTL
        }
        btnExecute.addView(ctaIcon, LinearLayout.LayoutParams(dp(18), dp(18)).apply {
            marginEnd = dp(8)
        })
        btnExecute.addView(ctaText, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        btnExecute.setOnClickListener {
            val chosen = activeTargetId
            val enteredFolder = etNewFolder.text.toString().trim()
            dialog.dismiss()
            when (chosen) {
                "WebImage" -> {
                    val safeName = buildWebImageBatchFolderName(targets)
                    runSaveToDevice(targets, "${ImageNetworkHelper.WEB_IMAGE_FOLDER}/$safeName")
                }
                "SDCard" -> {
                    if (isGalleryAiAutoFlowActive()) stopGalleryAiAutoFlow()
                    launchSdCardPicker(targets)
                }
                "NewFolder" -> {
                    val useAiAutoFolderName = autoSelectAndOpenOptionsStarted
                    if (!useAiAutoFolderName && isGalleryAiAutoFlowActive()) {
                        stopGalleryAiAutoFlow()
                    }
                    val safeBatchName = enteredFolder
                        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                        .trim('.')
                        .take(48)
                        .ifBlank { if (useAiAutoFolderName) buildWebImageBatchFolderName(targets) else "MyCollection" }
                    runSaveToDevice(targets, safeBatchName)
                }
                "Download" -> {
                    if (isGalleryAiAutoFlowActive()) stopGalleryAiAutoFlow()
                    runSaveToDevice(targets, ImageNetworkHelper.DOWNLOADS_ROOT_FOLDER)
                }
                "ZipArchive" -> {
                    if (isGalleryAiAutoFlowActive()) stopGalleryAiAutoFlow()
                    runSaveZip(targets)
                }
                "ImgBB" -> {
                    if (isGalleryAiAutoFlowActive()) stopGalleryAiAutoFlow()
                    runUnifiedImgbbUpload(targets)
                }
                "OfoqImages" -> {
                    if (isGalleryAiAutoFlowActive()) stopGalleryAiAutoFlow()
                    runSaveToDevice(targets, ImageNetworkHelper.OFOQ_IMAGES_FOLDER)
                }
                "Share" -> {
                    if (isGalleryAiAutoFlowActive()) stopGalleryAiAutoFlow()
                    runSaveAndShare(targets)
                }
            }
        }

        footerBar.addView(btnExecute, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
        ))
        root.addView(footerBar)

        dialog.setContentView(root)
        dialog.setOnCancelListener {
            if (autoChooseNewFolder && isGalleryAiAutoFlowActive()) {
                stopGalleryAiAutoFlow()
            }
        }
        dialog.setOnShowListener {
            dialog.window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                setGravity(Gravity.BOTTOM)
                addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setDimAmount(0.65f)
                if (!AppSettingsStore.isKeyboardTypingEnabled(this@GalleryActivity)) {
                    setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
                }
            }
            if (autoChooseNewFolder) {
                btnExecute.postDelayed({
                    if (dialog.isShowing && isGalleryAiAutoFlowActive()) {
                        clickViewWithWindowCursor(dialog.window, btnExecute, "نقر · حفظ في مجلد جديد")
                    }
                }, humanPauseMillis(950L, 1250L))
            }
        }
        dialog.show()
    }

    @Suppress("DEPRECATION")
    private fun launchSdCardPicker(targets: List<String>) {
        pendingSdCardTargets = targets
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                )
            }
            startActivityForResult(intent, REQUEST_CODE_SD_TREE)
        } catch (_: Exception) {
            pendingSdCardTargets = emptyList()
            showGalleryNotice("تعذر فتح منتقي بطاقة SD على هذا الجهاز", 2800L)
        }
    }

    private fun runSaveToTreeUri(treeUri: Uri, targets: List<String>, skipHistory: Boolean) {
        btnDownloadSelected.isEnabled = false
        btnDownloadSelected.text = "جاري الحفظ..."
        showGalleryNotice("جاري حفظ ${targets.size} صورة في المجلد المختار...", 0L, showSpinner = true)
        worker.execute {
            var ok = 0
            targets.forEachIndexed { idx, url ->
                val baseName = buildFormattedBaseName(url, idx)
                val saved = ImageNetworkHelper.saveImageToTreeUri(
                    this,
                    treeUri,
                    url,
                    pageUrl,
                    selectedFormat,
                    baseName,
                    skipHistory
                )
                if (saved != null) ok++
            }
            runOnUiThread {
                btnDownloadSelected.isEnabled = true
                updateSelectionUi()
                showGalleryNotice("تم حفظ $ok من ${targets.size} صورة في بطاقة SD / المجلد المختار", 3400L)
            }
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun roundedBackground(
        color: String,
        radiusDp: Int,
        strokeColor: String? = null,
        strokeWidthDp: Int = 0
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(color))
            cornerRadius = dp(radiusDp).toFloat()
            if (!strokeColor.isNullOrBlank() && strokeWidthDp > 0) {
                setStroke(dp(strokeWidthDp), Color.parseColor(strokeColor))
            }
        }
    }

    private fun buildWebImageBatchFolderName(targets: List<String>): String {
        val singleImageName = targets.firstOrNull()?.let { url ->
            url.substringBefore("?").substringAfterLast("/")
                .substringBeforeLast(".")
        }.orEmpty()

        val preferredName = when {
            customPrefix.isNotBlank() -> customPrefix
            aiSuggestedPixivTitle.isNotBlank() -> aiSuggestedPixivTitle
            targets.size == 1 && singleImageName.isNotBlank() -> singleImageName
            pageTitle.isNotBlank() -> pageTitle
            else -> "Image_Set"
        }

        val safeName = preferredName
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
            .take(48)
            .ifBlank { "Image_Set" }

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        return "${safeName}_$stamp"
    }

    private fun promptCustomFolderAndSave(
        targets: List<String>,
        autoCreateWebImage: Boolean = false
    ) {
        val suggestedBatchFolder = if (autoCreateWebImage) {
            buildWebImageBatchFolderName(targets)
        } else {
            "MyCollection"
        }
        val etFolder = EditText(this).apply {
            hint = "اسم مجلد هذه المجموعة"
            setText("")
            clearFocus()
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                showSoftInputOnFocus = AppSettingsStore.isKeyboardTypingEnabled(this@GalleryActivity)
            }
        }
        val folderDialog = AlertDialog.Builder(this)
            .setTitle("مجلد جديد")
            .setMessage(
                if (autoCreateWebImage) {
                    "سيتم إنشاء مجلد جديد لهذه المجموعة مباشرة داخل Downloads بدون تنزيل ملف وسوم."
                } else {
                    "أدخل اسم المجلد الذي تريد إنشاءه داخل Downloads."
                }
            )
            .setView(etFolder)
            .setPositiveButton("إنشاء وحفظ") { _, _ ->
                val entered = etFolder.text.toString().trim()
                val folder = if (autoCreateWebImage) {
                    entered
                        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                        .trim('.')
                        .take(48)
                        .ifBlank { suggestedBatchFolder }
                } else {
                    entered.ifEmpty { "MyCollection" }
                }
                runSaveToDevice(targets, folder)
            }
            .setNegativeButton("إلغاء") { _, _ ->
                if (autoCreateWebImage && isGalleryAiAutoFlowActive()) {
                    stopGalleryAiAutoFlow()
                }
            }
            .create()

        folderDialog.setOnShowListener {
            folderDialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
            if (autoCreateWebImage && autoSelectAndOpenOptionsStarted) {
                folderDialog.getButton(AlertDialog.BUTTON_POSITIVE).postDelayed({
                    if (folderDialog.isShowing && isGalleryAiAutoFlowActive()) {
                        clickViewWithWindowCursor(folderDialog.window, folderDialog.getButton(AlertDialog.BUTTON_POSITIVE), "نقر · إنشاء المجلد")
                    }
                }, humanPauseMillis(850L, 1200L))
            }
        }
        folderDialog.setOnCancelListener {
            if (autoCreateWebImage && isGalleryAiAutoFlowActive()) {
                stopGalleryAiAutoFlow()
            }
        }
        folderDialog.show()
    }

    private fun runSaveToDevice(targets: List<String>, subFolder: String = ImageNetworkHelper.OFOQ_IMAGES_FOLDER) {
        val targetFolder = if (subFolder == ImageNetworkHelper.WEB_IMAGE_FOLDER) {
            "${ImageNetworkHelper.WEB_IMAGE_FOLDER}/${buildWebImageBatchFolderName(targets)}"
        } else {
            subFolder
        }
        val isAiAutoSave = autoSelectAndOpenOptionsStarted
        if (isAiAutoSave) {
            aiAutoSaveInProgress = true
            refreshGalleryAiAutoButton()
        }
        btnDownloadSelected.isEnabled = false
        btnDownloadSelected.text = "جاري التحميل..."
        if (isAiAutoSave) {
            Toast.makeText(
                this,
                "AI Auto: جاري إنشاء مجلد Downloads/$targetFolder أولاً، ثم حفظ الصور داخله.",
                Toast.LENGTH_LONG
            ).show()
        }
        worker.execute {
            var ok = 0
            var retriedSuccessCount = 0
            val failedImageNumbers = mutableListOf<Int>()
            val failedReasons = mutableListOf<String>()
            val savedUris = mutableListOf<Uri>()
            val savedFileNames = mutableListOf<String>()

            val folderPreparedBeforeImages = if (isAiAutoSave) {
                try {
                    ImageNetworkHelper.ensureDownloadsFolderReady(this, targetFolder)
                } catch (_: Exception) {
                    false
                }
            } else {
                true
            }

            if (isAiAutoSave && !folderPreparedBeforeImages) {
                runOnUiThread {
                    btnDownloadSelected.isEnabled = true
                    updateSelectionUi()
                    finishGalleryAiAutoFlow()
                    AlertDialog.Builder(this)
                        .setTitle("تعذر إنشاء مجلد الدفعة")
                        .setMessage(
                            "لم يستطع أفق تجهيز مجلد Downloads/$targetFolder قبل تنزيل الصور. لم نبدأ تنزيل الصور ولم نفتح Freeimage."
                        )
                        .setPositiveButton("حسنًا", null)
                        .show()
                }
                return@execute
            }

            targets.forEachIndexed { idx, url ->
                val customBase = buildFormattedBaseName(url, idx)
                var savedResult: Pair<String, Uri?>? = null
                var attempts = 0
                var lastError = ""

                while (attempts < 3 && savedResult?.first.isNullOrBlank()) {
                    attempts++
                    try {
                        savedResult = ImageNetworkHelper.saveImageToDownloadsWithUri(
                            this,
                            url,
                            pageUrl,
                            selectedFormat,
                            customBase,
                            targetFolder,
                            skipHistory = incognitoSaveEnabled
                        )
                        if (savedResult?.first.isNullOrBlank()) {
                            lastError = "تعذر تنزيل الصورة من المصدر أو إنشاء ملف الحفظ"
                        }
                    } catch (error: Exception) {
                        lastError = error.message ?: error.javaClass.simpleName
                    }

                    if (savedResult?.first.isNullOrBlank() && attempts < 3) {
                        try {
                            Thread.sleep(650L * attempts)
                        } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                            lastError = "تم إيقاف عملية الحفظ"
                            break
                        }
                    }
                }

                val successfulResult = savedResult
                val savedName = successfulResult?.first
                if (savedName.isNullOrBlank()) {
                    failedImageNumbers.add(idx + 1)
                    if (lastError.isNotBlank()) {
                        failedReasons.add("الصورة ${idx + 1}: $lastError")
                    }
                } else {
                    ok++
                    savedFileNames.add(savedName)
                    successfulResult?.second?.let(savedUris::add)
                    if (attempts > 1) retriedSuccessCount++
                }
            }

            val allImagesVerifiedInTargetFolder = isAiAutoSave &&
                savedUris.size == targets.size &&
                ImageNetworkHelper.verifySavedFilesInDownloadsFolder(this, savedUris, targetFolder)

            runOnUiThread {
                btnDownloadSelected.isEnabled = true
                updateSelectionUi()

                val localBatchFolderConfirmed = isAiAutoSave &&
                    targetFolder.isNotBlank() &&
                    targetFolder != ImageNetworkHelper.DOWNLOADS_ROOT_FOLDER &&
                    folderPreparedBeforeImages &&
                    allImagesVerifiedInTargetFolder &&
                    savedUris.size == targets.size &&
                    savedFileNames.size == targets.size &&
                    savedUris.distinct().size == targets.size &&
                    failedImageNumbers.isEmpty()

                if (localBatchFolderConfirmed) {
                    val resolvedAlbumTitle = (
                        customPrefix.ifBlank {
                            aiSuggestedPixivTitle.ifBlank { pageTitle }
                        }
                    ).replace(Regex("\\s+"), " ").trim().take(80).ifBlank { "OfoqImages" }
                    if (FreeimageUploadStore.hasCreatedAlbumTitle(this, resolvedAlbumTitle)) {
                        AppSessionData.resetPendingFreeimageUpload()
                        finishGalleryAiAutoFlow()
                        Toast.makeText(
                            this,
                            "توقف Ofoq Smart Brain: الألبوم «$resolvedAlbumTitle» تم إنشاؤه مسبقًا على Freeimage. لن ننشئ ألبومًا بنفس الاسم مرتين.",
                            Toast.LENGTH_LONG
                        ).show()
                        return@runOnUiThread
                    }
                    AppSessionData.resetPendingFreeimageUpload()
                    AppSessionData.pendingFreeimageBatchId = "ofoq_ai_auto_${System.currentTimeMillis()}"
                    AppSessionData.pendingFreeimageExpectedCount = savedUris.size
                    AppSessionData.pendingFreeimageFileNames = savedFileNames.toList()
                    AppSessionData.pendingFreeimageBatchUris = savedUris.toList()
                    AppSessionData.pendingFreeimageLocalFolderPath = "Downloads/$targetFolder"
                    AppSessionData.pendingFreeimageSavedCount = savedUris.size
                    AppSessionData.pendingFreeimageLocalFolderReady = true
                    AppSessionData.pendingFreeimageAlbumTitle = resolvedAlbumTitle
                    AppSessionData.pendingFreeimageAlbumDescription =
                        PixivFoldersStore.extractEnglishOnlyTags(aiSuggestedPixivTags, 30)
                            .joinToString(", ")
                    AppSessionData.pendingFreeimageAutoUpload = true
                    AppSessionData.pendingFreeimageCreateAlbumFirst = true
                    AppSessionData.pendingFreeimageAlbumSubmitted = false
                    AppSessionData.pendingFreeimageAlbumCreatedUrl = ""
                    AppSessionData.pendingFreeimageAlbumMenuOpened = false
                    AppSessionData.aiAutoTaskRunning = true
                    AppSessionData.galleryAiAutoActive = false
                    autoSelectAndOpenOptionsPending = false
                    autoSelectAndOpenOptionsStarted = false
                    aiAutoSaveInProgress = false
                    refreshGalleryAiAutoButton()

                    val savedFreeimageProfile = AppSettingsStore.getFreeimageProfileUrl(this)
                        .ifBlank { "https://freeimage.host/" }
                    Toast.makeText(
                        this,
                        "أكد Android وجود مجلد Downloads/$targetFolder (${savedUris.size}/${targets.size}). الآن نفتح صفحتك الرئيسية على Freeimage لإنشاء الألبوم وتجهيز القائمة.",
                        Toast.LENGTH_LONG
                    ).show()
                    val browserIntent = Intent(this, BrowserActivity::class.java).apply {
                        putExtra(BrowserActivity.EXTRA_INITIAL_URL, savedFreeimageProfile)
                        flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                    startActivity(browserIntent)
                    finish()
                    return@runOnUiThread
                }

                if (isAiAutoSave) {
                    finishGalleryAiAutoFlow()
                }

                val shownFolderPath = if (targetFolder == ImageNetworkHelper.DOWNLOADS_ROOT_FOLDER) {
                    "Downloads"
                } else {
                    "Downloads/$targetFolder"
                }
                val resultText = buildString {
                    append("نتيجة حفظ الصور: $ok من ${targets.size}")
                    if (failedImageNumbers.isNotEmpty()) {
                        append("\nفشل حفظ ${failedImageNumbers.size} صورة (الأرقام: ${failedImageNumbers.joinToString(", ")})")
                    }
                    if (isAiAutoSave && !folderPreparedBeforeImages) {
                        append("\nتعذر إنشاء مجلد الدفعة Downloads/$targetFolder؛ لم نفتح Freeimage.")
                    } else if (isAiAutoSave && !allImagesVerifiedInTargetFolder) {
                        append("\nAndroid لم يؤكد أن كل الصور موجودة داخل مجلد الدفعة نفسه؛ لذلك لم نفتح Freeimage.")
                    }
                    if (retriedSuccessCount > 0) {
                        append("\nنجحت $retriedSuccessCount صورة بعد إعادة المحاولة")
                    }
                    append("\nالمجلد: $shownFolderPath")
                    if (failedReasons.isNotEmpty()) {
                        append("\n")
                        append(failedReasons.take(3).joinToString("\n"))
                    }
                }

                if (failedImageNumbers.isNotEmpty() ||
                    (isAiAutoSave && savedUris.size != targets.size) ||
                    (isAiAutoSave && !localBatchFolderConfirmed)
                ) {
                    AlertDialog.Builder(this)
                        .setTitle("اكتمل الحفظ مع وجود ملاحظات")
                        .setMessage(resultText)
                        .setPositiveButton("حسنًا", null)
                        .show()
                } else {
                    Toast.makeText(this, resultText.replace("\n", " · "), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun runSaveZip(targets: List<String>) {
        showGalleryNotice("جاري إنشاء ملف ZIP...", 0L, showSpinner = true)
        worker.execute {
            val baseNames = targets.mapIndexed { idx, url -> buildFormattedBaseName(url, idx) }
            val zipName = ImageNetworkHelper.exportZipToDownloads(this, targets, pageUrl, baseNames, "OfoqImages", skipHistory = incognitoSaveEnabled)
            runOnUiThread {
                if (zipName != null) {
                    showGalleryNotice("تم حفظ $zipName في Downloads/OfoqImages", 3600L)
                } else {
                    showGalleryNotice("تعذر إنشاء ملف ZIP", 3000L)
                }
            }
        }
    }

    private fun runSaveAndOpenImgbb(targets: List<String>) {
        showImgbbAlbumAndTitleDialog(targets)
    }

    private fun runUnifiedImgbbUpload(targets: List<String>) {
        if (targets.isEmpty()) return
        val keyReady = ImgBBUploader.isConfigured(this)
        val albumsCount = ImgbbAlbumsStore.getAlbums(this).size
        val choices = arrayOf(
            if (keyReady) "رفع مباشر عبر ImgBB API (فوري + نسخ الروابط)" else "رفع مباشر عبر ImgBB API (إضافة المفتاح ثم الرفع)",
            "رفع وإنشاء ألبوم في متصفح ImgBB (تلقائي)",
            "إدارة ألبومات ImgBB ($albumsCount)"
        )
        val modeDlg = AlertDialog.Builder(this)
            .setTitle("رفع إلى ImgBB (${targets.size} صورة)")
            .setItems(choices) { _, which ->
                when (which) {
                    0 -> showImgbbAlbumAndTitleDialog(targets, useDirectApi = true)
                    1 -> showImgbbAlbumAndTitleDialog(targets, useDirectApi = false)
                    else -> showImgbbAlbumsManagerDialog()
                }
            }
            .setNegativeButton("إلغاء", null)
            .create()
        modeDlg.setOnShowListener {
            modeDlg.window?.setBackgroundDrawable(roundedBackground("#1B1C24", 20, "#3F3F46", 1))
            applyDarkDialogButtonContrast(modeDlg)
        }
        modeDlg.show()
    }

    private fun promptQuickImgbbApiKey(onSaved: () -> Unit) {
        val input = EditText(this).apply {
            hint = "أدخل مفتاح ImgBB API Key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(ImgBBKeyStore.get(this@GalleryActivity))
            setTextColor(Color.parseColor("#FFFFFF"))
            setHintTextColor(Color.parseColor("#71717A"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundedBackground("#121318", 12, "#3F3F46", 1)
            setSelection(text.length)
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle("إعداد مفتاح ImgBB API")
            .setMessage("يُحفظ المفتاح مشفراً على جهازك فقط. يمكنك جلبه من api.imgbb.com.")
            .setView(input)
            .setPositiveButton("حفظ والمتابعة", null)
            .setNegativeButton("إلغاء", null)
            .create()
        dlg.setOnShowListener {
            dlg.window?.setBackgroundDrawable(roundedBackground("#1B1C24", 20, "#3F3F46", 1))
            applyDarkDialogButtonContrast(dlg)
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val key = input.text.toString().trim()
                if (key.isBlank()) {
                    input.error = "أدخل مفتاح ImgBB"
                    return@setOnClickListener
                }
                ImgBBKeyStore.save(this, key)
                dlg.dismiss()
                Toast.makeText(this, "تم حفظ مفتاح ImgBB", Toast.LENGTH_SHORT).show()
                onSaved()
            }
        }
        dlg.show()
    }

    private fun runDirectApiImgbbUpload(
        targets: List<String>,
        selectedAlbum: ImgbbAlbumRecord? = null,
        customTitlePrefix: String = "",
        expirationSeconds: Int = 0
    ) {
        if (!ImgBBUploader.isConfigured(this)) {
            promptQuickImgbbApiKey {
                runDirectApiImgbbUpload(targets, selectedAlbum, customTitlePrefix, expirationSeconds)
            }
            return
        }
        val deduped = ImgbbAlbumsStore.filterNotYetUploadedUrls(this, targets)
        val freshTargets = deduped.first
        val skippedCount = deduped.second
        if (freshTargets.isEmpty()) {
            Toast.makeText(
                this,
                "جميع الصور المختارة ($skippedCount صورة) مرفوعة مسبقاً على ImgBB — تم منع التكرار تلقائياً",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val folderTitle = selectedAlbum?.title ?: ImgbbAlbumsStore.formatShortAlbumTitle(
            customTitlePrefix.ifBlank { aiSuggestedPixivTitle.ifBlank { pageTitle } }
        )
        val targetAlbum = selectedAlbum ?: ImgbbAlbumsStore.findOrCreateAlbum(
            this,
            folderTitle,
            ImgbbAlbumsStore.filterEnglishTagsCsv(aiSuggestedPixivTags, folderTitle, 18),
            "public",
            "",
            pageUrl
        )
        showImgbbPrepBanner(0, freshTargets.size, "جاري الرفع عبر ImgBB API (0/${freshTargets.size})...")

        worker.execute {
            val uploadedLinks = mutableListOf<String>()
            val failedReasons = mutableListOf<String>()
            freshTargets.forEachIndexed { idx, url ->
                val fetched = ImageNetworkHelper.fetchBytes(url, pageUrl)
                if (fetched == null || fetched.first.isEmpty()) {
                    failedReasons.add("الصورة ${idx + 1}: تعذر تنزيل البيانات من المصدر")
                } else {
                    val mimeExt = when {
                        fetched.second.contains("png", true) -> "png"
                        fetched.second.contains("webp", true) -> "webp"
                        fetched.second.contains("gif", true) -> "gif"
                        else -> inferExt(url)
                    }
                    val cleanPrefix = customTitlePrefix.trim()
                    val base = when {
                        cleanPrefix.isNotEmpty() && freshTargets.size == 1 -> cleanPrefix
                        cleanPrefix.isNotEmpty() -> "${cleanPrefix}_${idx + 1}"
                        else -> buildFormattedBaseName(url, idx)
                    }
                    val uploadRes = ImgBBUploader.uploadBytes(
                        this,
                        fetched.first,
                        "$base.$mimeExt",
                        expirationSeconds
                    )
                    if (uploadRes.success) {
                        val link = uploadRes.directUrl.ifBlank { uploadRes.displayUrl }
                        if (link.isNotBlank()) uploadedLinks.add(link)
                        ImgbbAlbumsStore.addItem(
                            this,
                            title = base,
                            imageUrl = link.ifBlank { uploadRes.viewerUrl },
                            albumId = targetAlbum?.id.orEmpty(),
                            sourceUrl = url
                        )
                    } else {
                        failedReasons.add("الصورة ${idx + 1}: ${uploadRes.errorMessage.ifBlank { "فشل الرفع" }}")
                    }
                }
                val doneNow = idx + 1
                runOnUiThread {
                    showImgbbPrepBanner(
                        doneNow,
                        freshTargets.size,
                        "جاري الرفع عبر ImgBB API ($doneNow/${freshTargets.size})..."
                    )
                }
            }
            runOnUiThread {
                hideImgbbPrepBanner()
                if (uploadedLinks.isNotEmpty()) {
                    val allLinksText = uploadedLinks.joinToString("\n")
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("ImgBB Direct URLs", allLinksText))
                }
                val summary = buildString {
                    append("تم رفع ${uploadedLinks.size} من أصل ${freshTargets.size} صورة عبر ImgBB API.")
                    if (skippedCount > 0) append("\nتم تخطي $skippedCount صورة مرفوعة مسبقاً.")
                    if (targetAlbum != null) append("\nالمجموعة المحلية: ${targetAlbum.title}")
                    if (uploadedLinks.isNotEmpty()) {
                        append("\n\nتم نسخ الروابط المباشرة للحافظة:")
                        append("\n")
                        append(uploadedLinks.take(5).joinToString("\n"))
                        if (uploadedLinks.size > 5) append("\n... (+${uploadedLinks.size - 5} رابط)")
                    }
                    if (failedReasons.isNotEmpty()) {
                        append("\n\nملاحظات الفشل:\n")
                        append(failedReasons.take(4).joinToString("\n"))
                    }
                }
                val dlgBuilder = AlertDialog.Builder(this@GalleryActivity)
                    .setTitle(if (uploadedLinks.isNotEmpty()) "نتيجة الرفع إلى ImgBB" else "تعذر الرفع إلى ImgBB")
                    .setMessage(summary)
                    .setPositiveButton("حسنًا", null)
                if (uploadedLinks.isNotEmpty()) {
                    val allLinksText = uploadedLinks.joinToString("\n")
                    dlgBuilder.setNeutralButton("مشاركة الروابط") { _, _ ->
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, allLinksText)
                        }
                        startActivity(Intent.createChooser(shareIntent, "مشاركة روابط ImgBB"))
                    }
                }
                dlgBuilder.show()
            }
        }
    }

    private fun showImgbbAlbumAndTitleDialog(
        targets: List<String>,
        useDirectApi: Boolean = false
    ) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_imgbb_setup)
        dialog.window?.apply {
            val widthPx = (resources.displayMetrics.widthPixels * 0.92f).toInt()
                .coerceAtMost(dp(420))
            setLayout(widthPx, WindowManager.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.CENTER)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }

        val tvTitle = dialog.findViewById<TextView>(R.id.tvImgbbModalTitle)
        val btnClose = dialog.findViewById<ImageButton>(R.id.btnImgbbModalClose)
        val etPrefix = dialog.findViewById<EditText>(R.id.etImgbbTitlePrefix)
        val btnQuickNewAlbum = dialog.findViewById<TextView>(R.id.btnImgbbQuickNewAlbum)
        val spAlbum = dialog.findViewById<Spinner>(R.id.spImgbbAlbum)
        val rowNewAlbum = dialog.findViewById<View>(R.id.rowImgbbQuickAlbumInput)
        val etNewAlbumName = dialog.findViewById<EditText>(R.id.etImgbbNewAlbumName)
        val btnCreateAlbum = dialog.findViewById<Button>(R.id.btnImgbbCreateAlbumSubmit)
        val spExpiration = dialog.findViewById<Spinner>(R.id.spImgbbExpiration)
        val btnConfirm = dialog.findViewById<Button>(R.id.btnImgbbConfirmUpload)
        val btnCancel = dialog.findViewById<Button>(R.id.btnImgbbCancel)

        tvTitle.text = "رفع ${targets.size} صور إلى ImgBB"
        etPrefix.setText(
            ImgbbAlbumsStore.formatShortAlbumTitle(
                aiSuggestedPixivTitle.ifBlank { pageTitle }
            ).take(60)
        )

        val albumsList = ImgbbAlbumsStore.getAlbums(this).toMutableList()
        fun makeDarkSpinnerAdapter(items: List<String>): ArrayAdapter<String> {
            return object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val tv = super.getView(position, convertView, parent) as TextView
                    tv.setTextColor(Color.parseColor("#FFFFFF"))
                    tv.textSize = 12f
                    tv.setPadding(dp(8), dp(6), dp(8), dp(6))
                    return tv
                }

                override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val tv = super.getDropDownView(position, convertView, parent) as TextView
                    tv.setBackgroundColor(Color.parseColor("#181920"))
                    tv.setTextColor(Color.parseColor("#F4F4F5"))
                    tv.textSize = 12.5f
                    tv.setPadding(dp(14), dp(12), dp(14), dp(12))
                    return tv
                }
            }
        }

        fun refreshAlbumSpinner(selectAlbumId: String? = null) {
            val labels = mutableListOf("بدون ألبوم")
            albumsList.forEach { labels.add(it.title) }
            spAlbum.adapter = makeDarkSpinnerAdapter(labels)
            val idx = if (!selectAlbumId.isNullOrBlank()) {
                val found = albumsList.indexOfFirst { it.id == selectAlbumId }
                if (found >= 0) found + 1 else 0
            } else {
                0
            }
            spAlbum.setSelection(idx)
        }
        refreshAlbumSpinner()

        val expLabels = listOf(
            "بدون حذف تلقائي",
            "10 دقائق",
            "ساعة واحدة",
            "يوم واحد",
            "أسبوع واحد",
            "شهر واحد"
        )
        val expValues = listOf(0, 600, 3600, 86400, 604800, 2592000)
        spExpiration.adapter = makeDarkSpinnerAdapter(expLabels)
        spExpiration.setSelection(0)

        btnQuickNewAlbum.setOnClickListener {
            rowNewAlbum.visibility = if (rowNewAlbum.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            if (rowNewAlbum.visibility == View.VISIBLE) etNewAlbumName.requestFocus()
        }

        btnCreateAlbum.setOnClickListener {
            val title = etNewAlbumName.text.toString().trim()
            val created = ImgbbAlbumsStore.createAlbum(this, title)
            if (created != null) {
                albumsList.add(0, created)
                refreshAlbumSpinner(created.id)
                etNewAlbumName.text.clear()
                rowNewAlbum.visibility = View.GONE
                Toast.makeText(this, "تم إنشاء ألبوم: ${created.title}", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "يرجى إدخال عنوان صالح للألبوم", Toast.LENGTH_SHORT).show()
            }
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        btnCancel.setOnClickListener { dialog.dismiss() }

        btnConfirm.setOnClickListener {
            val customTitle = etPrefix.text.toString().trim()
            val selAlbumPos = spAlbum.selectedItemPosition
            val selectedAlbum = if (selAlbumPos in 1..albumsList.size) albumsList[selAlbumPos - 1] else null
            val expSec = expValues.getOrElse(spExpiration.selectedItemPosition) { 0 }
            dialog.dismiss()

            if (useDirectApi) {
                runDirectApiImgbbUpload(targets, selectedAlbum, customTitle, expSec)
                return@setOnClickListener
            }

            val deduped = ImgbbAlbumsStore.filterNotYetUploadedUrls(this, targets)
            val freshTargets = deduped.first
            val skippedCount = deduped.second
            if (freshTargets.isEmpty()) {
                Toast.makeText(
                    this,
                    "جميع الصور المختارة ($skippedCount صورة) مرفوعة مسبقاً على ImgBB — تم منع التكرار تلقائياً",
                    Toast.LENGTH_LONG
                ).show()
                return@setOnClickListener
            }
            val subFolder = if (selectedAlbum != null) {
                val safeDir = selectedAlbum.title.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").take(36).ifBlank { "ImgBB" }
                "OfoqImages/ImgBB_$safeDir"
            } else {
                "OfoqImages"
            }
            showImgbbPrepBanner(0, freshTargets.size, "جاري تجهيز الصور للرفع إلى ImgBB (0/${freshTargets.size})...")
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Ofoq ImgBB URLs", freshTargets.joinToString("\n")))
            worker.execute {
                var ok = 0
                val savedUris = mutableListOf<Uri>()
                val savedSourceUrls = mutableListOf<String>()
                freshTargets.forEachIndexed { idx, url ->
                    val itemTitle = when {
                        customTitle.isNotEmpty() && freshTargets.size == 1 -> customTitle
                        customTitle.isNotEmpty() -> "${customTitle}_${idx + 1}"
                        else -> buildFormattedBaseName(url, idx)
                    }
                    val saved = ImageNetworkHelper.saveImageToDownloadsWithUri(this, url, pageUrl, selectedFormat, itemTitle, subFolder)
                    if (saved?.second != null) {
                        ok++
                        savedUris.add(saved.second!!)
                        savedSourceUrls.add(url)
                    }
                    val doneNow = idx + 1
                    runOnUiThread {
                        showImgbbPrepBanner(
                            doneNow,
                            freshTargets.size,
                            "جاري تجهيز الصور للرفع إلى ImgBB ($doneNow/${freshTargets.size})..."
                        )
                    }
                }
                runOnUiThread {
                    hideImgbbPrepBanner()
                    if (savedUris.isEmpty()) {
                        Toast.makeText(
                            this@GalleryActivity,
                            "تعذر تجهيز أي صورة للرفع إلى ImgBB. لم يتم فتح المتصفح أو بدء إنشاء الألبوم.",
                            Toast.LENGTH_LONG
                        ).show()
                        return@runOnUiThread
                    }
                    if (savedUris.size < freshTargets.size) {
                        Toast.makeText(
                            this@GalleryActivity,
                            "تم تجهيز ${savedUris.size} صورة فقط من أصل ${freshTargets.size}. سيقتصر الرفع على الصور التي تم حفظها بنجاح.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    val shortTitle = ImgbbAlbumsStore.formatShortAlbumTitle(
                        customTitle.ifBlank { selectedAlbum?.title ?: pageTitle }
                    )
                    val tagsCsv = ImgbbAlbumsStore.filterEnglishTagsCsv(
                        aiSuggestedPixivTags,
                        shortTitle,
                        24
                    )
                    val shouldCreateRemoteAlbum = selectedAlbum == null || selectedAlbum.albumUrl.isBlank()
                    AppSessionData.pendingImgbbAlbumTitle = if (shouldCreateRemoteAlbum) shortTitle else null
                    AppSessionData.pendingImgbbAlbumDesc = if (shouldCreateRemoteAlbum) tagsCsv else null
                    AppSessionData.pendingImgbbImageUrls = if (shouldCreateRemoteAlbum) freshTargets.take(6) else emptyList()
                    AppSessionData.pendingImgbbAlbumPrivacy = "public"
                    AppSessionData.pendingImgbbBatchUris = savedUris
                    AppSessionData.pendingImgbbSourceUrls = savedSourceUrls
                    AppSessionData.pendingImgbbBatchFolderTitle = shortTitle
                    AppSessionData.pendingImgbbBatchTotal = savedUris.size
                    AppSessionData.pendingImgbbCreateAlbumAfterUpload = shouldCreateRemoteAlbum
                    AppSessionData.pendingImgbbUploadStarted = false
                    AppSessionData.pendingImgbbUploadFinished = false
                    AppSessionData.pendingImgbbAlbumCreateStarted = false
                    AppSessionData.pendingImgbbBaselineCaptured = false
                    AppSessionData.pendingImgbbExistingImageKeys = emptyList()
                    AppSessionData.pendingReturnPixivUrl = pageUrl

                    val destUrl = if (!selectedAlbum?.albumUrl.isNullOrBlank()) {
                        selectedAlbum!!.albumUrl
                    } else {
                        AppSettingsStore.getImgbbProfileUrl(this).ifBlank { "https://imgbb.com/" }
                    }
                    val skipMsg = if (skippedCount > 0) " (تم تخطي $skippedCount مرفوعة مسبقاً)" else ""
                    Toast.makeText(
                        this,
                        "تم حفظ $ok صورة جديدة بعنوان مخصص$skipMsg — جاري فتح ImgBB",
                        Toast.LENGTH_LONG
                    ).show()
                    val intent = Intent(this, BrowserActivity::class.java).apply {
                        putExtra(BrowserActivity.EXTRA_INITIAL_URL, destUrl)
                        flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                    autoSelectAndOpenOptionsStarted = false
                    aiAutoFilenameEditorOpened = false
                    startActivity(intent)
                }
            }
        }

        dialog.setOnShowListener {
            if (autoSelectAndOpenOptionsStarted) {
                btnConfirm.postDelayed({
                    if (!isFinishing && !isDestroyed && dialog.isShowing) {
                        clickViewWithWindowCursor(dialog.window, btnConfirm, "نقر · تأكيد رفع ImgBB")
                    }
                }, 600L)
            }
        }
        dialog.show()
    }

    private fun promptCreateImgbbAlbumDialog(onCreated: (ImgbbAlbumRecord?) -> Unit) {
        val etAlbumName = EditText(this).apply {
            hint = "عنوان ألبوم ImgBB الجديد"
        }
        AlertDialog.Builder(this)
            .setTitle("إنشاء ألبوم ImgBB جديد")
            .setView(etAlbumName)
            .setPositiveButton("إنشاء الألبوم") { _, _ ->
                val created = ImgbbAlbumsStore.createAlbum(this, etAlbumName.text.toString())
                if (created != null) {
                    Toast.makeText(this, "تم إنشاء ألبوم: ${created.title}", Toast.LENGTH_SHORT).show()
                    onCreated(created)
                } else {
                    Toast.makeText(this, "يرجى إدخال عنوان صالح للألبوم", Toast.LENGTH_SHORT).show()
                    onCreated(null)
                }
            }
            .setNegativeButton("إلغاء") { _, _ -> onCreated(null) }
            .show()
    }

    private fun promptImgbbTitleAndUpload(
        targets: List<String>,
        album: ImgbbAlbumRecord?,
        createRemoteAlbumAfterUpload: Boolean = false
    ) {
        val etTitle = EditText(this).apply {
            hint = if (targets.size == 1) "عنوان الصورة على ImgBB" else "بادئة عنوان الصور (اختياري)"
            setText(
                ImgbbAlbumsStore.formatShortAlbumTitle(
                    aiSuggestedPixivTitle.ifBlank { pageTitle }
                ).take(60)
            )
        }
        val subtitle = when {
            album != null -> "الألبوم: ${album.title}"
            createRemoteAlbumAfterUpload -> "سيتم إنشاء ألبوم بعد اكتمال رفع الصور"
            else -> "بدون ألبوم"
        }
        val titleDialog = AlertDialog.Builder(this)
            .setTitle("تعديل عنوان الصور — $subtitle")
            .setView(etTitle)
            .setPositiveButton("حفظ وفتح ImgBB") { _, _ ->
                val deduped = ImgbbAlbumsStore.filterNotYetUploadedUrls(this, targets)
                val freshTargets = deduped.first
                val skippedCount = deduped.second
                if (freshTargets.isEmpty()) {
                    Toast.makeText(
                        this,
                        "جميع الصور المختارة ($skippedCount صورة) مرفوعة مسبقاً على ImgBB — تم منع التكرار تلقائياً",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setPositiveButton
                }
                val customTitle = etTitle.text.toString().trim()
                val subFolder = if (album != null) {
                    val safeDir = album.title.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").take(36).ifBlank { "ImgBB" }
                    "OfoqImages/ImgBB_$safeDir"
                } else {
                    "OfoqImages"
                }
                showImgbbPrepBanner(0, freshTargets.size, "جاري تجهيز الصور للرفع إلى ImgBB (0/${freshTargets.size})...")
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Ofoq ImgBB URLs", freshTargets.joinToString("\n")))
                worker.execute {
                    var ok = 0
                    val savedUris = mutableListOf<Uri>()
                    val savedSourceUrls = mutableListOf<String>()
                    freshTargets.forEachIndexed { idx, url ->
                        val itemTitle = when {
                            customTitle.isNotEmpty() && freshTargets.size == 1 -> customTitle
                            customTitle.isNotEmpty() -> "${customTitle}_${idx + 1}"
                            else -> buildFormattedBaseName(url, idx)
                        }
                        val saved = ImageNetworkHelper.saveImageToDownloadsWithUri(this, url, pageUrl, selectedFormat, itemTitle, subFolder)
                        if (saved?.second != null) {
                            ok++
                            savedUris.add(saved.second!!)
                            savedSourceUrls.add(url)
                        }
                        val doneNow = idx + 1
                        runOnUiThread {
                            showImgbbPrepBanner(
                                doneNow,
                                freshTargets.size,
                                "جاري تجهيز الصور للرفع إلى ImgBB ($doneNow/${freshTargets.size})..."
                            )
                        }
                    }
                    runOnUiThread {
                        hideImgbbPrepBanner()
                        if (savedUris.isEmpty()) {
                            Toast.makeText(
                                this@GalleryActivity,
                                "تعذر تجهيز أي صورة للرفع إلى ImgBB. لم يتم فتح المتصفح أو بدء إنشاء الألبوم.",
                                Toast.LENGTH_LONG
                            ).show()
                            return@runOnUiThread
                        }
                        if (savedUris.size < freshTargets.size) {
                            Toast.makeText(
                                this@GalleryActivity,
                                "تم تجهيز ${savedUris.size} صورة فقط من أصل ${freshTargets.size}. سيقتصر الرفع على الصور التي تم حفظها بنجاح.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        val shortTitle = ImgbbAlbumsStore.formatShortAlbumTitle(
                            customTitle.ifBlank { album?.title ?: pageTitle }
                        )
                        val tagsCsv = ImgbbAlbumsStore.filterEnglishTagsCsv(
                            aiSuggestedPixivTags,
                            shortTitle,
                            24
                        )
                        val shouldCreateRemoteAlbum = createRemoteAlbumAfterUpload ||
                            (album != null && album.albumUrl.isBlank())
                        AppSessionData.pendingImgbbAlbumTitle = if (shouldCreateRemoteAlbum) shortTitle else null
                        AppSessionData.pendingImgbbAlbumDesc = if (shouldCreateRemoteAlbum) tagsCsv else null
                        AppSessionData.pendingImgbbImageUrls = if (shouldCreateRemoteAlbum) freshTargets.take(6) else emptyList()
                        AppSessionData.pendingImgbbAlbumPrivacy = "public"
                        AppSessionData.pendingImgbbBatchUris = savedUris
                        AppSessionData.pendingImgbbSourceUrls = savedSourceUrls
                        AppSessionData.pendingImgbbBatchFolderTitle = shortTitle
                        AppSessionData.pendingImgbbBatchTotal = savedUris.size
                        AppSessionData.pendingImgbbCreateAlbumAfterUpload = shouldCreateRemoteAlbum
                        AppSessionData.pendingImgbbUploadStarted = false
                        AppSessionData.pendingImgbbUploadFinished = false
                        AppSessionData.pendingImgbbAlbumCreateStarted = false
                        AppSessionData.pendingImgbbBaselineCaptured = false
                        AppSessionData.pendingImgbbExistingImageKeys = emptyList()
                        AppSessionData.pendingReturnPixivUrl = pageUrl

                        val destUrl = if (!album?.albumUrl.isNullOrBlank()) {
                            album!!.albumUrl
                        } else {
                            AppSettingsStore.getImgbbProfileUrl(this).ifBlank { "https://imgbb.com/" }
                        }
                        val skipMsg = if (skippedCount > 0) " (تم تخطي $skippedCount مرفوعة مسبقاً)" else ""
                        Toast.makeText(
                            this,
                            "تم حفظ $ok صورة جديدة بعنوان مخصص$skipMsg — جاري فتح ImgBB",
                            Toast.LENGTH_LONG
                        ).show()
                        val intent = Intent(this, BrowserActivity::class.java).apply {
                            putExtra(BrowserActivity.EXTRA_INITIAL_URL, destUrl)
                            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                        autoSelectAndOpenOptionsStarted = false
                        aiAutoFilenameEditorOpened = false
                        startActivity(intent)
                    }
                }
            }
            .setNegativeButton("إلغاء", null)
            .create()

        titleDialog.setOnShowListener {
            if (autoSelectAndOpenOptionsStarted) {
                titleDialog.getButton(AlertDialog.BUTTON_POSITIVE).postDelayed({
                    if (titleDialog.isShowing) {
                        clickViewWithWindowCursor(titleDialog.window, titleDialog.getButton(AlertDialog.BUTTON_POSITIVE), "نقر · بدء إنشاء الألبوم")
                    }
                }, 600L)
            }
        }
        titleDialog.show()
    }

    private fun showImgbbAlbumsManagerDialog() {
        val albums = ImgbbAlbumsStore.getAlbums(this)
        val rows = mutableListOf("+ إنشاء ألبوم جديد")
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

    private fun showImgbbAlbumActionsDialog(album: ImgbbAlbumRecord) {
        val items = ImgbbAlbumsStore.getItems(this, album.id)
        val actions = arrayOf(
            "تعديل عنوان الألبوم",
            "تعديل عناوين الصور (${items.size})",
            "نسخ روابط صور الألبوم",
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
                    2 -> {
                        if (items.isEmpty()) {
                            Toast.makeText(this, "لا توجد روابط لنسخها في هذا الألبوم", Toast.LENGTH_SHORT).show()
                        } else {
                            val formats = arrayOf(
                                "روابط مباشرة (Direct)" to "direct",
                                "كود HTML (<img ... />)" to "html",
                                "BBCode ([img]...[/img])" to "bbcode",
                                "Markdown (![title](url))" to "markdown",
                                "صفحات العرض / المصدر" to "viewer"
                            )
                            AlertDialog.Builder(this)
                                .setTitle("تصدير روابط «${album.title}» (${items.size})")
                                .setItems(formats.map { it.first }.toTypedArray()) { _, fmtIdx ->
                                    val formatted = ImgbbAlbumsStore.formatAlbumLinks(album.title, items, formats[fmtIdx].second)
                                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText(album.title, formatted))
                                    Toast.makeText(this, "تم نسخ ${items.size} رابط من ألبوم ${album.title}", Toast.LENGTH_SHORT).show()
                                }
                                .setNegativeButton("رجوع", null)
                                .show()
                        }
                    }
                    3 -> {
                        val destUrl = album.albumUrl.ifBlank { "https://imgbb.com/" }
                        startActivity(Intent(this, BrowserActivity::class.java).apply {
                            putExtra(BrowserActivity.EXTRA_INITIAL_URL, destUrl)
                            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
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

    private fun runSaveAndShare(targets: List<String>) {
        Toast.makeText(this, "جاري تجهيز المشاركة...", Toast.LENGTH_SHORT).show()
        worker.execute {
            val uris = ArrayList<Uri>()
            targets.forEachIndexed { idx, url ->
                val customBase = buildFormattedBaseName(url, idx)
                val res = ImageNetworkHelper.saveImageToDownloadsWithUri(this, url, pageUrl, selectedFormat, customBase, "OfoqImages")
                res?.second?.let { uris.add(it) }
            }
            runOnUiThread {
                if (uris.isEmpty()) {
                    Toast.makeText(this, "تعذر تجهيز الملفات للمشاركة", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                val shareIntent = if (uris.size == 1) {
                    Intent(Intent.ACTION_SEND).apply {
                        type = "image/*"
                        putExtra(Intent.EXTRA_STREAM, uris[0])
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                } else {
                    Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                        type = "image/*"
                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
                startActivity(Intent.createChooser(shareIntent, "مشاركة الصور"))
            }
        }
    }

    private fun openLightbox(startIndex: Int) {
        if (visibleImages.isEmpty()) return
        var currentIndex = startIndex
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_lightbox)

        val ivFull = dialog.findViewById<ImageView>(R.id.ivLightboxFull)
        val tvInfo = dialog.findViewById<TextView>(R.id.tvLightboxInfo)
        val btnSelect = dialog.findViewById<Button>(R.id.btnLightboxSelect)
        val btnImgbb = dialog.findViewById<Button>(R.id.btnLightboxImgbb)
        val btnDownload = dialog.findViewById<Button>(R.id.btnLightboxDownload)

        fun renderSlide() {
            val url = visibleImages[currentIndex]
            tvInfo.text = "${currentIndex + 1} / ${visibleImages.size}"
            btnSelect.text = if (selectedUrls.contains(url)) "محددة ✓" else "تحديد"
            ivFull.setImageDrawable(null)
            ImageNetworkHelper.loadBitmap(url, pageUrl, 1600) { bmp ->
                if (bmp != null) {
                    ivFull.setImageBitmap(bmp)
                    tvInfo.text = "${currentIndex + 1} / ${visibleImages.size} · ${bmp.width}×${bmp.height}"
                }
            }
        }

        dialog.findViewById<Button>(R.id.btnLightboxClose).setOnClickListener { dialog.dismiss() }
        dialog.findViewById<Button>(R.id.btnLightboxPrev).setOnClickListener {
            currentIndex = (currentIndex - 1 + visibleImages.size) % visibleImages.size
            renderSlide()
        }
        dialog.findViewById<Button>(R.id.btnLightboxNext).setOnClickListener {
            currentIndex = (currentIndex + 1) % visibleImages.size
            renderSlide()
        }
        btnSelect.setOnClickListener {
            val url = visibleImages[currentIndex]
            if (selectedUrls.contains(url)) selectedUrls.remove(url) else selectedUrls.add(url)
            adapter.notifyItemChanged(currentIndex)
            updateSelectionUi()
            renderSlide()
        }
        btnImgbb.setOnClickListener {
            runUnifiedImgbbUpload(listOf(visibleImages[currentIndex]))
        }
        btnDownload.setOnClickListener {
            showDownloadOptionsDialog(listOf(visibleImages[currentIndex]))
        }

        renderSlide()
        dialog.show()
    }

    private fun handleCardSelectOrRange(position: Int, url: String) {
        if (rangeMode) {
            val anchor = rangeAnchorIndex
            if (anchor == null) {
                rangeAnchorIndex = position
                selectedUrls.add(url)
                showGalleryNotice("تم تحديد البداية — اضغط آخر صورة لتحديد النطاق", 2600L)
                adapter.notifyItemChanged(position)
            } else {
                val start = min(anchor, position)
                val end = max(anchor, position)
                for (i in start..end) {
                    visibleImages.getOrNull(i)?.let { selectedUrls.add(it) }
                }
                rangeAnchorIndex = null
                adapter.notifyDataSetChanged()
            }
        } else {
            if (selectedUrls.contains(url)) selectedUrls.remove(url) else selectedUrls.add(url)
            adapter.notifyItemChanged(position)
        }
        updateSelectionUi()
    }

    private inner class GalleryAdapter : RecyclerView.Adapter<GalleryViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GalleryViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_gallery_image, parent, false)
            return GalleryViewHolder(v)
        }

        override fun getItemCount(): Int = visibleImages.size

        private fun formatBytesCompact(bytes: Long): String {
            if (bytes <= 0L) return ""
            return when {
                bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
                bytes >= 1024L -> String.format(Locale.US, "%d KB", (bytes / 1024L).coerceAtLeast(1L))
                else -> "$bytes B"
            }
        }

        override fun onBindViewHolder(holder: GalleryViewHolder, position: Int) {
            val url = visibleImages[position]
            holder.boundUrl = url
            holder.ivThumb.setImageDrawable(null)
            val cachedDims = dimensionsMap[url]
            val fmtLabel = formatMap[url]?.takeIf { it.isNotBlank() } ?: inferExt(url).uppercase(Locale.US)
            val sizeLabel = formatBytesCompact((sizeBytesMap[url] ?: 0).toLong())
            val origIdx = allImages.indexOf(url).takeIf { it >= 0 } ?: position
            holder.tvDim.text = if (cachedDims != null) "${cachedDims.first} × ${cachedDims.second}" else "..."
            holder.tvTypeSize.text = if (sizeLabel.isNotEmpty()) "$fmtLabel - $sizeLabel" else fmtLabel
            holder.tvOrderNo.text = "No. ${origIdx + 1}"
            holder.tvOrderNo.visibility = View.VISIBLE
            applyCardThumbSizing(holder, url)

            val isSel = selectedUrls.contains(url)
            holder.viewSelectedBorder.visibility = View.GONE
            holder.itemView.setBackgroundResource(R.drawable.bg_gallery_card)
            holder.itemView.foreground = if (isSel) {
                holder.itemView.context.getDrawable(R.drawable.bg_selected_ring)
            } else {
                null
            }
            holder.btnCheck.visibility = if (isSel) View.VISIBLE else View.GONE
            holder.btnCheck.alpha = 1.0f
            holder.btnCheck.setBackgroundResource(R.drawable.bg_circle_check_selected)
            holder.btnCheck.setImageResource(R.drawable.ic_check_dark)
            val cornerPx = 12f * resources.displayMetrics.density
            holder.itemView.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, cornerPx)
                }
            }
            holder.itemView.clipToOutline = true

            ImageNetworkHelper.loadBitmapWithMeta(url, pageUrl, 480) { meta ->
                if (holder.boundUrl != url) return@loadBitmapWithMeta
                val bmp = meta?.bitmap
                if (bmp != null && meta != null) {
                    loadedUrls.add(url)
                    failedUrls.remove(url)
                    val trueW = if (meta.fullWidth > 0) meta.fullWidth else bmp.width
                    val trueH = if (meta.fullHeight > 0) meta.fullHeight else bmp.height
                    val previousDims = dimensionsMap[url]
                    val previousSize = sizeBytesMap[url]
                    val previousFormat = formatMap[url]
                    dimensionsMap[url] = Pair(trueW, trueH)
                    if (meta.sizeBytes > 0) sizeBytesMap[url] = meta.sizeBytes
                    if (meta.formatLabel.isNotBlank()) formatMap[url] = meta.formatLabel

                    val metadataChanged = previousDims != Pair(trueW, trueH) ||
                        (meta.sizeBytes > 0 && previousSize != meta.sizeBytes) ||
                        (meta.formatLabel.isNotBlank() && previousFormat != meta.formatLabel)
                    val metadataAffectsList = !autoSelectAndOpenOptionsStarted && (
                        hideAdsAndIcons || removeDuplicates ||
                            minWidthPx > 0 || minHeightPx > 0 ||
                            sortKey in setOf("order2", "area", "bytes", "width", "height", "format")
                    )
                    if (metadataChanged && metadataAffectsList && !isFinishing && !isDestroyed) {
                        rvGallery.post { if (!isFinishing && !isDestroyed) rebuildVisibleList() }
                    }

                    val realFmt = meta.formatLabel.ifBlank { inferExt(url).uppercase(Locale.US) }
                    val realSize = formatBytesCompact(meta.sizeBytes.takeIf { it > 0L }?.toLong() ?: (sizeBytesMap[url] ?: 0).toLong())
                    holder.ivThumb.setImageBitmap(bmp)
                    holder.tvDim.text = "$trueW × $trueH"
                    holder.tvTypeSize.text = if (realSize.isNotEmpty()) "$realFmt - $realSize" else realFmt
                    applyCardThumbSizing(holder, url)
                } else {
                    failedUrls.add(url)
                }
                updateStatsUi()
            }

            // Web ExtractedImagesView.tsx parity: tapping the card toggles selection; ONLY expand icon opens lightbox
            holder.btnExpand.setOnClickListener { openLightbox(position) }
            holder.btnCheck.setOnClickListener { handleCardSelectOrRange(position, url) }
            holder.itemView.setOnClickListener { handleCardSelectOrRange(position, url) }
            holder.itemView.setOnLongClickListener {
                showCardContextMenu(position, url)
                true
            }
        }

        private fun applyCardThumbSizing(holder: GalleryViewHolder, url: String) {
            val density = resources.displayMetrics.density
            val availW = (rvGallery.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels)
            val colW = ((availW - (12f * density).toInt()) / spanColumns.coerceAtLeast(1)) - (8f * density).toInt()
            val targetHeight = if (!isStaggeredLayout) {
                colW.coerceAtLeast((88f * density).toInt())
            } else {
                val dims = dimensionsMap[url]
                val ratio = if (dims != null && dims.first > 0) {
                    (dims.second.toFloat() / dims.first.toFloat()).coerceIn(0.55f, 2.2f)
                } else {
                    1.0f
                }
                (colW * ratio).toInt().coerceAtLeast((84f * density).toInt())
            }
            val lp = holder.frameThumbContainer.layoutParams
            if (lp.height != targetHeight) {
                lp.height = targetHeight
                holder.frameThumbContainer.layoutParams = lp
            }
            holder.ivThumb.scaleType = ImageView.ScaleType.CENTER_CROP
        }
    }

    private class GalleryViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val frameThumbContainer: View = view.findViewById(R.id.frameThumbContainer)
        val ivThumb: ImageView = view.findViewById(R.id.ivThumb)
        val viewSelectedBorder: View = view.findViewById(R.id.viewSelectedBorder)
        val tvDim: TextView = view.findViewById(R.id.tvDimensions)
        val tvTypeSize: TextView = view.findViewById(R.id.tvTypeSize)
        val tvOrderNo: TextView = view.findViewById(R.id.tvOrderNo)
        val btnExpand: ImageButton = view.findViewById(R.id.btnExpandOverlay)
        val btnCheck: ImageButton = view.findViewById(R.id.btnCheckOverlay)
        var boundUrl: String = ""
    }
}
