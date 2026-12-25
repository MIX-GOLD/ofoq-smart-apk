package com.ofoq.imagedownloader

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import java.util.ArrayDeque
import java.util.Locale

class KeyboardTapAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        private var activeService: KeyboardTapAccessibilityService? = null

        fun isEnabled(context: Context): Boolean {
            val component = ComponentName(context, KeyboardTapAccessibilityService::class.java)
            val raw = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return raw.split(':').any { encoded ->
                ComponentName.unflattenFromString(encoded.trim()) == component
            }
        }

        fun startTyping(
            text: String,
            onComplete: (success: Boolean, message: String) -> Unit
        ): Boolean {
            val service = activeService ?: return false
            service.handler.post { service.beginTyping(text, onComplete) }
            return true
        }

        fun cancelTyping() {
            activeService?.handler?.post {
                activeService?.finishTyping(false, "تم إلغاء الكتابة")
            }
        }
    }

    val handler = Handler(Looper.getMainLooper())
    private var targetText = ""
    private var nextIndex = 0
    private var completion: ((Boolean, String) -> Unit)? = null
    private var typing = false
    private var missingKeyRetries = 0
    private var symbolToggleAttempted = false
    private var inSymbolsPage = false
    private var languageSwitchAttempts = 0
    private var spacebarLongPressAttempts = 0
    private var englishOptionSelectionAttempts = 0
    private var englishOptionClickPending = false
    private var languageSwitchClickPending = false
    private var systemPickerRequested = false
    private var systemPickerRetryAttempts = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        activeService = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() {
        finishTyping(false, "تم إيقاف خدمة نقر لوحة المفاتيح")
    }

    override fun onDestroy() {
        finishTyping(false, "تم إغلاق خدمة نقر لوحة المفاتيح")
        if (activeService === this) activeService = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun beginTyping(text: String, onComplete: (Boolean, String) -> Unit) {
        finishTyping(false, "استبدال مهمة كتابة سابقة", notify = false)
        targetText = text.lowercase(Locale.ROOT)
            .filter { it in 'a'..'z' || it in '0'..'9' || it == ' ' }
            .replace(Regex("\\s+"), " ")
            .trim()
        nextIndex = 0
        missingKeyRetries = 0
        symbolToggleAttempted = false
        inSymbolsPage = false
        languageSwitchAttempts = 0
        spacebarLongPressAttempts = 0
        englishOptionSelectionAttempts = 0
        englishOptionClickPending = false
        languageSwitchClickPending = false
        systemPickerRequested = false
        systemPickerRetryAttempts = 0
        completion = onComplete
        typing = targetText.isNotBlank()

        if (!typing) {
            finishTyping(false, "النص لا يحتوي على أحرف مناسبة للكيبورد الإنجليزي")
            return
        }
        handler.postDelayed({ ensureEnglishLayout() }, 700L)
    }

    private fun ensureEnglishLayout() {
        if (!typing) return

        val activeSubtypeLocale = try {
            val manager = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            manager.currentInputMethodSubtype?.locale.orEmpty().lowercase(Locale.ROOT)
        } catch (_: Exception) {
            ""
        }
        val subtypeConfirmsEnglish = activeSubtypeLocale == "en" ||
            activeSubtypeLocale.startsWith("en_") ||
            activeSubtypeLocale.startsWith("en-")
        val subtypeIsKnownNonEnglish = activeSubtypeLocale.isNotBlank() && !subtypeConfirmsEnglish

        if (subtypeConfirmsEnglish) {
            systemPickerRequested = false
            systemPickerRetryAttempts = 0
            missingKeyRetries = 0
            tapNextKey()
            return
        }

        val englishOption = findEnglishLanguageOptionNode()
        if (englishOption != null && englishOptionSelectionAttempts < 3) {
            if (englishOptionClickPending) return
            val attemptNumber = englishOptionSelectionAttempts
            englishOptionClickPending = true
            val preClickPause = 650L + ((attemptNumber % 2) * 180L)
            handler.postDelayed({
                englishOptionClickPending = false
                if (!typing) return@postDelayed
                val freshOption = findEnglishLanguageOptionNode()
                val freshBounds = freshOption?.let { nodeBounds(it) }
                if (freshOption == null || freshBounds == null) {
                    handler.postDelayed({ ensureEnglishLayout() }, 420L)
                    return@postDelayed
                }
                englishOptionSelectionAttempts++
                if (attemptNumber == 0 && performAccessibilityClick(freshOption)) {
                    handler.postDelayed({ ensureEnglishLayout() }, 1050L)
                } else {
                    dispatchTap(
                        freshBounds,
                        onCompleted = { handler.postDelayed({ ensureEnglishLayout() }, 1050L) },
                        refreshBounds = { findEnglishLanguageOptionNode()?.let { nodeBounds(it) } }
                    )
                }
            }, preClickPause)
            return
        }

        if (systemPickerRequested) {
            val englishKeyVisible = englishOptionSelectionAttempts > 0 &&
                !isSystemKeyboardPickerVisible() &&
                findKeyboardKeyNode('a') != null
            if (englishKeyVisible) {
                systemPickerRequested = false
                systemPickerRetryAttempts = 0
                missingKeyRetries = 0
                tapNextKey()
                return
            }
            if (systemPickerRetryAttempts < 12) {
                systemPickerRetryAttempts++
                handler.postDelayed({ ensureEnglishLayout() }, 350L)
            } else {
                finishTyping(
                    false,
                    "ظهرت قائمة تغيير لوحة المفاتيح، لكن تعذر اختيار English (US) تلقائيًا. تأكد من تفعيل خدمة إمكانية الوصول لأفق، ثم جرّب مرة أخرى."
                )
            }
            return
        }

        if (!subtypeIsKnownNonEnglish && findKeyboardKeyNode('a') != null) {
            missingKeyRetries = 0
            tapNextKey()
            return
        }

        val switchNode = findKeyboardLanguageSwitchNode()
        val switchBounds = switchNode?.let { nodeBounds(it) }
        if (switchBounds != null && languageSwitchAttempts < maxLanguageSwitchAttempts().coerceAtMost(4)) {
            if (languageSwitchClickPending) return
            languageSwitchClickPending = true
            val preClickPause = 480L + ((languageSwitchAttempts % 3) * 160L)
            handler.postDelayed({
                languageSwitchClickPending = false
                if (!typing) return@postDelayed
                val freshNode = findKeyboardLanguageSwitchNode()
                val freshBounds = freshNode?.let { nodeBounds(it) }
                if (freshNode == null || freshBounds == null) {
                    handler.postDelayed({ ensureEnglishLayout() }, 420L)
                    return@postDelayed
                }
                languageSwitchAttempts++
                if (performAccessibilityClick(freshNode)) {
                    handler.postDelayed({ ensureEnglishLayout() }, 950L)
                } else {
                    dispatchTap(
                        freshBounds,
                        onCompleted = { handler.postDelayed({ ensureEnglishLayout() }, 950L) },
                        refreshBounds = { findKeyboardLanguageSwitchBounds() }
                    )
                }
            }, preClickPause)
            return
        }

        tryLongPressSpacebar()
    }

    private fun tryLongPressSpacebar() {
        if (!typing) return
        if (spacebarLongPressAttempts >= 2) {
            if (!systemPickerRequested) {
                systemPickerRequested = true
                systemPickerRetryAttempts = 0
                try {
                    val inputManager = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    inputManager.showInputMethodPicker()
                    handler.postDelayed({ ensureEnglishLayout() }, 500L)
                    return
                } catch (_: Exception) {
                }
            }
            handler.postDelayed({ ensureEnglishLayout() }, 350L)
            return
        }

        val spacebar = findKeyboardSpacebarNode()
        val bounds = spacebar?.let { nodeBounds(it) }
        if (bounds == null) {
            finishTyping(
                false,
                "لم أجد زر تغيير اللغة أو شريط المسافة في الكيبورد. أضف English، ثم جرّب الضغط المطوّل على شريط المسافة أو زر 🌐."
            )
            return
        }

        spacebarLongPressAttempts++
        if (spacebarLongPressAttempts == 1 && performAccessibilityLongClick(spacebar)) {
            handler.postDelayed({ ensureEnglishLayout() }, 600L)
        } else {
            dispatchLongPress(bounds)
        }
    }

    private fun dispatchLongPress(bounds: Rect) {
        if (!typing) return
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        val path = Path().apply { moveTo(cx - 1f, cy); lineTo(cx + 1f, cy + 1f) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 700L))
            .build()
        val accepted = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription) {
                    if (typing) handler.postDelayed({ ensureEnglishLayout() }, 550L)
                }
                override fun onCancelled(gestureDescription: GestureDescription) {
                    if (typing) handler.postDelayed({ ensureEnglishLayout() }, 350L)
                }
            },
            handler
        )
        if (!accepted) handler.postDelayed({ ensureEnglishLayout() }, 350L)
    }

    private fun tapNextKey() {
        if (!typing) return

        if (nextIndex >= targetText.length) {
            finishTyping(true, "اكتملت الكتابة بالنقر على مفاتيح لوحة المفاتيح")
            return
        }

        val character = targetText[nextIndex]
        if (inSymbolsPage && character in 'a'..'z') {
            val abcNode = findSymbolsReturnKeyNode()
            val abcBounds = abcNode?.let { nodeBounds(it) }
            if (abcNode != null && abcBounds != null) {
                inSymbolsPage = false
                tapNodeOrBounds(abcNode, abcBounds, { tapNextKey() }) {
                    findSymbolsReturnKeyNode()?.let { nodeBounds(it) }
                }
                return
            }
            inSymbolsPage = false
        }

        val keyNode = findKeyboardKeyNode(character)
        val keyBounds = keyNode?.let { nodeBounds(it) }

        if (keyNode == null || keyBounds == null) {
            if (character in '0'..'9' && !symbolToggleAttempted) {
                val symNode = findSymbolsToggleKeyNode()
                val symBounds = symNode?.let { nodeBounds(it) }
                if (symNode != null && symBounds != null) {
                    symbolToggleAttempted = true
                    inSymbolsPage = true
                    tapNodeOrBounds(symNode, symBounds, { tapNextKey() }) {
                        findSymbolsToggleKeyNode()?.let { nodeBounds(it) }
                    }
                    return
                }
            }

            missingKeyRetries++
            if (missingKeyRetries <= 2) {
                handler.postDelayed({ tapNextKey() }, 350L)
            } else if (character in '0'..'9') {
                missingKeyRetries = 0
                symbolToggleAttempted = false
                nextIndex++
                handler.postDelayed({ tapNextKey() }, 180L)
            } else {
                finishTyping(
                    false,
                    "لم أجد زر '$character' في تخطيط الكيبورد الحالي. اختر English من زر اللغة وأعد المحاولة."
                )
            }
            return
        }

        missingKeyRetries = 0
        symbolToggleAttempted = false
        tapNodeOrBounds(keyNode, keyBounds, { onKeyTapCompleted(character) }) {
            findKeyboardKeyBounds(character)
        }
    }

    private fun tapNodeOrBounds(
        node: AccessibilityNodeInfo,
        bounds: Rect,
        onCompleted: () -> Unit,
        refreshBounds: () -> Rect?
    ) {
        if (performAccessibilityClick(node)) {
            handler.postDelayed(onCompleted, 140L)
        } else {
            dispatchTap(bounds, onCompleted = onCompleted, refreshBounds = refreshBounds)
        }
    }

    private fun dispatchTap(
        bounds: Rect,
        onCompleted: () -> Unit,
        attempt: Int = 0,
        refreshBounds: () -> Rect? = { null }
    ) {
        if (!typing) return
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        val path = Path().apply { moveTo(cx - 1f, cy); lineTo(cx + 1f, cy + 1f) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 110L))
            .build()
        val accepted = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription) {
                    if (typing) onCompleted()
                }
                override fun onCancelled(gestureDescription: GestureDescription) {
                    retryCancelledTap(bounds, onCompleted, attempt, refreshBounds)
                }
            },
            handler
        )
        if (!accepted) retryCancelledTap(bounds, onCompleted, attempt, refreshBounds)
    }

    private fun retryCancelledTap(
        bounds: Rect,
        onCompleted: () -> Unit,
        attempt: Int,
        refreshBounds: () -> Rect?
    ) {
        if (!typing) return
        if (attempt < 2) {
            handler.postDelayed({
                val retryBounds = refreshBounds() ?: bounds
                dispatchTap(retryBounds, onCompleted, attempt + 1, refreshBounds)
            }, 280L)
        } else {
            finishTyping(
                false,
                "تعذر النقر على زر الكيبورد حتى بعد المحاولة 3 مرات. تأكد من دعم لوحة المفاتيح لإمكانية الوصول."
            )
        }
    }

    private fun onKeyTapCompleted(character: Char) {
        if (!typing) return
        nextIndex++
        val pause = when {
            character == ' ' -> 300L
            character in "0123456789" -> 245L
            else -> 155L + ((nextIndex % 4) * 45L)
        }
        handler.postDelayed({ tapNextKey() }, pause)
    }

    private fun findSymbolsToggleKeyNode(): AccessibilityNodeInfo? {
        val root = getKeyboardRoot() ?: return null
        return collectAccessibilityNodes(root).firstOrNull { node ->
            if (!node.isVisibleToUser || !node.isEnabled || nodeBounds(node) == null) return@firstOrNull false
            nodeLabels(node).any { it in setOf("?123", "123", "sym", "symbols", "الرموز", "?١٢٣") }
        }
    }

    private fun findSymbolsReturnKeyNode(): AccessibilityNodeInfo? {
        val root = getKeyboardRoot() ?: return null
        return collectAccessibilityNodes(root).firstOrNull { node ->
            if (!node.isVisibleToUser || !node.isEnabled || nodeBounds(node) == null) return@firstOrNull false
            nodeLabels(node).any { it in setOf("abc", "letters", "الأحرف") }
        }
    }

    private fun findKeyboardSpacebarNode(): AccessibilityNodeInfo? {
        val root = getKeyboardRoot() ?: return null
        val rootBounds = Rect().also { root.getBoundsInScreen(it) }
        var bestCandidate: AccessibilityNodeInfo? = null
        var bestScore = Float.MIN_VALUE
        for (node in collectAccessibilityNodes(root)) {
            if (!node.isVisibleToUser || !node.isEnabled) continue
            val bounds = nodeBounds(node) ?: continue
            val labels = nodeLabels(node)
            val explicitSpace = labels.any { it in setOf("space", "spacebar", "space bar", "المسافة", "مسافة", "فراغ") }
            val wideBottomKey = bounds.width() >= (bounds.height() * 2.1f) &&
                bounds.width() >= dp(78) &&
                bounds.centerY().toFloat() >= rootBounds.top + rootBounds.height() * 0.62f &&
                bounds.centerX().toFloat() in (rootBounds.left + rootBounds.width() * 0.25f)..(rootBounds.left + rootBounds.width() * 0.75f) &&
                bounds.bottom.toFloat() >= rootBounds.bottom - rootBounds.height() * 0.38f
            if (explicitSpace || wideBottomKey) {
                val score = (if (explicitSpace) 1000f else 0f) + bounds.width().toFloat() -
                    kotlin.math.abs(bounds.centerX() - rootBounds.centerX()) * 0.15f
                if (score > bestScore) {
                    bestScore = score
                    bestCandidate = node
                }
            }
        }
        return bestCandidate
    }

    private fun visibleAccessibilityRoots(): List<Pair<AccessibilityNodeInfo, Int?>> {
        val roots = mutableListOf<Pair<AccessibilityNodeInfo, Int?>>()
        try {
            windows.forEach { window ->
                val root = try { window.root } catch (_: Exception) { null }
                if (root != null) roots.add(root to window.type)
            }
        } catch (_: Exception) {
        }
        try {
            rootInActiveWindow?.let { roots.add(it to null) }
        } catch (_: Exception) {
        }
        return roots
    }

    private fun collectAccessibilityNodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty() && result.size < 1000) {
            val node = queue.removeFirst()
            result.add(node)
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(queue::addLast)
            }
        }
        return result
    }

    private fun nodeLabels(node: AccessibilityNodeInfo): List<String> =
        listOfNotNull(node.text?.toString(), node.contentDescription?.toString())
            .map { it.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ") }
            .filter { it.isNotBlank() }

    private fun accessibilityLabels(nodes: List<AccessibilityNodeInfo>): List<String> =
        nodes.flatMap { nodeLabels(it) }

    private fun isSystemKeyboardPickerVisible(): Boolean {
        for ((root, windowType) in visibleAccessibilityRoots()) {
            val labels = accessibilityLabels(collectAccessibilityNodes(root))
            val hasPickerTitle = labels.any {
                it.contains("تغيير لوحة المفاتيح") || it.contains("تغيير طريقة الإدخال") ||
                    it.contains("change keyboard") || it.contains("choose keyboard") || it.contains("input method")
            }
            val hasEnglish = labels.any { Regex("english\\s*\\(\\s*(us|uk)\\s*\\)").containsMatchIn(it) }
            val hasArabic = labels.any { it.contains("العربية") || it.contains("arabic") }
            if (hasPickerTitle || (windowType == AccessibilityWindowInfo.TYPE_SYSTEM && hasEnglish && hasArabic)) {
                return true
            }
        }
        return false
    }

    private fun findEnglishLanguageOptionNode(): AccessibilityNodeInfo? {
        val wantedLabels = listOf(
            Regex("english\\s*\\(\\s*us\\s*\\)"),
            Regex("english\\s*\\(\\s*uk\\s*\\)")
        )
        for ((root, windowType) in visibleAccessibilityRoots()) {
            val nodes = collectAccessibilityNodes(root)
            val labels = accessibilityLabels(nodes)
            val hasPickerTitle = labels.any {
                it.contains("تغيير لوحة المفاتيح") || it.contains("تغيير طريقة الإدخال") ||
                    it.contains("change keyboard") || it.contains("choose keyboard") || it.contains("input method")
            }
            val hasEnglishUs = labels.any { label -> wantedLabels.any { it.containsMatchIn(label) } }
            val hasArabicChoice = labels.any { it.contains("العربية") || it.contains("arabic") }
            val hasOtherChoice = labels.any {
                it.contains("español") || it.contains("espanol") || it.contains("swiftkey") ||
                    it.contains("français") || it.contains("deutsch")
            }
            val isPickerWindow = hasPickerTitle ||
                (windowType == AccessibilityWindowInfo.TYPE_SYSTEM && hasEnglishUs && hasArabicChoice) ||
                (hasEnglishUs && hasArabicChoice && hasOtherChoice)
            if (!isPickerWindow || !hasEnglishUs) continue

            for (wanted in wantedLabels) {
                val option = nodes.firstOrNull { node ->
                    if (!node.isVisibleToUser || nodeBounds(node) == null) return@firstOrNull false
                    wanted.containsMatchIn(nodeLabels(node).joinToString(" "))
                } ?: continue
                return findClickableAncestor(option) ?: option
            }
        }
        return null
    }

    private fun findClickableAncestor(start: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = start
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        repeat(8) {
            val node = current ?: return null
            val bounds = nodeBounds(node)
            val reasonableRowBounds = bounds != null &&
                bounds.width() < screenWidth * 0.98f &&
                bounds.height() < screenHeight * 0.25f
            val clickable = node.isVisibleToUser && node.isEnabled &&
                (node.isClickable || node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK })
            if (clickable && reasonableRowBounds) return node
            current = try { node.parent } catch (_: Exception) { null }
        }
        return null
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun maxLanguageSwitchAttempts(): Int {
        return try {
            val manager = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            val currentId = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
            val currentIme = manager.enabledInputMethodList.firstOrNull { it.id == currentId } ?: return 8
            manager.getEnabledInputMethodSubtypeList(currentIme, true).size.coerceIn(2, 16)
        } catch (_: Exception) {
            8
        }
    }

    private fun nodeBounds(node: AccessibilityNodeInfo): Rect? {
        if (!node.isVisibleToUser) return null
        val bounds = Rect()
        return try {
            node.getBoundsInScreen(bounds)
            bounds.takeIf { it.width() >= 10 && it.height() >= 10 }
        } catch (_: Exception) {
            null
        }
    }

    private fun performAccessibilityClick(node: AccessibilityNodeInfo?): Boolean {
        if (node == null || !node.isVisibleToUser || !node.isEnabled) return false
        val exposesClick = node.isClickable || node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }
        if (!exposesClick) return false
        return try { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Exception) { false }
    }

    private fun performAccessibilityLongClick(node: AccessibilityNodeInfo?): Boolean {
        if (node == null || !node.isVisibleToUser || !node.isEnabled) return false
        val exposesLongClick = node.isLongClickable || node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_LONG_CLICK }
        if (!exposesLongClick) return false
        return try { node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK) } catch (_: Exception) { false }
    }

    private fun findKeyboardKeyNode(character: Char): AccessibilityNodeInfo? {
        val root = getKeyboardRoot() ?: return null
        return collectAccessibilityNodes(root).firstOrNull { node ->
            if (!node.isVisibleToUser || nodeBounds(node) == null) return@firstOrNull false
            nodeLabels(node).any { matchesKeyLabel(it, character) }
        }
    }

    private fun findKeyboardKeyBounds(character: Char): Rect? =
        findKeyboardKeyNode(character)?.let { nodeBounds(it) }

    private fun findKeyboardLanguageSwitchNode(): AccessibilityNodeInfo? {
        val root = getKeyboardRoot() ?: return null
        return collectAccessibilityNodes(root).firstOrNull { node ->
            if (!node.isVisibleToUser || !isLanguageSwitchLabel(node)) return@firstOrNull false
            val bounds = nodeBounds(node)
            bounds != null && bounds.width() in 12..240 && bounds.height() in 12..180
        }
    }

    private fun findKeyboardLanguageSwitchBounds(): Rect? =
        findKeyboardLanguageSwitchNode()?.let { nodeBounds(it) }

    private fun isLanguageSwitchLabel(node: AccessibilityNodeInfo): Boolean {
        val label = nodeLabels(node).joinToString(" ")
        return label.contains("switch to next language") ||
            label.contains("switch language") ||
            label.contains("change language") ||
            label.contains("language switch") ||
            label.contains("keyboard language") ||
            label.contains("input language") ||
            label.contains("globe key") ||
            label.contains("🌐") ||
            label.contains("🌍") ||
            label.contains("تبديل اللغة") ||
            label.contains("تغيير اللغة") ||
            label.contains("تبديل لغة") ||
            label.contains("تغيير لغة") ||
            label.contains("التبديل بين اللغات") ||
            label.contains("لغة الإدخال") ||
            label.contains("تبديل لوحة المفاتيح") ||
            label.contains("لوحة المفاتيح التالية") ||
            label.contains("切换语言") ||
            label.contains("切换输入法") ||
            label.contains("言語を切り替") ||
            label.contains("언어 전환") ||
            label.contains("cambiar idioma") ||
            label.contains("cambiar de idioma") ||
            label.contains("changer de langue") ||
            label.contains("sprache wechseln") ||
            label.contains("mudar idioma") ||
            label.contains("сменить язык") ||
            (label.contains("لوحة المفاتيح") && label.contains("لغة"))
    }

    private fun getKeyboardRoot(): AccessibilityNodeInfo? {
        val inputMethodWindow = windows.firstOrNull {
            it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD
        } ?: return null
        return try { inputMethodWindow.root } catch (_: Exception) { null }
    }

    private fun matchesKeyLabel(rawLabel: String, character: Char): Boolean {
        val label = rawLabel.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        if (character == ' ') {
            return label in setOf("space", "spacebar", "space bar", "مسافة", "المسافة", "فراغ")
        }
        val key = character.toString()
        return label == key ||
            label == "key $key" ||
            label == "$key key" ||
            label == "letter $key" ||
            label == "digit $key"
    }

    private fun finishTyping(success: Boolean, message: String, notify: Boolean = true) {
        val callback = completion
        completion = null
        typing = false
        targetText = ""
        nextIndex = 0
        missingKeyRetries = 0
        symbolToggleAttempted = false
        inSymbolsPage = false
        languageSwitchAttempts = 0
        spacebarLongPressAttempts = 0
        englishOptionSelectionAttempts = 0
        englishOptionClickPending = false
        languageSwitchClickPending = false
        systemPickerRequested = false
        systemPickerRetryAttempts = 0
        handler.removeCallbacksAndMessages(null)
        if (notify) callback?.invoke(success, message)
    }
}
