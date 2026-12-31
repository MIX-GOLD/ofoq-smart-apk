package com.ofoq.imagedownloader

import android.net.Uri
import org.json.JSONObject

internal object OfoqSmartBrain {

    fun decide(action: String, factsJson: String): String {
        val facts = try {
            JSONObject(factsJson)
        } catch (_: Exception) {
            JSONObject()
        }

        val pageUrl = facts.optString("pageUrl")
        val uri = try { Uri.parse(pageUrl) } catch (_: Exception) { null }
        val host = uri?.host.orEmpty().lowercase()
        val scheme = uri?.scheme.orEmpty().lowercase()
        val onFreeimage = (scheme == "https" || scheme == "http") &&
            (host == "freeimage.host" || host.endsWith(".freeimage.host"))
        val expectedHost = facts.optString("expectedHost").trim().lowercase()
        val onExpectedHost = when (expectedHost) {
            "imgbb.com" -> (scheme == "https" || scheme == "http") &&
                (host == "imgbb.com" || host.endsWith(".imgbb.com"))
            "freeimage.host" -> onFreeimage
            else -> onFreeimage
        }

        val autoUpload = facts.optBoolean("autoUpload", false)
        val uploadStarted = facts.optBoolean("uploadStarted", false)
        val expected = facts.optInt("expectedCount", 0)
        val selected = facts.optInt("selectedCount", 0)
        val uploaded = facts.optInt("uploadedCount", 0)
        val retryCount = facts.optInt("retryCount", 0)
        val recoveryAttempts = facts.optInt("recoveryAttempts", 0)
        val candidateSource = facts.optString("candidateSource").trim()
        val albumDetected = facts.optBoolean("albumDetected", false)
        val clickObserved = facts.optBoolean("clickObserved", false)
        val buttonVisible = facts.optBoolean("buttonVisible", false)
        val buttonEnabled = facts.optBoolean("buttonEnabled", false)
        val nameFieldReady = facts.optBoolean("nameFieldReady", false)

        fun result(allow: Boolean, message: String): String =
            JSONObject()
                .put("allow", allow)
                .put("action", action)
                .put("message", message)
                .toString()

        if (action == "recover_upload_host") {
            if (!autoUpload) {
                return result(false, "لا توجد دفعة رفع نشطة؛ لن ينقل العقل الذكي التبويب.")
            }
            if (onExpectedHost) {
                return result(false, "الصفحة الحالية هي موقع الصور المطلوب بالفعل؛ لا حاجة لفتح تبويب آخر.")
            }
            if (recoveryAttempts >= 2) {
                return result(
                    false,
                    "تكرر استبدال تبويب الرفع مرتين؛ أوقفنا الاسترجاع التلقائي لحماية الدفعة. افتح موقع الصور يدويًا أو اضغط إيقاف."
                )
            }
            val foundFrom = candidateSource.ifBlank { "السجلات" }
            val loadedHostLabel = host.ifBlank { "صفحة أخرى" }
            val targetHostLabel = expectedHost.ifBlank { "freeimage.host" }
            return result(
                true,
                "اكتشف Ofoq Smart Brain تحميل ($loadedHostLabel) مكان ($targetHostLabel)؛ تم البحث في $foundFrom وسيفتح تبويبًا آخر لاستكمال الرفع."
            )
        }

        if (!onFreeimage) {
            return result(false, "العقل الذكي أوقف المحاولة لأن الصفحة الحالية ليست Freeimage.")
        }
        if (!autoUpload) {
            return result(false, "الرفع التلقائي غير مفعّل؛ لن ينفّذ العقل الذكي أي ضغطة إضافية.")
        }

        return when (action) {
            "retry_upload_click" -> when {
                uploadStarted -> result(
                    false,
                    "الموقع استقبل أمر الرفع بالفعل؛ لن نضغط مرة ثانية حتى لا نكرر رفع الصور."
                )
                expected <= 0 || selected != expected -> result(
                    false,
                    "عدد الملفات المختارة لا يطابق الدفعة المطلوبة؛ أوقفنا إعادة المحاولة لحماية الصور."
                )
                !buttonVisible || !buttonEnabled -> result(
                    false,
                    "زر الرفع غير ظاهر أو غير مفعّل؛ لن نضغط على عنصر غير مؤكد."
                )
                retryCount >= 1 -> result(
                    false,
                    "تمت تجربة تصحيح آمنة واحدة ولم تنجح؛ أوقفنا الضغط التلقائي."
                )
                else -> result(
                    true,
                    "العقل الذكي لاحظ أن ضغطة الرفع لم تصل إلى الصفحة. سيفحص الزر ويعيد المحاولة مرة واحدة فقط."
                )
            }

            "retry_album_click" -> when {
                albumDetected -> result(
                    false,
                    "تم اكتشاف صفحة ألبوم؛ لن نكرر أمر إنشاء الألبوم."
                )
                expected <= 0 || uploaded != expected -> result(
                    false,
                    "لم يتم تأكيد كل صور الدفعة؛ لن يحاول العقل الذكي إنشاء ألبوم ناقص."
                )
                !nameFieldReady || !buttonVisible || !buttonEnabled -> result(
                    false,
                    "خانة اسم الألبوم أو زر الإنشاء غير جاهز؛ لن ينفّذ العقل الذكي ضغطة غير مؤكدة."
                )
                clickObserved -> result(
                    false,
                    "الموقع استقبل ضغطة إنشاء الألبوم؛ سننتظر النتيجة بدل تكرارها."
                )
                retryCount >= 1 -> result(
                    false,
                    "تعذر إرسال ضغطة إنشاء الألبوم بعد محاولة تصحيح واحدة؛ أوقفنا المحاولة لتجنب إنشاء ألبومات مكررة."
                )
                else -> result(
                    true,
                    "العقل الذكي لاحظ أن ضغطة إنشاء الألبوم لم تصل إلى الصفحة. سيتحقق من البيانات ويعيد المحاولة مرة واحدة فقط."
                )
            }

            else -> result(false, "لا توجد قاعدة تصحيح آمنة لهذا الإجراء؛ أوقفنا التنفيذ بدل التخمين.")
        }
    }
}
