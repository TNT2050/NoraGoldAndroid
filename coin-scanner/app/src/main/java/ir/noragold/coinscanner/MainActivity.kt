package ir.noragold.coinscanner

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.graphics.BitmapFactory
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
    private lateinit var frontPreview: ImageView
    private lateinit var backPreview: ImageView
    private var imageCapture: ImageCapture? = null
    private var frontFile: File? = null
    private var backFile: File? = null
    private lateinit var coinType: Spinner
    private lateinit var weightInput: EditText
    private lateinit var diameterInput: EditText
    private lateinit var report: TextView
    private lateinit var resultBadge: TextView
    private lateinit var photoStatus: TextView

    private val cameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera()
        else if (::report.isInitialized) report.text = "برای عکس‌برداری با دوربین، مجوز لازم است. می‌توانید از گالری هم تصویر انتخاب کنید."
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
        page.addView(label("COIN SCANNER • نسخه ۱.۶", 14, 0xFFFFFFFF.toInt(), true))
        page.addView(label("سامانه تصویربرداری و ارزیابی اولیه سکه طلا", 13, 0xFFBDBDBD.toInt()))
        page.addView(space(14))

        previewView = PreviewView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(230)
            )
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        page.addView(previewView)
        photoStatus = label("تصویر روی سکه و پشت سکه هنوز ثبت نشده است", 13, 0xFFC69A35.toInt())
        page.addView(photoStatus)
        page.addView(actionButton("عکس‌برداری از روی سکه") { takePhoto(true) })
        page.addView(actionButton("انتخاب تصویر روی سکه از گالری") { frontPicker.launch("image/*") })
        page.addView(actionButton("عکس‌برداری از پشت سکه") { takePhoto(false) })
        page.addView(actionButton("انتخاب تصویر پشت سکه از گالری") { backPicker.launch("image/*") })

        page.addView(space(8))
        page.addView(label("پیش‌نمایش تصاویر ثبت‌شده", 14, 0xFFFFFFFF.toInt(), true))
        val previews = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 2f
        }
        frontPreview = photoPreview("روی سکه")
        backPreview = photoPreview("پشت سکه")
        previews.addView(frontPreview, LinearLayout.LayoutParams(0, dp(150), 1f).apply {
            marginEnd = dp(6)
        })
        previews.addView(backPreview, LinearLayout.LayoutParams(0, dp(150), 1f).apply {
            marginStart = dp(6)
        })
        page.addView(previews)
        page.addView(space(14))

        page.addView(label("نوع سکه (برای غربالگری اندازه‌ای؛ اختیاری)", 14, 0xFFFFFFFF.toInt(), true))
        coinType = Spinner(this)
        val types = listOf(
            "تمام بهار آزادی - طرح امامی", "تمام بهار آزادی - طرح قدیم",
            "نیم سکه", "ربع سکه", "سکه گرمی", "نامشخص"
        )
        coinType.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, types)
        page.addView(coinType)

        page.addView(space(8))
        page.addView(label("وزن اندازه‌گیری‌شده (گرم) — اختیاری، فقط برای کنترل اندازه", 14, 0xFFFFFFFF.toInt(), true))
        weightInput = edit("مثلاً ۸٫۱۳۳")
        page.addView(weightInput)
        page.addView(space(8))
        page.addView(label("قطر اندازه‌گیری‌شده (میلی‌متر) — اختیاری، فقط برای کنترل اندازه", 14, 0xFFFFFFFF.toInt(), true))
        diameterInput = edit("مثلاً ۲۲")
        page.addView(diameterInput)
        page.addView(space(14))

        page.addView(actionButton("ارزیابی سکه") { evaluate() })
        page.addView(space(12))
        resultBadge = label("نتیجه تشخیص: هنوز بررسی نشده", 20, 0xFFFFFFFF.toInt(), true)
        resultBadge.gravity = android.view.Gravity.CENTER
        resultBadge.setPadding(16, 20, 16, 20)
        resultBadge.setBackgroundColor(0xFF665522.toInt())
        page.addView(resultBadge)
        page.addView(space(10))
        report = label(
            "نتیجه: منتظر ثبت تصویر یا اطلاعات سکه هستیم.",
            14, 0xFFFFFFFF.toInt()
        )
        report.setPadding(14, 14, 14, 14)
        report.setBackgroundColor(0xFF242424.toInt())
        page.addView(report)
        page.addView(space(10))
        page.addView(label(
            "نسخه ۱.۶: ابتدا تصویر واضح از هر دو طرف بگیرید. برنامه وضوح فایل تصویر را کنترل می‌کند؛ تشخیص بانکی/غیربانکی تا زمان افزودن مدل آموزش‌دیده و بانک تصاویر مرجع، نامشخص می‌ماند.",
            12, 0xFFFFCC80.toInt()
        ))

        page.addView(space(18))
        page.addView(label("تماس با ما", 20, 0xFFC69A35.toInt(), true))
        page.addView(space(6))
        val contactCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(0xFF242424.toInt())
        }
        contactCard.addView(label("گالری طلای نورا", 16, 0xFFFFFFFF.toInt(), true))
        contactCard.addView(label("شیراز، بازار زرگرها، پاساژ الماس، طبقه منفی ۱، پلاک ۳", 14, 0xFFE0D6C3.toInt()))
        contactCard.addView(space(6))
        contactCard.addView(label("@noragold_gallery97", 14, 0xFFC69A35.toInt(), true))
        contactCard.addView(actionButton("ارتباط در اینستاگرام") {
            openExternal("https://www.instagram.com/noragold_gallery97/")
        })
        page.addView(contactCard)

        page.addView(space(16))
        page.addView(label("به‌روزرسانی نرم‌افزار", 20, 0xFFC69A35.toInt(), true))
        val updateCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(0xFF242424.toInt())
        }
        updateCard.addView(label("نسخه نصب‌شده: ۱.۶", 14, 0xFFFFFFFF.toInt(), true))
        updateCard.addView(label("برای دریافت آخرین نسخه، وارد صفحه به‌روزرسانی اسکنر شوید و فایل APK را از بخش Artifacts دانلود کنید.", 13, 0xFFE0D6C3.toInt()))
        updateCard.addView(actionButton("بررسی به‌روزرسانی") {
            openExternal("https://github.com/TNT2050/NoraGoldAndroid/actions/workflows/coin-scanner-v1.yml")
        })
        page.addView(updateCard)
    }

    private fun openExternal(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, "باز کردن پیوند ممکن نشد", Toast.LENGTH_LONG).show()
        }
    }

    private fun photoPreview(title: String) = ImageView(this).apply {
        contentDescription = title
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
                } catch (e: Exception) {
                    imageCapture = null
                    Toast.makeText(this, "دوربین آماده نشد؛ می‌توانید از گالری استفاده کنید.", Toast.LENGTH_LONG).show()
                }
            }, ContextCompat.getMainExecutor(this))
        } catch (e: Exception) {
            imageCapture = null
            Toast.makeText(this, "راه‌اندازی دوربین ممکن نشد؛ از گالری استفاده کنید.", Toast.LENGTH_LONG).show()
        }
    }

    private fun saveGalleryImage(uri: android.net.Uri, front: Boolean) {
        try {
            val dir = File(cacheDir, "coin_scans").apply { mkdirs() }
            val file = File(dir, "${if (front) "gallery_front" else "gallery_back"}_${System.currentTimeMillis()}.jpg")
            contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "امکان خواندن تصویر وجود ندارد" }.copyTo(file.outputStream())
            }
            if (front) frontFile = file else backFile = file
            updatePhotoStatus()
            Toast.makeText(this, "تصویر از گالری اضافه شد", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "خواندن تصویر ناموفق بود: ${e.localizedMessage ?: "خطای نامشخص"}", Toast.LENGTH_LONG).show()
        }
    }

    private fun updatePhotoStatus() {
        photoStatus.text =
            "روی سکه: ${if (frontFile != null) "ثبت شد ✓" else "ثبت نشده"} | پشت سکه: ${if (backFile != null) "ثبت شد ✓" else "ثبت نشده"}"
        showPhoto(frontFile, frontPreview)
        showPhoto(backFile, backPreview)
    }

    private fun takePhoto(front: Boolean) {
        val capture = imageCapture ?: run {
            Toast.makeText(this, "دوربین آماده نیست؛ از دکمه انتخاب تصویر از گالری استفاده کنید.", Toast.LENGTH_SHORT).show()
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
                    updatePhotoStatus()
                    Toast.makeText(this@MainActivity, "تصویر ذخیره شد", Toast.LENGTH_SHORT).show()
                }
                override fun onError(exception: ImageCaptureException) {
                    Toast.makeText(this@MainActivity, "خطا: ${exception.message}", Toast.LENGTH_LONG).show()
                }
            })
    }

    private fun parseMeasurement(raw: String): Double? {
        val normalized = raw.trim()
            .replace('۰', '0').replace('۱', '1').replace('۲', '2')
            .replace('۳', '3').replace('۴', '4').replace('۵', '5')
            .replace('۶', '6').replace('۷', '7').replace('۸', '8')
            .replace('۹', '9').replace('٫', '.').replace(',', '.')
        return normalized.toDoubleOrNull()
    }

    // بررسی فنی فایل عکس؛ این تابع اصالت یا نوع سکه را تشخیص نمی‌دهد.
    private fun imageQuality(file: File?): String {
        if (file == null || !file.exists()) return "تصویر ثبت نشده"
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val w = bounds.outWidth
            val h = bounds.outHeight
            when {
                w <= 0 || h <= 0 -> "فایل تصویر قابل خواندن نیست"
                minOf(w, h) < 700 -> "وضوح پایین (${'
        val wText = weightInput.text.toString().trim()
        val dText = diameterInput.text.toString().trim()
        val w = parseMeasurement(wText)
        val d = parseMeasurement(dText)
        val hasFront = frontFile != null
        val hasBack = backFile != null
        val selected = coinType.selectedItem.toString()
        val isFullCoin = selected == "تمام بهار آزادی - طرح امامی" ||
            selected == "تمام بهار آزادی - طرح قدیم"
        val measurementsAvailable = w != null && d != null
        val dimensionsMatch = isFullCoin && measurementsAvailable &&
            w!! in 8.10..8.17 && d!! in 21.8..22.2

        when {
            !isFullCoin || !measurementsAvailable -> {
                resultBadge.text = "نتیجه: نامشخص"
                resultBadge.setBackgroundColor(0xFF665522.toInt())
            }
            dimensionsMatch -> {
                resultBadge.text = "مشخصات اندازه‌ای منطبق ✓"
                resultBadge.setBackgroundColor(0xFF176B3A.toInt())
            }
            else -> {
                resultBadge.text = "مغایرت اندازه‌ای — مشکوک"
                resultBadge.setBackgroundColor(0xFF9D2525.toInt())
            }
        }

        report.text = buildString {
            append("گزارش ارزیابی تصویری مقدماتی — نسخه ۱.۶\n")
            append("نوع انتخابی: $selected\n")
            append("تصویر روی سکه: ${if (hasFront) "ثبت شده" else "ثبت نشده"}\n")
            append("تصویر پشت سکه: ${if (hasBack) "ثبت شده" else "ثبت نشده"}\n")
            append("کنترل تصویر روی سکه: ${imageQuality(frontFile)}\\n")
            append("کنترل تصویر پشت سکه: ${imageQuality(backFile)}\\n")
            append("وزن: ${if (wText.isEmpty()) "ثبت نشده" else "$wText گرم"}\n")
            append("قطر: ${if (dText.isEmpty()) "ثبت نشده" else "$dText میلی‌متر"}\n\n")
            when {
                !isFullCoin -> append("برای این نوع سکه، محدوده غربالگری در این نسخه تعریف نشده است.")
                !measurementsAvailable -> append("برای غربالگری اندازه‌ای، وزن و قطر هر دو باید وارد شوند.")
                dimensionsMatch -> append("وزن و قطر در محدوده غربالگری اولیه قرار دارند؛ این تطبیق اندازه‌ای است و بانکی بودن یا اصالت سکه را ثابت نمی‌کند.")
                else -> append("حداقل یکی از اندازه‌ها خارج از محدوده غربالگری اولیه است. با ترازوی دقیق و کولیس دوباره اندازه‌گیری کنید.")
            }
            append("\n\n")
            append("وضعیت تصاویر: ${if (hasFront && hasBack) "هر دو طرف ثبت شده" else "تصاویر ناقص"}\n")
            append("محدودیت: مدل هوش مصنوعی آموزش‌دیده و بانک مرجع تصویری هنوز اضافه نشده؛ بنابراین تشخیص قطعی بانکی یا غیربانکی انجام نمی‌شود.")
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
}{w}×${'
        val wText = weightInput.text.toString().trim()
        val dText = diameterInput.text.toString().trim()
        val w = parseMeasurement(wText)
        val d = parseMeasurement(dText)
        val hasFront = frontFile != null
        val hasBack = backFile != null
        val selected = coinType.selectedItem.toString()
        val isFullCoin = selected == "تمام بهار آزادی - طرح امامی" ||
            selected == "تمام بهار آزادی - طرح قدیم"
        val measurementsAvailable = w != null && d != null
        val dimensionsMatch = isFullCoin && measurementsAvailable &&
            w!! in 8.10..8.17 && d!! in 21.8..22.2

        when {
            !isFullCoin || !measurementsAvailable -> {
                resultBadge.text = "نتیجه: نامشخص"
                resultBadge.setBackgroundColor(0xFF665522.toInt())
            }
            dimensionsMatch -> {
                resultBadge.text = "مشخصات اندازه‌ای منطبق ✓"
                resultBadge.setBackgroundColor(0xFF176B3A.toInt())
            }
            else -> {
                resultBadge.text = "مغایرت اندازه‌ای — مشکوک"
                resultBadge.setBackgroundColor(0xFF9D2525.toInt())
            }
        }

        report.text = buildString {
            append("گزارش ارزیابی تصویری مقدماتی — نسخه ۱.۶\n")
            append("نوع انتخابی: $selected\n")
            append("تصویر روی سکه: ${if (hasFront) "ثبت شده" else "ثبت نشده"}\n")
            append("تصویر پشت سکه: ${if (hasBack) "ثبت شده" else "ثبت نشده"}\n")
            append("وزن: ${if (wText.isEmpty()) "ثبت نشده" else "$wText گرم"}\n")
            append("قطر: ${if (dText.isEmpty()) "ثبت نشده" else "$dText میلی‌متر"}\n\n")
            when {
                !isFullCoin -> append("برای این نوع سکه، محدوده غربالگری در این نسخه تعریف نشده است.")
                !measurementsAvailable -> append("برای غربالگری اندازه‌ای، وزن و قطر هر دو باید وارد شوند.")
                dimensionsMatch -> append("وزن و قطر در محدوده غربالگری اولیه قرار دارند؛ این تطبیق اندازه‌ای است و بانکی بودن یا اصالت سکه را ثابت نمی‌کند.")
                else -> append("حداقل یکی از اندازه‌ها خارج از محدوده غربالگری اولیه است. با ترازوی دقیق و کولیس دوباره اندازه‌گیری کنید.")
            }
            append("\n\n")
            append("وضعیت تصاویر: ${if (hasFront && hasBack) "هر دو طرف ثبت شده" else "تصاویر ناقص"}\n")
            append("محدودیت: مدل هوش مصنوعی آموزش‌دیده و بانک مرجع تصویری هنوز اضافه نشده؛ بنابراین تشخیص قطعی بانکی یا غیربانکی انجام نمی‌شود.")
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
}{h})؛ عکس نزدیک‌تر و باکیفیت‌تر بگیرید"
                file.length() < 25_000 -> "حجم فایل غیرعادی کم است؛ تصویر را دوباره ثبت کنید"
                else -> "کیفیت ابعادی قابل قبول (${'
        val wText = weightInput.text.toString().trim()
        val dText = diameterInput.text.toString().trim()
        val w = parseMeasurement(wText)
        val d = parseMeasurement(dText)
        val hasFront = frontFile != null
        val hasBack = backFile != null
        val selected = coinType.selectedItem.toString()
        val isFullCoin = selected == "تمام بهار آزادی - طرح امامی" ||
            selected == "تمام بهار آزادی - طرح قدیم"
        val measurementsAvailable = w != null && d != null
        val dimensionsMatch = isFullCoin && measurementsAvailable &&
            w!! in 8.10..8.17 && d!! in 21.8..22.2

        when {
            !isFullCoin || !measurementsAvailable -> {
                resultBadge.text = "نتیجه: نامشخص"
                resultBadge.setBackgroundColor(0xFF665522.toInt())
            }
            dimensionsMatch -> {
                resultBadge.text = "مشخصات اندازه‌ای منطبق ✓"
                resultBadge.setBackgroundColor(0xFF176B3A.toInt())
            }
            else -> {
                resultBadge.text = "مغایرت اندازه‌ای — مشکوک"
                resultBadge.setBackgroundColor(0xFF9D2525.toInt())
            }
        }

        report.text = buildString {
            append("گزارش ارزیابی تصویری مقدماتی — نسخه ۱.۶\n")
            append("نوع انتخابی: $selected\n")
            append("تصویر روی سکه: ${if (hasFront) "ثبت شده" else "ثبت نشده"}\n")
            append("تصویر پشت سکه: ${if (hasBack) "ثبت شده" else "ثبت نشده"}\n")
            append("وزن: ${if (wText.isEmpty()) "ثبت نشده" else "$wText گرم"}\n")
            append("قطر: ${if (dText.isEmpty()) "ثبت نشده" else "$dText میلی‌متر"}\n\n")
            when {
                !isFullCoin -> append("برای این نوع سکه، محدوده غربالگری در این نسخه تعریف نشده است.")
                !measurementsAvailable -> append("برای غربالگری اندازه‌ای، وزن و قطر هر دو باید وارد شوند.")
                dimensionsMatch -> append("وزن و قطر در محدوده غربالگری اولیه قرار دارند؛ این تطبیق اندازه‌ای است و بانکی بودن یا اصالت سکه را ثابت نمی‌کند.")
                else -> append("حداقل یکی از اندازه‌ها خارج از محدوده غربالگری اولیه است. با ترازوی دقیق و کولیس دوباره اندازه‌گیری کنید.")
            }
            append("\n\n")
            append("وضعیت تصاویر: ${if (hasFront && hasBack) "هر دو طرف ثبت شده" else "تصاویر ناقص"}\n")
            append("محدودیت: مدل هوش مصنوعی آموزش‌دیده و بانک مرجع تصویری هنوز اضافه نشده؛ بنابراین تشخیص قطعی بانکی یا غیربانکی انجام نمی‌شود.")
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
}{w}×${'
        val wText = weightInput.text.toString().trim()
        val dText = diameterInput.text.toString().trim()
        val w = parseMeasurement(wText)
        val d = parseMeasurement(dText)
        val hasFront = frontFile != null
        val hasBack = backFile != null
        val selected = coinType.selectedItem.toString()
        val isFullCoin = selected == "تمام بهار آزادی - طرح امامی" ||
            selected == "تمام بهار آزادی - طرح قدیم"
        val measurementsAvailable = w != null && d != null
        val dimensionsMatch = isFullCoin && measurementsAvailable &&
            w!! in 8.10..8.17 && d!! in 21.8..22.2

        when {
            !isFullCoin || !measurementsAvailable -> {
                resultBadge.text = "نتیجه: نامشخص"
                resultBadge.setBackgroundColor(0xFF665522.toInt())
            }
            dimensionsMatch -> {
                resultBadge.text = "مشخصات اندازه‌ای منطبق ✓"
                resultBadge.setBackgroundColor(0xFF176B3A.toInt())
            }
            else -> {
                resultBadge.text = "مغایرت اندازه‌ای — مشکوک"
                resultBadge.setBackgroundColor(0xFF9D2525.toInt())
            }
        }

        report.text = buildString {
            append("گزارش ارزیابی تصویری مقدماتی — نسخه ۱.۶\n")
            append("نوع انتخابی: $selected\n")
            append("تصویر روی سکه: ${if (hasFront) "ثبت شده" else "ثبت نشده"}\n")
            append("تصویر پشت سکه: ${if (hasBack) "ثبت شده" else "ثبت نشده"}\n")
            append("وزن: ${if (wText.isEmpty()) "ثبت نشده" else "$wText گرم"}\n")
            append("قطر: ${if (dText.isEmpty()) "ثبت نشده" else "$dText میلی‌متر"}\n\n")
            when {
                !isFullCoin -> append("برای این نوع سکه، محدوده غربالگری در این نسخه تعریف نشده است.")
                !measurementsAvailable -> append("برای غربالگری اندازه‌ای، وزن و قطر هر دو باید وارد شوند.")
                dimensionsMatch -> append("وزن و قطر در محدوده غربالگری اولیه قرار دارند؛ این تطبیق اندازه‌ای است و بانکی بودن یا اصالت سکه را ثابت نمی‌کند.")
                else -> append("حداقل یکی از اندازه‌ها خارج از محدوده غربالگری اولیه است. با ترازوی دقیق و کولیس دوباره اندازه‌گیری کنید.")
            }
            append("\n\n")
            append("وضعیت تصاویر: ${if (hasFront && hasBack) "هر دو طرف ثبت شده" else "تصاویر ناقص"}\n")
            append("محدودیت: مدل هوش مصنوعی آموزش‌دیده و بانک مرجع تصویری هنوز اضافه نشده؛ بنابراین تشخیص قطعی بانکی یا غیربانکی انجام نمی‌شود.")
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
}{h})"
            }
        } catch (_: Exception) {
            "خطا در بررسی فایل تصویر"
        }
    }
    private fun evaluate() {
        val wText = weightInput.text.toString().trim()
        val dText = diameterInput.text.toString().trim()
        val w = parseMeasurement(wText)
        val d = parseMeasurement(dText)
        val hasFront = frontFile != null
        val hasBack = backFile != null
        val selected = coinType.selectedItem.toString()
        val isFullCoin = selected == "تمام بهار آزادی - طرح امامی" ||
            selected == "تمام بهار آزادی - طرح قدیم"
        val measurementsAvailable = w != null && d != null
        val dimensionsMatch = isFullCoin && measurementsAvailable &&
            w!! in 8.10..8.17 && d!! in 21.8..22.2

        when {
            !isFullCoin || !measurementsAvailable -> {
                resultBadge.text = "نتیجه: نامشخص"
                resultBadge.setBackgroundColor(0xFF665522.toInt())
            }
            dimensionsMatch -> {
                resultBadge.text = "مشخصات اندازه‌ای منطبق ✓"
                resultBadge.setBackgroundColor(0xFF176B3A.toInt())
            }
            else -> {
                resultBadge.text = "مغایرت اندازه‌ای — مشکوک"
                resultBadge.setBackgroundColor(0xFF9D2525.toInt())
            }
        }

        report.text = buildString {
            append("گزارش ارزیابی تصویری مقدماتی — نسخه ۱.۶\n")
            append("نوع انتخابی: $selected\n")
            append("تصویر روی سکه: ${if (hasFront) "ثبت شده" else "ثبت نشده"}\n")
            append("تصویر پشت سکه: ${if (hasBack) "ثبت شده" else "ثبت نشده"}\n")
            append("وزن: ${if (wText.isEmpty()) "ثبت نشده" else "$wText گرم"}\n")
            append("قطر: ${if (dText.isEmpty()) "ثبت نشده" else "$dText میلی‌متر"}\n\n")
            when {
                !isFullCoin -> append("برای این نوع سکه، محدوده غربالگری در این نسخه تعریف نشده است.")
                !measurementsAvailable -> append("برای غربالگری اندازه‌ای، وزن و قطر هر دو باید وارد شوند.")
                dimensionsMatch -> append("وزن و قطر در محدوده غربالگری اولیه قرار دارند؛ این تطبیق اندازه‌ای است و بانکی بودن یا اصالت سکه را ثابت نمی‌کند.")
                else -> append("حداقل یکی از اندازه‌ها خارج از محدوده غربالگری اولیه است. با ترازوی دقیق و کولیس دوباره اندازه‌گیری کنید.")
            }
            append("\n\n")
            append("وضعیت تصاویر: ${if (hasFront && hasBack) "هر دو طرف ثبت شده" else "تصاویر ناقص"}\n")
            append("محدودیت: مدل هوش مصنوعی آموزش‌دیده و بانک مرجع تصویری هنوز اضافه نشده؛ بنابراین تشخیص قطعی بانکی یا غیربانکی انجام نمی‌شود.")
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
