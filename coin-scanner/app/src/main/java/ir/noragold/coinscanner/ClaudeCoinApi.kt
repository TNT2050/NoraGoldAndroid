package ir.noragold.coinscanner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.max

/**
 * Sends coin photos to the private FastAPI service.
 * The Anthropic API key is never stored in the Android application.
 */
object ClaudeCoinApi {
    private const val MAX_IMAGE_BYTES = 4_800_000
    private const val MAX_IMAGE_SIDE = 1800

    fun analyze(
        baseUrl: String,
        front: File,
        back: File?,
        coinType: String,
        expectedWeight: Double?,
        measuredWeight: Double?
    ): String {
        if (baseUrl.isBlank()) throw IOException("نشانی سرور هوش مصنوعی تنظیم نشده است.")
        val endpoint = baseUrl.trim().trimEnd('/') + "/classify"
        val boundary = "NoraGold-" + UUID.randomUUID().toString().replace("-", "")
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 120000
            doOutput = true
            useCaches = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }

        try {
            DataOutputStream(connection.outputStream.buffered()).use { out ->
                writeFilePart(out, boundary, "front", front)
                if (back != null && back.exists()) writeFilePart(out, boundary, "back", back)
                writeField(out, boundary, "coin_type", coinType)
                writeField(out, boundary, "expected_weight", expectedWeight?.toString() ?: "")
                writeField(out, boundary, "measured_weight", measuredWeight?.toString() ?: "")
                out.writeBytes("--$boundary--\r\n")
                out.flush()
            }

            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (status !in 200..299) {
                val detail = try {
                    JSONObject(body).optString("detail", body)
                } catch (_: Exception) { body }
                throw IOException("خطای سرور ($status): " + detail.take(500))
            }
            return formatResult(JSONObject(body))
        } finally {
            connection.disconnect()
        }
    }

    private fun writeField(out: DataOutputStream, boundary: String, name: String, value: String) {
        out.writeBytes("--$boundary\r\n")
        out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
        out.write(value.toByteArray(Charsets.UTF_8))
        out.writeBytes("\r\n")
    }

    private fun writeFilePart(out: DataOutputStream, boundary: String, name: String, file: File) {
        val bytes = makeJpeg(file)
        out.writeBytes("--$boundary\r\n")
        out.writeBytes("Content-Disposition: form-data; name=\"$name\"; filename=\"$name.jpg\"\r\n")
        out.writeBytes("Content-Type: image/jpeg\r\n\r\n")
        out.write(bytes)
        out.writeBytes("\r\n")
    }

    private fun makeJpeg(file: File): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("تصویر قابل خواندن نیست.")
        val sample = max(1, ceil(max(bounds.outWidth, bounds.outHeight) / MAX_IMAGE_SIDE.toDouble()).toInt())
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: throw IOException("باز کردن تصویر ناموفق بود.")
        try {
            var quality = 90
            var bytes: ByteArray
            do {
                val output = ByteArrayOutputStream()
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) {
                    throw IOException("فشرده‌سازی تصویر ناموفق بود.")
                }
                bytes = output.toByteArray()
                quality -= 6
            } while (bytes.size > MAX_IMAGE_BYTES && quality >= 60)
            if (bytes.size > MAX_IMAGE_BYTES) throw IOException("حجم تصویر پس از فشرده‌سازی هنوز زیاد است.")
            return bytes
        } finally {
            bitmap.recycle()
        }
    }

    private fun formatResult(data: JSONObject): String = buildString {
        val verdict = data.optString("verdict", "نامشخص")
        val verdictText = when (verdict) {
            "بانکی" -> "بانکی از نظر نشانه‌های ظاهری"
            "احتمال_بانکی" -> "احتمالاً بانکی"
            "غیربانکی" -> "غیربانکی از نظر نشانه‌های ظاهری"
            "احتمال_غیربانکی" -> "احتمالاً غیربانکی"
            else -> "نامشخص؛ شواهد کافی نیست"
        }
        append("نتیجه تحلیل هوش مصنوعی Claude\n")
        append("ارزیابی: ").append(verdictText).append("\n")
        val coinType = data.optString("coin_type", "نامشخص")
        append("نوع سکه برآوردشده از تصویر: ").append(coinType).append("\n")
        val coinConfidence = data.optDouble("coin_type_confidence", -1.0)
        if (coinConfidence >= 0) append("اطمینان تشخیص نوع: ").append((coinConfidence * 100).toInt()).append("٪\n")
        val confidence = data.optDouble("confidence", 0.0)
        append("اطمینان تحلیل ظاهری: ").append((confidence * 100).toInt()).append("٪\n\n")

        append("بررسی نشانه‌ها:\n")
        val features = data.optJSONArray("features") ?: JSONArray()
        for (i in 0 until features.length()) {
            val item = features.optJSONObject(i) ?: continue
            append("• ").append(item.optString("name", "نشانه"))
            append(" — ").append(item.optString("status", "نامشخص"))
            val note = item.optString("note", "")
            if (note.isNotBlank()) append(": ").append(note)
            append("\n")
        }

        val weight = data.optJSONObject("weight_check")
        if (weight != null && !weight.isNull("diff_percent")) {
            append("\nکنترل وزن: اختلاف ")
                .append(weight.optDouble("diff_percent", 0.0)).append("٪")
            if (weight.optBoolean("warning", false)) append(" — نیازمند بررسی")
            append("\n")
        }

        val suggestions = data.optJSONArray("suggestions") ?: JSONArray()
        if (suggestions.length() > 0) {
            append("\nپیشنهادها:\n")
            for (i in 0 until suggestions.length()) {
                val suggestion = suggestions.optString(i)
                if (suggestion.isNotBlank()) append("• ").append(suggestion).append("\n")
            }
        }
        val disclaimer = data.optString("disclaimer", "")
        if (disclaimer.isNotBlank()) append("\n").append(disclaimer)
    }
}
