package com.ofoq.imagedownloader

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton

class KeyboardSetupActivity : AppCompatActivity() {

    private lateinit var content: LinearLayout
    private val prefs by lazy { getSharedPreferences("keyboard_setup", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    override fun onResume() {
        super.onResume()
        if (::content.isInitialized) refreshSteps()
    }

    private fun buildScreen() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(10, 10, 18))
            isFillViewport = true
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(28))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        scroll.addView(content)
        setContentView(scroll)
        refreshSteps()
    }

    private fun refreshSteps() {
        content.removeAllViews()

        val accessibilityReady = KeyboardTapAccessibilityService.isEnabled(this)
        val englishReady = hasEnglishSubtype()
        val manualEnglishConfirmation = prefs.getBoolean("english_confirmed", false)
        val englishConfirmed = englishReady || manualEnglishConfirmation
        val step3Ready = accessibilityReady && englishConfirmed

        content.addView(text("إعداد النقر والكتابة التلقائية", 22, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
        })
        content.addView(text(
            "نفّذ كل خطوة من زرها. بعد الرجوع إلى هذه الشاشة سيتحقق التطبيق من الإعداد ويُظهر الخطوة التالية.",
            14, Color.LTGRAY, false
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(4), 0, dp(4), dp(14))
        })

        val kbModeEnabled = AppSettingsStore.isKeyboardTypingEnabled(this)
        addStepCard(
            number = "0",
            title = "وضع الكتابة بالكيبورد (قفل / تفعيل)",
            description = if (kbModeEnabled) {
                "الوضع الحالي: مفعّل — سيستخدم التطبيق لوحة المفاتيح وخدمة النقر عند كتابة الأسماء."
            } else {
                "الوضع الحالي: مقفول (بدون كيبورد) — يتم إدخال الأسماء مباشرة بدون إظهار لوحة المفاتيح أو تشغيل خدمة النقر."
            },
            status = if (kbModeEnabled) "مفعّل: الكتابة بالكيبورد" else "مقفول: كتابة بدون كيبورد",
            complete = kbModeEnabled,
            enabled = true,
            buttonLabel = if (kbModeEnabled) "قفل الكتابة (بدون كيبورد)" else "تفعيل الكتابة بالكيبورد"
        ) {
            val next = !AppSettingsStore.isKeyboardTypingEnabled(this)
            AppSettingsStore.setKeyboardTypingEnabled(this, next)
            Toast.makeText(
                this,
                if (next) "تم تفعيل الكتابة بالكيبورد" else "تم قفل الكتابة بالكيبورد (بدون كيبورد)",
                Toast.LENGTH_SHORT
            ).show()
            refreshSteps()
        }

        addStepCard(
            number = "1",
            title = "السماح للتطبيق بالنقر على أزرار الكيبورد",
            description = "اضغط الزر لفتح إعدادات إمكانية الوصول، ثم افتح الخدمات المثبّتة واختر Ofoq Keyboard Tapper وفعّله. ارجع إلى هذه الشاشة؛ ستتحول الخطوة إلى مكتملة تلقائيًا.",
            status = if (accessibilityReady) "مكتملة — خدمة النقر مفعّلة" else "بانتظار التفعيل",
            complete = accessibilityReady,
            enabled = true,
            buttonLabel = if (accessibilityReady) "الخدمة مفعّلة" else "فتح إعدادات إمكانية الوصول"
        ) { openAccessibilitySettings() }

        addStepCard(
            number = "2",
            title = "إضافة اللغة الإنجليزية إلى لوحة المفاتيح",
            description = "اضغط الزر لفتح إعدادات لوحة المفاتيح الحالية، ثم ادخل إلى اللغات وأضف English (US) أو English (UK). لا تغيّر لغة الهاتف. ارجع إلى هنا ليكتشف التطبيق الإضافة.",
            status = when {
                englishReady -> "اكتشف التطبيق تخطيط English في لوحة المفاتيح الحالية"
                manualEnglishConfirmation -> "تم تأكيد إضافة English يدويًا — سيجري اختبار التبديل"
                !accessibilityReady -> "تظهر هذه الخطوة بعد إكمال الخطوة الأولى"
                else -> "لم يتم التأكد بعد من وجود تخطيط English"
            },
            complete = englishConfirmed,
            enabled = accessibilityReady,
            buttonLabel = "فتح إعدادات لوحة المفاتيح"
        ) { openCurrentKeyboardSettings() }

        if (accessibilityReady && !englishReady) {
            content.addView(actionButton("أضفت English بالفعل — متابعة", Color.rgb(37, 99, 235)) {
                prefs.edit().putBoolean("english_confirmed", true).apply()
                refreshSteps()
            }, matchWrap().apply { topMargin = dp(8); bottomMargin = dp(10) })

            content.addView(actionButton("اختيار لوحة مفاتيح أخرى", Color.rgb(55, 65, 81)) {
                showKeyboardPicker()
            }, matchWrap().apply { bottomMargin = dp(14) })
        }

        addStepCard(
            number = "3",
            title = "اختبار التبديل والكتابة بالإنجليزية",
            description = "بعد اكتمال الخطوتين السابقتين اضغط الزر. سيظهر اختبار الكتابة؛ يحاول التطبيق الانتقال من العربية أو أي تخطيط آخر إلى English عبر زر تبديل اللغة، ثم يكتب ofoq test حرفًا بحرف.",
            status = if (step3Ready) "جاهزة للاختبار" else "تُفتح بعد تفعيل الخدمة وإضافة English",
            complete = false,
            enabled = step3Ready,
            buttonLabel = "فتح اختبار الكتابة"
        ) { showTypingTest() }

        val note = text(
            "ملاحظة: أندرويد لا يسمح للتطبيق العادي بفرض لغة لوحة المفاتيح مباشرة. لذلك يحاول التطبيق الضغط على زر تغيير اللغة الظاهر في الكيبورد. قد تختلف أسماء الأزرار أو طريقة التبديل حسب نوع لوحة المفاتيح.",
            13, Color.rgb(203, 213, 225), false
        ).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(Color.rgb(27, 35, 50), dp(12))
        }
        content.addView(note, matchWrap().apply { topMargin = dp(4) })

        content.addView(actionButton("العودة", Color.rgb(75, 85, 99)) { finish() },
            matchWrap().apply { topMargin = dp(16) })
    }

    private fun actionButton(label: String, color: Int, onClick: () -> Unit): AppCompatButton {
        return AppCompatButton(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = rounded(color, dp(10))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnClickListener { onClick() }
        }
    }

    private fun addStepCard(
        number: String,
        title: String,
        description: String,
        status: String,
        complete: Boolean,
        enabled: Boolean,
        buttonLabel: String,
        action: () -> Unit
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = rounded(Color.rgb(22, 25, 37), dp(16))
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val numberBadge = TextView(this).apply {
            text = number
            gravity = Gravity.CENTER
            textSize = 16f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(if (complete) Color.rgb(5, 150, 105) else Color.rgb(37, 99, 235), dp(24))
        }
        titleRow.addView(numberBadge, LinearLayout.LayoutParams(dp(38), dp(38)))
        titleRow.addView(text(title, 16, Color.WHITE, true).apply {
            setPadding(dp(10), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(titleRow)

        card.addView(text(description, 13, Color.LTGRAY, false).apply {
            setPadding(0, dp(10), 0, dp(10))
        })
        card.addView(text(status, 13, if (complete) Color.rgb(110, 231, 183) else Color.rgb(251, 191, 36), true))
        val button = actionButton(
            buttonLabel,
            if (complete) Color.rgb(5, 150, 105) else Color.rgb(8, 145, 178),
            action
        ).apply {
            isEnabled = enabled && !complete
            alpha = if (isEnabled) 1f else 0.55f
        }
        card.addView(button, matchWrap().apply { topMargin = dp(12) })
        content.addView(card, matchWrap().apply { bottomMargin = dp(14) })
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, "تعذر فتح إعدادات إمكانية الوصول", Toast.LENGTH_LONG).show()
        }
    }

    private fun currentInputMethodInfo(): InputMethodInfo? {
        val currentId = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        ).orEmpty()
        val manager = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        return manager.enabledInputMethodList.firstOrNull { it.id == currentId }
    }

    private fun hasEnglishSubtype(): Boolean {
        return try {
            val manager = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            val currentIme = currentInputMethodInfo() ?: return false
            manager.getEnabledInputMethodSubtypeList(currentIme, true).any { subtype ->
                val locale = subtype.locale.orEmpty().lowercase()
                locale == "en" || locale.startsWith("en_") || locale.startsWith("en-")
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun openCurrentKeyboardSettings() {
        val ime = currentInputMethodInfo()
        try {
            val settingsActivity = ime?.settingsActivity
            if (!settingsActivity.isNullOrBlank()) {
                startActivity(
                    Intent(Intent.ACTION_MAIN).setComponent(
                        ComponentName(ime.packageName, settingsActivity)
                    )
                )
                return
            }
        } catch (_: Exception) {
        }
        try {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        } catch (_: Exception) {
            showKeyboardPicker()
        }
    }

    private fun showKeyboardPicker() {
        try {
            val manager = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            manager.showInputMethodPicker()
        } catch (_: Exception) {
            Toast.makeText(this, "تعذر فتح قائمة لوحات المفاتيح", Toast.LENGTH_LONG).show()
        }
    }

    private fun showTypingTest() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(6))
        }
        val edit = EditText(this).apply {
            hint = "ستظهر هنا عبارة ofoq test"
            isSingleLine = true
            textSize = 17f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            backgroundTintList = ColorStateList.valueOf(Color.rgb(34, 211, 238))
        }
        val status = text("اضغط «ابدأ الاختبار» بعد ظهور لوحة المفاتيح.", 13, Color.LTGRAY, false)
        panel.addView(edit, matchWrap())
        panel.addView(status, matchWrap().apply { topMargin = dp(10) })

        val dialog = AlertDialog.Builder(this)
            .setTitle("اختبار الكتابة الإنجليزية")
            .setView(panel)
            .setNegativeButton("إغلاق", null)
            .setPositiveButton("ابدأ الاختبار", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (!KeyboardTapAccessibilityService.isEnabled(this)) {
                    status.text = "خدمة النقر غير مفعّلة. ارجع إلى الخطوة الأولى."
                    return@setOnClickListener
                }
                edit.setText("")
                edit.requestFocus()
                val inputManager = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                inputManager.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT)
                status.text = "جاري محاولة تحويل الكيبورد إلى English والكتابة..."
                edit.postDelayed({
                    val started = KeyboardTapAccessibilityService.startTyping("ofoq test") { success, message ->
                        runOnUiThread {
                            if (isFinishing || isDestroyed) return@runOnUiThread
                            val actual = edit.text?.toString().orEmpty().trim()
                            status.text = if (success && actual.equals("ofoq test", ignoreCase = true)) {
                                "نجح الاختبار: تم إدخال النص بالإنجليزية."
                            } else {
                                "لم يكتمل الاختبار. النص الظاهر: «$actual». $message"
                            }
                        }
                    }
                    if (!started) {
                        status.text = "خدمة النقر غير متصلة حاليًا. أغلق الشاشة وافتح إعدادات إمكانية الوصول وتأكد من تفعيلها."
                    }
                }, 900L)
            }
        }
        dialog.show()
    }

    private fun text(value: String, size: Int, color: Int, bold: Boolean): TextView =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.START
            setLineSpacing(dp(2).toFloat(), 1f)
        }

    private fun rounded(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun matchWrap(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
