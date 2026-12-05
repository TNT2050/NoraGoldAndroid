package ir.noragold.coinscanner

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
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
    private lateinit var frontPreview: ImageView
    private lateinit var backPreview: ImageView
    private lateinit var coinType: Spinner
    private lateinit var weightInput: EditText
    private lateinit var diameterInput: EditText
    private lateinit var report: TextView
    private lateinit var resultBadge: TextView
    private lateinit var photoStatus: TextView
    private var imageCapture: ImageCapture? = null
    private var frontFile: File? = null
    private var backFile: File? = null

    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera()
        else Toast.makeText(this, "برای عکس‌برداری مجوز دوربین لازم است؛ از گالری هم می‌توانید استفاده کنید.", Toast.LENGTH_LONG).show()
    }
    private val frontPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) saveGalleryImage(uri, true)
    }
    private val backPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) saveGalleryImage(uri, false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    private fun buildScreen() {
        val scroll = ScrollView(this).apply { setBackgroundColor(0xFF101010.toInt()) }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(28))
        }
        scroll.addView(page)
        setContentView(scroll)

        page.addView(label("NORA GOLD", 26, 0xFFC69A35.toInt(), true))
        page.addView(label("COIN SCANNER • نسخه ۱.۶", 15, 0xFFFFFFFF.toInt(), true))
        page.addView(label("سامانه تصویربرداری و ارزیابی اولیه سکه طلا", 13, 0xFFBDBDBD.toInt()))
        page.addView(space(12))

        previewView = PreviewView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220))
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        page.addView(previewView)
        photoStatus = label("روی سکه: ثبت نشده | پشت سکه: ثبت نشده", 13, 0xFFE0C77A.toInt())
        page.addView(photoStatus)
        page.addView(actionButton("عکس‌برداری از روی سکه") { takePhoto(true) })
        page.addView(actionButton("انتخاب تصویر روی سکه از گالری") { frontPicker.launch("image/*") })
        page.addView(actionButton("عکس‌برداری از پشت سکه") { takePhoto(false) })
        page.addView(actionButton("انتخاب تصویر پشت سکه از گالری") { backPicker.launch("image/*") })

        page.addView(space(10))
        page.addView(label("پیش‌نمایش تصاویر", 15, 0xFFFFFFFF.toInt(), true))
        val previews = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; weightSum = 2f }
        frontPreview = photoPreview("روی سکه")
        backPreview = photoPreview("پشت سکه")
        previews.addView(frontPreview, LinearLayout.LayoutParams(0, dp(145), 1f).apply { marginEnd = dp(5) })
        previews.addView(backPreview, LinearLayout.LayoutParams(0, dp(145), 1f).apply { marginStart = dp(5) })
        page.addView(previews)

        page.addView(space(14))
        page.addView(label("نوع سکه (اختیاری)", 14, 0xFFFFFFFF.toInt(), true))
        coinType = Spinner(this)
        val choices = listOf("نامشخص", "تمام بهار آزادی - طرح امامی", "تمام بهار آزادی - طرح قدیم", "نیم سکه", "ربع سکه", "سکه گرمی")
        coinType.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, choices)
        page.addView(coinType)

        page.addView(space(8))
        page.addView(label("وزن به گرم (اختیاری)", 14, 0xFFFFFFFF.toInt(), true))
        weightInput = edit("مثلاً ۸٫۱۳۳")
        page.addView(weightInput)
        page.addView(space(8))
        page.addView(label("قطر به میلی‌متر (اختیاری)", 14, 0xFFFFFFFF.toInt(), true))
        diameterInput = edit("مثلاً ۲۲")
        page.addView(diameterInput)

        page.addView(space(14))
        page.addView(actionButton("ارزیابی تصاویر و اطلاعات") { evaluate() })
        page.addView(space(10))
        resultBadge = label("نتیجه: هنوز بررسی نشده", 19, 0xFFFFFFFF.toInt(), true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(16), dp(12), dp(16))
            setBackgroundColor(0xFF665522.toInt())
        }
        page.addView(resultBadge)
        report = label("برای شروع، تصویر روی سکه و پشت سکه را ثبت یا از گالری انتخاب کنید.", 14, 0xFFFFFFFF.toInt())
        report.setPadding(dp(12), dp(12), dp(12), dp(12))
        report.setBackgroundColor(0xFF242424.toInt())
        page.addView(report)

        page.addView(space(10))
        page.addView(label("محدودیت نسخه ۱.۶: این نسخه فایل و وضوح عکس را بررسی می‌کند، اما هنوز مدل هوش مصنوعی آموزش‌دیده و بانک تصاویر مرجع ندارد. بنابراین بانکی یا غیربانکی بودن و اصالت سکه را قطعی اعلام نمی‌کند.", 12, 0xFFFFCC80.toInt()))
        page.addView(space(18))
        page.addView(label("گالری طلای نورا", 18, 0xFFC69A35.toInt(), true))
        page.addView(label("شیراز، بازار زرگرها، پاساژ الماس، طبقه منفی ۱، پلاک ۳", 13, 0xFFE0D6C3.toInt()))
        page.addView(label("@noragold_gallery97", 13, 0xFFE0D6C3.toInt()))
        page.addView(actionButton("صفحه اینستاگرام نورا گلد") { openExternal("https://www.instagram.com/noragold_gallery97/") })
        page.addView(space(10))
        page.addView(actionButton("صفحه بررسی به‌روزرسانی برنامه") {
            openExternal("https://github.com/TNT2050/NoraGoldAndroid/actions/workflows/coin-scanner-v1.yml")
        })
    }

    private fun label(value: String, size: Int, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(4))
        }

    private fun edit(hintValue: String): EditText =
        EditText(this).apply {
            hint = hintValue
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF999999.toInt())
            setPadding(dp(12), dp(9), dp(12), dp(9))
            setBackgroundColor(0xFF292929.toInt())
        }

    private fun actionButton(title: String, action: () -> Unit): Button =
        Button(this).apply {
            text = title
            isAllCaps = false
            setTextColor(0xFF111111.toInt())
            backgroundTintList = android.content.res.ColorStateList.valueOf(0xFFC69A35.toInt())
            setOnClickListener { action() }
        }

    private fun space(height: Int): TextView =
        TextView(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(height)) }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun photoPreview(description: String): ImageView =
        ImageView(this).apply {
            contentDescription = description
            setBackgroundColor(0xFF292929.toInt())
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setImageResource(android.R.drawable.ic_menu_camera)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }

    private fun showPhoto(file: File?, target: ImageView) {
        if (file == null || !file.exists()) {
            target.setImageResource(android.R.drawable.ic_menu_camera)
            return
        }
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val largest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            val sample = (largest / 600).coerceAtLeast(1)
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = BitmapFactory.decodeFile(file.absolutePath, options)
            if (bitmap != null) target.setImageBitmap(bitmap)
            else target.setImageResource(android.R.drawable.ic_menu_camera)
        } catch (_: Exception) {
            target.setImageResource(android.R.drawable.ic_menu_camera)
        }
    }

    private fun updatePhotoStatus() {
        photoStatus.text = "روی سکه: " + (if (frontFile != null) "ثبت شد ✓" else "ثبت نشده") +
            " | پشت سکه: " + (if (backFile != null) "ثبت شد ✓" else "ثبت نشده")
        showPhoto(frontFile, frontPreview)
        showPhoto(backFile, backPreview)
    }

    private fun saveGalleryImage(uri: Uri, front: Boolean) {
        try {
            val directory = File(cacheDir, "coin_scans").apply { mkdirs() }
            val file = File(directory, (if (front) "front_" else "back_") + System.currentTimeMillis() + ".jpg")
            val input = contentResolver.openInputStream(uri) ?: throw IllegalStateException("فایل تصویر خوانده نشد")
            input.use { stream -> file.outputStream().use { output -> stream.copyTo(output) } }
            if (front) frontFile = file else backFile = file
            updatePhotoStatus()
            Toast.makeText(this, "تصویر از گالری اضافه شد", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            Toast.makeText(this, "خواندن تصویر ناموفق بود: " + (error.localizedMessage ?: "خطای نامشخص"), Toast.LENGTH_LONG).show()
        }
    }

    private fun startCamera() {
        try {
            val providerFuture = ProcessCameraProvider.getInstance(applicationContext)
            providerFuture.addListener({
                try {
                    if (isFinishing || isDestroyed) return@addListener
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    val capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                    provider.unbindAll()
                    provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                    imageCapture = capture
                } catch (_: Exception) {
                    imageCapture = null
                    Toast.makeText(this, "دوربین آماده نشد؛ از گالری استفاده کنید.", Toast.LENGTH_LONG).show()
                }
            }, ContextCompat.getMainExecutor(this))
        } catch (_: Exception) {
            imageCapture = null
            Toast.makeText(this, "راه‌اندازی دوربین ممکن نشد؛ از گالری استفاده کنید.", Toast.LENGTH_LONG).show()
        }
    }

    private fun takePhoto(front: Boolean) {
        val capture = imageCapture
        if (capture == null) {
            Toast.makeText(this, "دوربین آماده نیست؛ از گالری استفاده کنید.", Toast.LENGTH_SHORT).show()
            return
        }
        val directory = File(getExternalFilesDir(null), "coin_scans").apply { mkdirs() }
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(directory, timestamp + (if (front) "_front.jpg" else "_back.jpg"))
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        capture.takePicture(options, ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                if (front) frontFile = file else backFile = file
                updatePhotoStatus()
                Toast.makeText(this@MainActivity, "تصویر ذخیره شد", Toast.LENGTH_SHORT).show()
            }
            override fun onError(exception: ImageCaptureException) {
                Toast.makeText(this@MainActivity, "خطای ثبت عکس: " + exception.message, Toast.LENGTH_LONG).show()
            }
        })
    }

    private fun parseMeasurement(value: String): Double? {
        val normalized = value.trim()
            .replace('۰', '0').replace('۱', '1').replace('۲', '2')
            .replace('۳', '3').replace('۴', '4').replace('۵', '5')
            .replace('۶', '6').replace('۷', '7').replace('۸', '8')
            .replace('۹', '9').replace('٫', '.').replace(',', '.')
        return normalized.toDoubleOrNull()
    }

    private fun imageQuality(file: File?): String {
        if (file == null || !file.exists()) return "ثبت نشده"
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            when {
                width <= 0 || height <= 0 -> "فایل قابل خواندن نیست"
                minOf(width, height) < 700 -> "وضوح پایین (" + width + "×" + height + ")"
                file.length() < 25000 -> "حجم فایل کم است"
                else -> "ابعاد مناسب (" + width + "×" + height + ")"
            }
        } catch (_: Exception) {
            "خطا در بررسی فایل"
        }
    }

    private fun evaluate() {
        val weightText = weightInput.text.toString().trim()
        val diameterText = diameterInput.text.toString().trim()
        val weight = parseMeasurement(weightText)
        val diameter = parseMeasurement(diameterText)
        val selectedType = coinType.selectedItem?.toString() ?: "نامشخص"
        val frontPresent = frontFile != null
        val backPresent = backFile != null

        resultBadge.text = if (!frontPresent || !backPresent) "نتیجه: تصاویر ناقص" else "نتیجه: نیازمند بررسی تخصصی"
        resultBadge.setBackgroundColor(0xFF665522.toInt())
        report.text = buildString {
            append("گزارش ارزیابی مقدماتی — نسخه ۱.۶\n")
            append("نوع انتخابی: " + selectedType + "\n")
            append("تصویر روی سکه: " + (if (frontPresent) "ثبت شده" else "ثبت نشده") + "\n")
            append("کیفیت تصویر روی سکه: " + imageQuality(frontFile) + "\n")
            append("تصویر پشت سکه: " + (if (backPresent) "ثبت شده" else "ثبت نشده") + "\n")
            append("کیفیت تصویر پشت سکه: " + imageQuality(backFile) + "\n")
            append("وزن واردشده: " + (weight?.let { it.toString() + " گرم" } ?: "ثبت نشده") + "\n")
            append("قطر واردشده: " + (diameter?.let { it.toString() + " میلی‌متر" } ?: "ثبت نشده") + "\n\n")
            append("تشخیص بانکی یا غیربانکی در این نسخه فعال نیست. برای چنین تشخیصی به مدل آموزش‌دیده و تصاویر مرجع معتبر از هر دو طرف سکه نیاز است. وزن و قطر نیز فقط اطلاعات کمکی هستند و به‌تنهایی اصالت را ثابت نمی‌کنند.")
        }
    }

    private fun openExternal(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, "باز کردن پیوند ممکن نشد", Toast.LENGTH_LONG).show()
        }
    }
}