package ir.noragold.coinscanner

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var previewView: PreviewView
    private var imageCapture: ImageCapture? = null
    private var frontFile: File? = null
    private var backFile: File? = null
    private lateinit var coinType: Spinner
    private lateinit var weightInput: EditText
    private lateinit var diameterInput: EditText
    private lateinit var report: TextView
    private lateinit var photoStatus: TextView

    private val cameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera()
        else report.text = "برای عکس‌برداری، مجوز دوربین لازم است."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED) startCamera()
        else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    private fun buildScreen() {
        val scroll = ScrollView(this).apply { setBackgroundColor(0xFF101010.toInt()) }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 24, 22, 28)
        }
        scroll.addView(page)
        setContentView(scroll)

        page.addView(label("NORA GOLD", 25, 0xFFC69A35.toInt(), true))
        page.addView(label("COIN SCANNER • نسخه ۱.۱", 14, 0xFFFFFFFF.toInt(), true))
        page.addView(label("سامانه تصویربرداری و ارزیابی اولیه سکه طلا", 13, 0xFFBDBDBD.toInt()))
        page.addView(space(14))

        previewView = PreviewView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(230)
            )
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        page.addView(previewView)
        photoStatus = label("هنوز عکسی ثبت نشده است", 13, 0xFFC69A35.toInt())
        page.addView(photoStatus)
        page.addView(actionButton("ثبت تصویر روی سکه") { takePhoto(true) })
        page.addView(actionButton("ثبت تصویر پشت سکه") { takePhoto(false) })
        page.addView(space(14))

        page.addView(label("نوع سکه", 14, 0xFFFFFFFF.toInt(), true))
        coinType = Spinner(this)
        val types = listOf(
            "تمام بهار آزادی - طرح امامی", "تمام بهار آزادی - طرح قدیم",
            "نیم سکه", "ربع سکه", "سکه گرمی", "نامشخص"
        )
        coinType.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, types)
        page.addView(coinType)

        page.addView(space(8))
        page.addView(label("وزن اندازه‌گیری‌شده (گرم)", 14, 0xFFFFFFFF.toInt(), true))
        weightInput = edit("مثلاً ۸٫۱۳۳")
        page.addView(weightInput)
        page.addView(space(8))
        page.addView(label("قطر اندازه‌گیری‌شده (میلی‌متر)", 14, 0xFFFFFFFF.toInt(), true))
        diameterInput = edit("مثلاً ۲۲")
        page.addView(diameterInput)
        page.addView(space(14))

        page.addView(actionButton("ارزیابی اولیه سکه") { evaluate() })
        page.addView(space(12))
        report = label(
            "نتیجه: در انتظار ثبت اطلاعات\n\nاین نسخه هنوز مدل آموزش‌دیده اصالت‌سنج یا بانک مشخصات مرجع ندارد.",
            14, 0xFFFFFFFF.toInt()
        )
        report.setPadding(14, 14, 14, 14)
        report.setBackgroundColor(0xFF242424.toInt())
        page.addView(report)
        page.addView(space(10))
        page.addView(label(
            "هشدار: عکس به‌تنهایی برای تشخیص قطعی اصالت کافی نیست. نتیجه نهایی باید با ابزارهای فیزیکی و مرجع معتبر بررسی شود.",
            12, 0xFFFFCC80.toInt()
        ))
    }

    private fun startCamera() {
        try {
            val future = ProcessCameraProvider.getInstance(applicationContext)
            future.addListener({
                try {
                    if (isFinishing || isDestroyed) return@addListener
                    val provider = future.get()
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()
                    provider.unbindAll()
                    provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                    imageCapture = capture
                    report.text = "دوربین آماده است. تصاویر روی سکه و پشت سکه را ثبت کنید."
                } catch (e: Exception) {
                    imageCapture = null
                    if (::report.isInitialized) report.text = "برنامه اجرا شد، اما دوربین آماده نشد: " + (e.localizedMessage ?: "خطای نامشخص")
                }
            }, ContextCompat.getMainExecutor(this))
        } catch (e: Exception) {
            imageCapture = null
            if (::report.isInitialized) report.text = "راه‌اندازی دوربین ممکن نشد: " + (e.localizedMessage ?: "خطای نامشخص")
        }
    }
    private fun takePhoto(front: Boolean) {
        val capture = imageCapture ?: run {
            Toast.makeText(this, "دوربین آماده نیست", Toast.LENGTH_SHORT).show()
            return
        }
        val dir = File(getExternalFilesDir(null), "coin_scans").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "${stamp}_${if (front) "front" else "back"}.jpg")
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        capture.takePicture(options, ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    if (front) frontFile = file else backFile = file
                    photoStatus.text =
                        "روی سکه: ${if (frontFile != null) "ثبت شد ✓" else "ثبت نشده"} | پشت سکه: ${if (backFile != null) "ثبت شد ✓" else "ثبت نشده"}"
                    Toast.makeText(this@MainActivity, "تصویر ذخیره شد", Toast.LENGTH_SHORT).show()
                }
                override fun onError(exception: ImageCaptureException) {
                    Toast.makeText(this@MainActivity, "خطا: ${exception.message}", Toast.LENGTH_LONG).show()
                }
            })
    }

    private fun evaluate() {
        val w = weightInput.text.toString().trim()
        val d = diameterInput.text.toString().trim()
        report.text = buildString {
            append("گزارش ارزیابی اولیه\n")
            append("نوع انتخابی: ${coinType.selectedItem}\n")
            append("تصویر روی سکه: ${if (frontFile != null) "ثبت شده" else "ثبت نشده"}\n")
            append("تصویر پشت سکه: ${if (backFile != null) "ثبت شده" else "ثبت نشده"}\n")
            append("وزن: ${if (w.isEmpty()) "نامشخص" else "$w گرم"}\n")
            append("قطر: ${if (d.isEmpty()) "نامشخص" else "$d میلی‌متر"}\n\n")
            append("وضعیت: نیازمند بررسی تخصصی\n")
            append(if (frontFile == null || backFile == null || w.isEmpty() || d.isEmpty())
                "برای تکمیل پرونده، دو تصویر و هر دو اندازه را ثبت کنید."
            else "اطلاعات اولیه ثبت شد؛ برای طبقه‌بندی بانکی/غیربانکی باید با داده‌های مرجع معتبر و آزمون‌های فیزیکی تطبیق داده شود.")
            append("\n\nاین نسخه هنوز مدل هوش مصنوعی اصالت‌سنج ندارد.")
        }
    }

    private fun label(text: String, size: Int, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 4, 0, 4)
        }

    private fun edit(hintText: String) = EditText(this).apply {
        hint = hintText
        setSingleLine(true)
        inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        setTextColor(0xFFFFFFFF.toInt())
        setHintTextColor(0xFF999999.toInt())
        setPadding(dp(12), dp(10), dp(12), dp(10))
        setBackgroundColor(0xFF292929.toInt())
    }

    private fun actionButton(text: String, action: () -> Unit) =
        Button(this).apply {
            this.text = text
            isAllCaps = false
            setTextColor(0xFF111111.toInt())
            backgroundTintList = android.content.res.ColorStateList.valueOf(0xFFC69A35.toInt())
            setOnClickListener { action() }
        }

    private fun space(height: Int) = TextView(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
