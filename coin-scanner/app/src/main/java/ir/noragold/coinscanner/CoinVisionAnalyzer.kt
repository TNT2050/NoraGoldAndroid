package ir.noragold.coinscanner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * On-device classical computer-vision stage.
 * Detects a circular coin boundary only; it is NOT a trained denomination
 * classifier and cannot certify authenticity or mint origin.
 */
object CoinVisionAnalyzer {
    data class Result(
        val detected: Boolean,
        val diameterPixels: Double = 0.0,
        val centerX: Double = 0.0,
        val centerY: Double = 0.0,
        val imageWidth: Int = 0,
        val imageHeight: Int = 0,
        val message: String
    )

    fun analyze(file: File): Result {
        if (!OpenCVLoader.initLocal()) {
            return Result(false, message = "موتور بینایی روی این دستگاه راه‌اندازی نشد.")
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return Result(false, message = "فایل تصویر قابل خواندن نیست.")
        }
        // Cap processing resolution to keep memory and CPU use safe on mid-range Android phones.\n        val largestSide = max(bounds.outWidth, bounds.outHeight)\n        val sample = max(1, kotlin.math.ceil(largestSide / 1000.0).toInt())
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: return Result(false, message = "رمزگشایی تصویر ناموفق بود.")
        val rgba = Mat()
        val gray = Mat()
        val blurred = Mat()
        val circles = Mat()
        try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.GaussianBlur(gray, blurred, Size(9.0, 9.0), 2.0)
            val minSide = min(gray.cols(), gray.rows()).toDouble()
            Imgproc.HoughCircles(
                blurred, circles, Imgproc.HOUGH_GRADIENT,
                1.2, minSide / 3.0, 120.0, 32.0,
                max(30, (minSide * 0.12).toInt()), (minSide * 0.49).toInt()
            )
            if (circles.empty() || circles.cols() == 0) {
                return Result(false, imageWidth = bitmap.width, imageHeight = bitmap.height,
                    message = "لبه دایره‌ای سکه با اطمینان کافی پیدا نشد؛ سکه را کامل، روبه‌رو و روی زمینه ساده عکاسی کنید.")
            }
            var best = doubleArrayOf()
            var bestRadius = 0.0
            for (i in 0 until circles.cols()) {
                val v = circles.get(0, i) ?: continue
                if (v.size >= 3 && v[2] > bestRadius) {
                    best = v
                    bestRadius = v[2]
                }
            }
            if (best.size < 3) {
                return Result(false, imageWidth = bitmap.width, imageHeight = bitmap.height,
                    message = "مرز سکه واضح نیست؛ عکس دیگری با نور یکنواخت بگیرید.")
            }
            val diameter = best[2] * 2.0
            val ratio = diameter / minSide
            if (ratio < 0.18 || ratio > 0.96) {
                return Result(false, diameter, best[0], best[1], bitmap.width, bitmap.height,
                    "دایره پیدا شد اما اندازه آن با محدوده معمول سکه در کادر سازگار نیست؛ فاصله دوربین را تنظیم کنید.")
            }
            return Result(true, diameter, best[0], best[1], bitmap.width, bitmap.height,
                "مرز دایره‌ای سکه در تصویر شناسایی شد.")
        } catch (e: Exception) {
            return Result(false, imageWidth = bitmap.width, imageHeight = bitmap.height,
                message = "تحلیل تصویر کامل نشد: " + (e.message ?: "خطای پردازش"))
        } finally {
            rgba.release()
            gray.release()
            blurred.release()
            circles.release()
            bitmap.recycle()
        }
    }
}
