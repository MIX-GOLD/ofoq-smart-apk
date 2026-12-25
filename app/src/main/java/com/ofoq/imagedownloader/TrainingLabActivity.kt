package com.ofoq.imagedownloader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.SwitchCompat
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class TrainingLabActivity : AppCompatActivity() {

    private lateinit var collectionSwitch: SwitchCompat
    private lateinit var statsText: TextView
    private lateinit var storageText: TextView
    private lateinit var samplesContainer: LinearLayout
    private lateinit var exportButton: AppCompatButton
    private lateinit var exportStatus: TextView
    private val worker = Executors.newSingleThreadExecutor()
    private var suppressCollectionListener = false

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        exportStatus.text = "جاري تجهيز ملف مجموعة البيانات..."
        exportButton.isEnabled = false
        worker.execute {
            val result = try {
                val output = contentResolver.openOutputStream(uri)
                    ?: throw IOException("تعذر فتح مكان حفظ الملف")
                val count = TrainingDatasetStore.writeApprovedDataset(this, output)
                Result.success(count)
            } catch (e: Exception) {
                Result.failure<Int>(e)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                exportButton.isEnabled = true
                result.fold(
                    onSuccess = { count ->
                        exportStatus.text = "تم تصدير $count عينة معتمدة."
                        Toast.makeText(this, "تم تصدير مجموعة التدريب بنجاح", Toast.LENGTH_LONG).show()
                    },
                    onFailure = { error ->
                        exportStatus.text = error.message ?: "تعذر تصدير مجموعة البيانات."
                        Toast.makeText(this, exportStatus.text, Toast.LENGTH_LONG).show()
                    }
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(18, 19, 24))
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val back = ImageButton(this).apply {
            setImageResource(R.drawable.ic_back)
            contentDescription = "رجوع"
            setBackgroundResource(android.R.drawable.list_selector_background)
            setColorFilter(Color.WHITE)
            setOnClickListener { finish() }
        }
        toolbar.addView(back, LinearLayout.LayoutParams(dp(44), dp(44)))
        val toolbarTitle = textView("مختبر تدريب AI", 19f, true, Color.WHITE).apply {
            gravity = Gravity.CENTER_VERTICAL
        }
        toolbar.addView(toolbarTitle, LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(toolbar)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(dp(14), dp(4), dp(14), dp(18))
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        body.addView(panel().apply {
            addView(textView("نبني نموذج أفق الخاص خطوة بخطوة", 18f, true, Color.WHITE))
            addView(textView(
                "في المرحلة الأولى نجمع صورًا ونتائج OpenRouter الناجحة محليًا، ثم تراجعها وتعتمد الصحيح منها. هذه البيانات ستكون أساس تدريب نموذج الرؤية الخاص بنا لاحقًا.",
                13f, false, Color.LTGRAY
            ).apply { setPadding(0, dp(8), 0, 0) })
        })

        body.addView(panel().apply {
            addView(textView("جمع بيانات المعلّم", 16f, true, Color.WHITE))
            collectionSwitch = SwitchCompat(this@TrainingLabActivity).apply {
                text = "حفظ صور ونتائج OpenRouter محليًا"
                setTextColor(Color.WHITE)
                isChecked = TrainingDatasetStore.isCollectionEnabled(this@TrainingLabActivity)
            }
            addView(collectionSwitch)
            addView(textView(
                "عند التفعيل، تُحفظ نسخة JPEG مصغرة من كل صورة نجح OpenRouter في تحليلها مع الوصف والوسوم واسم النموذج. الحفظ داخل مساحة التطبيق الخاصة، ولا تُرسل هذه النسخة إلى خدمة أخرى. إيقاف الخيار يمنع جمع عينات جديدة ولا يحذف العينات القديمة.",
                12f, false, Color.LTGRAY
            ).apply { setPadding(0, dp(6), 0, 0) })
        })

        body.addView(panel().apply {
            addView(textView("إحصائيات مجموعة البيانات", 16f, true, Color.WHITE))
            statsText = textView("", 14f, true, Color.WHITE)
            storageText = textView("", 12f, false, Color.LTGRAY)
            addView(statsText)
            addView(storageText)
            exportButton = button("تصدير العينات المعتمدة ZIP")
            addView(exportButton)
            exportStatus = textView("يحتوي التصدير على العينات التي اعتمدتها فقط، وليس العينات قيد المراجعة.", 12f, false, Color.LTGRAY)
            addView(exportStatus)
        })

        body.addView(panel().apply {
            addView(textView("حالة النموذج الخاص", 16f, true, Color.WHITE))
            addView(textView(
                "لم ندمج نموذجًا محليًا مدرّبًا بعد. التصنيف المحلي الحالي ML Kit مجرد تصنيف عام، وليس نموذج الوسوم الذي نريد تدريبه. سنضيف المقارنة المباشرة بين المعلّم ونموذج أفق عندما نجهّز أول نموذج رؤية قابل للتشغيل على Android.",
                12f, false, Color.LTGRAY
            ))
        })

        body.addView(textView("العينات المحفوظة", 17f, true, Color.WHITE).apply {
            setPadding(dp(4), dp(8), dp(4), dp(8))
        })
        samplesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        body.addView(samplesContainer)

        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)

        collectionSwitch.setOnCheckedChangeListener { _, checked ->
            if (suppressCollectionListener) return@setOnCheckedChangeListener
            if (checked) {
                suppressCollectionListener = true
                collectionSwitch.isChecked = false
                suppressCollectionListener = false
                AlertDialog.Builder(this)
                    .setTitle("تفعيل جمع بيانات التدريب؟")
                    .setMessage(
                        "سيحتفظ التطبيق بنسخ من الصور التي يحللها OpenRouter بنجاح، مع الأوصاف والوسوم، داخل مساحة التطبيق الخاصة على هذا الهاتف. قد تستهلك العينات مساحة تخزين. يمكنك إيقاف الجمع أو حذف أي عينة في أي وقت."
                    )
                    .setPositiveButton("تفعيل الجمع") { _, _ ->
                        TrainingDatasetStore.setCollectionEnabled(this, true)
                        suppressCollectionListener = true
                        collectionSwitch.isChecked = true
                        suppressCollectionListener = false
                        Toast.makeText(this, "تم تفعيل جمع عينات التدريب", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            } else {
                TrainingDatasetStore.setCollectionEnabled(this, false)
            }
        }

        exportButton.setOnClickListener {
            val approved = TrainingDatasetStore.getStats(this).approvedSamples
            if (approved == 0) {
                Toast.makeText(this, "راجع العينات واعتمد واحدة على الأقل قبل التصدير", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            exportLauncher.launch("OfoqImages-TrainingDataset-$date.zip")
        }

        refreshSamples()
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    private fun refreshSamples() {
        val samples = TrainingDatasetStore.getAll(this)
        val stats = TrainingDatasetStore.getStats(this)
        statsText.text =
            "الإجمالي: ${stats.totalSamples}    قيد المراجعة: ${stats.pendingSamples}\n" +
            "معتمدة: ${stats.approvedSamples}    مستبعدة: ${stats.rejectedSamples}"
        storageText.text = "المساحة المستخدمة: ${formatBytes(stats.storageBytes)}"
        exportButton.isEnabled = stats.approvedSamples > 0
        samplesContainer.removeAllViews()

        if (samples.isEmpty()) {
            samplesContainer.addView(panel().apply {
                addView(textView(
                    "لا توجد عينات حتى الآن. فعّل جمع البيانات، ثم نفّذ تحليلًا ناجحًا لصور باستخدام OpenRouter.",
                    13f, false, Color.LTGRAY
                ))
            })
            return
        }

        samples.take(60).forEach { sample ->
            samplesContainer.addView(createSampleCard(sample))
        }
        if (samples.size > 60) {
            samplesContainer.addView(textView(
                "يعرض التطبيق أحدث 60 عينة فقط هنا. باقي العينات محفوظة ويمكن تصديرها بعد اعتمادها.",
                12f, false, Color.LTGRAY
            ).apply { setPadding(dp(8), dp(8), dp(8), dp(8)) })
        }
    }

    private fun createSampleCard(sample: TrainingSample): View {
        val card = panel().apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundResource(R.drawable.bg_dark_chip)
            val bitmap = decodeThumbnail(sample.imagePath)
            if (bitmap != null) setImageBitmap(bitmap)
        }
        card.addView(preview, LinearLayout.LayoutParams(dp(88), dp(104)))

        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(4), 0)
        }
        val statusLabel = when (sample.reviewStatus) {
            "approved" -> "معتمدة للتدريب"
            "rejected" -> "مستبعدة"
            else -> "قيد المراجعة"
        }
        details.addView(textView(sample.artworkTitle.ifBlank { "صورة من Pixiv" }, 14f, true, Color.WHITE))
        details.addView(textView(statusLabel, 12f, true, statusColor(sample.reviewStatus)))
        details.addView(textView("المعلّم: ${sample.teacherModel.ifBlank { "غير محدد" }}", 10f, false, Color.LTGRAY))
        val previewTags = sample.finalTags.take(8).joinToString(" · ")
        details.addView(textView(
            previewTags.ifBlank { sample.finalDescription.take(100) },
            10f, false, Color.LTGRAY
        ).apply { maxLines = 3 })
        val review = button("مراجعة وتصحيح").apply {
            setOnClickListener { editSample(sample) }
        }
        details.addView(review)
        card.addView(details, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return card
    }

    private fun editSample(sample: TrainingSample) {
        val containerScroll = ScrollView(this)
        val editor = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        containerScroll.addView(editor)

        editor.addView(textView("وصف المعلّم الأصلي (OpenRouter)", 12f, true, Color.LTGRAY))
        editor.addView(textView(
            sample.teacherDescription.ifBlank { "لم يرجع المعلّم وصفًا نصيًا لهذه الصورة." },
            12f, false, Color.WHITE
        ).apply {
            setPadding(dp(8), dp(6), dp(8), dp(8))
            setBackgroundResource(R.drawable.bg_dark_chip)
        })
        editor.addView(textView("وسوم المعلّم الأصلية", 12f, true, Color.LTGRAY).apply {
            setPadding(0, dp(8), 0, dp(4))
        })
        editor.addView(textView(
            sample.teacherTags.joinToString(", ").ifBlank { "لا توجد وسوم أصلية." },
            11f, false, Color.LTGRAY
        ).apply {
            setPadding(dp(8), dp(6), dp(8), dp(8))
            setBackgroundResource(R.drawable.bg_dark_chip)
        })
        editor.addView(textView("الوصف النهائي الذي ستعتمده للتدريب", 12f, true, Color.LTGRAY).apply {
            setPadding(0, dp(10), 0, dp(4))
        })
        val description = EditText(this).apply {
            setText(sample.finalDescription)
            hint = "اكتب وصفًا دقيقًا لما يظهر في الصورة"
            minLines = 3
            maxLines = 6
            gravity = Gravity.TOP
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundResource(R.drawable.bg_dark_chip)
        }
        editor.addView(description)
        editor.addView(textView("الوسوم النهائية — افصل بينها بفاصلة", 12f, true, Color.LTGRAY).apply {
            setPadding(0, dp(10), 0, dp(4))
        })
        val tags = EditText(this).apply {
            setText(sample.finalTags.joinToString(", "))
            hint = "character, franchise, pose, expression..."
            minLines = 3
            maxLines = 6
            gravity = Gravity.TOP
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundResource(R.drawable.bg_dark_chip)
        }
        editor.addView(tags)

        val dialog = AlertDialog.Builder(this)
            .setTitle("مراجعة عينة التدريب")
            .setView(containerScroll)
            .setPositiveButton("اعتماد للتدريب", null)
            .setNeutralButton("حفظ للمراجعة", null)
            .setNegativeButton("إغلاق", null)
            .create()

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        val reject = button("استبعاد العينة").apply {
            setTextColor(Color.rgb(248, 113, 113))
            setOnClickListener {
                AlertDialog.Builder(this@TrainingLabActivity)
                    .setMessage("سيتم استبعاد هذه العينة من التصدير التدريبي. يمكنك حذفها نهائيًا لاحقًا.")
                    .setPositiveButton("استبعاد") { _, _ ->
                        TrainingDatasetStore.updateReview(
                            this@TrainingLabActivity, sample.id,
                            description.text.toString(), parseTags(tags.text.toString()), "rejected"
                        )
                        dialog.dismiss()
                        refreshSamples()
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
        }
        val delete = button("حذف نهائي").apply {
            setTextColor(Color.rgb(248, 113, 113))
            setOnClickListener {
                AlertDialog.Builder(this@TrainingLabActivity)
                    .setMessage("سيتم حذف ملف الصورة وبياناتها من هذا الهاتف نهائيًا.")
                    .setPositiveButton("حذف") { _, _ ->
                        TrainingDatasetStore.deleteSample(this@TrainingLabActivity, sample.id)
                        dialog.dismiss()
                        refreshSamples()
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
        }
        actions.addView(reject, LinearLayout.LayoutParams(0, dp(42), 1f))
        actions.addView(delete, LinearLayout.LayoutParams(0, dp(42), 1f))
        editor.addView(actions)

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val saved = TrainingDatasetStore.updateReview(
                    this, sample.id, description.text.toString(),
                    parseTags(tags.text.toString()), "approved"
                )
                if (saved) {
                    Toast.makeText(this, "تم اعتماد العينة", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    refreshSamples()
                } else {
                    Toast.makeText(this, "تعذر حفظ التعديلات", Toast.LENGTH_SHORT).show()
                }
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val saved = TrainingDatasetStore.updateReview(
                    this, sample.id, description.text.toString(),
                    parseTags(tags.text.toString()), "pending"
                )
                if (saved) {
                    dialog.dismiss()
                    refreshSamples()
                } else {
                    Toast.makeText(this, "تعذر حفظ التعديلات", Toast.LENGTH_SHORT).show()
                }
            }
        }
        dialog.show()
    }

    private fun parseTags(raw: String): List<String> =
        raw.split(',', '\n', '\r')
            .map { it.trim().removePrefix("#").replace(Regex("\\s+"), "_").lowercase(Locale.ROOT) }
            .filter { it.length in 2..64 }
            .distinct()
            .take(100)

    private fun decodeThumbnail(path: String): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 220 || bounds.outHeight / sample > 220) sample *= 2
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            })
        } catch (_: Exception) {
            null
        }
    }

    private fun statusColor(status: String): Int = when (status) {
        "approved" -> Color.rgb(52, 211, 153)
        "rejected" -> Color.rgb(248, 113, 113)
        else -> Color.rgb(251, 191, 36)
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes bytes"
    }

    private fun panel(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(14), dp(14), dp(14))
        setBackgroundResource(R.drawable.bg_dark_card)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) }
    }

    private fun textView(value: String, size: Float, bold: Boolean, color: Int): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun button(value: String): AppCompatButton = AppCompatButton(this).apply {
        text = value
        isAllCaps = false
        textSize = 12f
        setTextColor(Color.WHITE)
        setBackgroundResource(R.drawable.bg_dark_chip)
        minHeight = dp(40)
        minimumHeight = dp(40)
        setPadding(dp(10), 0, dp(10), 0)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
