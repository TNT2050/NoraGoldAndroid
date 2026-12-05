package ir.noragold.coinscanner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** Classical visual feature extraction; not a trained authenticity classifier. */
object CoinVisionAnalyzer {
    data class Result(
        val detected: Boolean,
        val diameterPixels: Double = 0.0,
        val centerX: Double = 0.0,
        val centerY: Double = 0.0,
        val imageWidth: Int = 0,
        val imageHeight: Int = 0,
        val visualDetails: String = "",
        val message: String
    )

    fun analyze(file: File): Result {
        if (!OpenCVLoader.initLocal()) return Result(false, message = "موتور بینایی راه‌اندازی نشد.")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return Result(false, message = "فایل تصویر خوانده نشد.")
        val sample = max(1, kotlin.math.ceil(max(bounds.outWidth, bounds.outHeight) / 1400.0).toInt())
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
            Imgproc.HoughCircles(blurred, circles, Imgproc.HOUGH_GRADIENT, 1.2, minSide / 3.0,
                120.0, 32.0, max(30, (minSide * 0.12).toInt()), (minSide * 0.49).toInt())
            if (circles.empty() || circles.cols() == 0) return Result(false,
                imageWidth = bitmap.width, imageHeight = bitmap.height,
                message = "مرز دایره‌ای سکه پیدا نشد؛ عکس کامل و روبه‌رو باشد.")
            var best = doubleArrayOf()
            var bestRadius = 0.0
            for (i in 0 until circles.cols()) {
                val v = circles.get(0, i) ?: continue
                if (v.size >= 3 && v[2] > bestRadius) { best = v; bestRadius = v[2] }
            }
            if (best.size < 3) return Result(false, imageWidth = bitmap.width,
                imageHeight = bitmap.height, message = "مرز سکه واضح نیست.")
            val radius = best[2]
            val diameter = radius * 2.0
            val ratio = diameter / minSide
            if (ratio < 0.18 || ratio > 0.96) return Result(false, diameter, best[0], best[1],
                bitmap.width, bitmap.height, message = "کادر عکس برای تحلیل مناسب نیست.")

            // Crop the coin face inward from its detected rim and quantify visible surface features.
            val inset = (radius * 0.10).toInt().coerceAtLeast(2)
            val left = (best[0] - radius + inset).toInt().coerceIn(0, gray.cols() - 1)
            val top = (best[1] - radius + inset).toInt().coerceIn(0, gray.rows() - 1)
            val right = (best[0] + radius - inset).toInt().coerceIn(left + 1, gray.cols())
            val bottom = (best[1] + radius - inset).toInt().coerceIn(top + 1, gray.rows())
            val face = gray.submat(Rect(left, top, right - left, bottom - top))
            val smooth = Mat(); val lap = Mat(); val edges = Mat()
            val mean = MatOfDouble(); val std = MatOfDouble(); val lapMean = MatOfDouble(); val lapStd = MatOfDouble()
            try {
                Imgproc.GaussianBlur(face, smooth, Size(3.0, 3.0), 0.0)
                Core.meanStdDev(smooth, mean, std)
                Imgproc.Laplacian(smooth, lap, org.opencv.core.CvType.CV_64F)
                Core.meanStdDev(lap, lapMean, lapStd)
                Imgproc.Canny(smooth, edges, 65.0, 150.0)
                val edgePct = 100.0 * Core.countNonZero(edges).toDouble() / max(1L, edges.total()).toDouble()
                val contrast = std.get(0, 0)?.get(0) ?: 0.0
                val texture = lapStd.get(0, 0)?.get(0) ?: 0.0
                val brightness = mean.get(0, 0)?.get(0) ?: 0.0
                val detail = String.format(Locale.US,
                    "شاخص‌های سطح: کنتراست %.1f، ریزبافت %.1f، تراکم لبه %.1f%%، روشنایی %.1f/255",
                    contrast, texture, edgePct, brightness)
                return Result(true, diameter, best[0], best[1], bitmap.width, bitmap.height,
                    detail, "مرز سکه و شاخص‌های بافت و لبه‌های سطح اندازه‌گیری شد.")
            } finally {
                face.release(); smooth.release(); lap.release(); edges.release()
                mean.release(); std.release(); lapMean.release(); lapStd.release()
            }
        } catch (e: Exception) {
            return Result(false, imageWidth = bitmap.width, imageHeight = bitmap.height,
                message = "تحلیل تصویر کامل نشد: " + (e.message ?: "خطای پردازش"))
        } finally {
            rgba.release(); gray.release(); blurred.release(); circles.release(); bitmap.recycle()
        }
    }
}
