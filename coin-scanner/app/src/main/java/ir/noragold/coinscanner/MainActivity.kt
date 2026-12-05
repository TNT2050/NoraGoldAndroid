package ir.noragold.coinscanner

import android.Manifest
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Environment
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
import java.net.HttpURLConnection
import java.net.URL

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
    private var pendingDownloadId: Long = -1L
    private val updateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) == pendingDownloadId) installDownloadedUpdate()
        }
    }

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
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(updateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(updateReceiver, filter)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    override fun onDestroy() {
        try { unregisterReceiver(updateReceiver) } catch (_: Exception) { }
        super.onDestroy()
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
        page.addView(label("COIN SCANNER • نسخه ${BuildConfig.VERSION_NAME}", 15, 0xFFFFFFFF.toInt(), true))
        page.addView(label("تحلیل هوشمند تصویر + بررسی وزن و قطر", 13, 0xFFBDBDBD.toInt()))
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
        page.addView(actionButton("حذف تصویر روی سکه") { removePhoto(true) })
        page.addView(actionButton("عکس‌برداری از پشت سکه") { takePhoto(false) })
        page.addView(actionButton("انتخاب تصویر پشت سکه از گالری") { backPicker.launch("image/*") })
        page.addView(actionButton("حذف تصویر پشت سکه") { removePhoto(false) })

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
        page.addView(label("عکس‌ها برای تحلیل ظاهری به سرور هوش مصنوعی ارسال می‌شوند. نتیجه فقط غربالگری اولیه است و اصالت سکه را تأیید نمی‌کند.", 12, 0xFFFFCC80.toInt()))
        page.addView(space(18))
        page.addView(label("گالری طلای نورا", 18, 0xFFC69A35.toInt(), true))
        page.addView(label("شیراز، بازار زرگرها، پاساژ الماس، طبقه منفی ۱، پلاک ۳", 13, 0xFFE0D6C3.toInt()))
        page.addView(label("@noragold_gallery97", 13, 0xFFE0D6C3.toInt()))
        page.addView(actionButton("صفحه اینستاگرام نورا گلد") { openExternal("https://www.instagram.com/noragold_gallery97/") })
        page.addView(space(10))
        page.addView(actionButton("بررسی به‌روزرسانی داخل برنامه") { checkForUpdate() })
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
            " | پشت سکه: " + (if (backFile != null) "ثبت شد ✓" else "اختیاری / ثبت نشده")
        showPhoto(frontFile, frontPreview)
        showPhoto(backFile, backPreview)
    }

    private fun removePhoto(front: Boolean) {
        val old = if (front) frontFile else backFile
        if (front) frontFile = null else backFile = null
        try { old?.delete() } catch (_: Exception) { }
        updatePhotoStatus()
        if (front) {
            resultBadge.text = "تصویر روی سکه حذف شد"
            resultBadge.setBackgroundColor(0xFF665522.toInt())
        }
        Toast.makeText(this, if (front) "تصویر روی سکه حذف شد" else "تصویر پشت سکه حذف شد", Toast.LENGTH_SHORT).show()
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
        val expectedWeight = expectedReferenceWeight(selectedType)
        val frontPresent = frontFile != null
        val backPresent = backFile != null

        if (!frontPresent) {
            resultBadge.text = "تصویر روی سکه لازم است"
            resultBadge.setBackgroundColor(0xFFB42318.toInt())
            report.text = "برای شروع بررسی، فقط عکس واضح روی سکه را انتخاب یا ثبت کن. عکس پشت، وزن و قطر اجباری نیستند."
            return
        }
        resultBadge.text = "در حال تحلیل عکس؛ برنامه قفل نمی‌شود..."
        resultBadge.setBackgroundColor(0xFF665522.toInt())
        val frontSnapshot = frontFile!!
        val backSnapshot = backFile
        Thread {
            val frontVision = CoinVisionAnalyzer.analyze(frontSnapshot)
            val backVision = backSnapshot?.let { CoinVisionAnalyzer.analyze(it) }
            val frontQuality = imageQuality(frontSnapshot)
            val backQuality = imageQuality(backSnapshot)
            val measurementReport = referenceMeasurementAssessment(weight, diameter)
            val fullReport = buildString {
                append("گزارش ارزیابی مقدماتی — نسخه " + BuildConfig.VERSION_NAME + "\n")
                append("نوع انتخابی: " + selectedType + "\n")
                append("تصویر روی سکه: ثبت شده\n")
                append("کیفیت تصویر روی سکه: " + frontQuality + "\n")
                append("تحلیل تصویری روی سکه: " + frontVision.message + "\n")
                if (frontVision.visualDetails.isNotBlank()) append(frontVision.visualDetails + "\n")
                if (frontVision.detected) append("قطر ظاهری روی سکه: " + String.format(Locale.US, "%.1f", frontVision.diameterPixels) + " پیکسل؛ بدون مقیاس فیزیکی به میلی‌متر تبدیل نمی‌شود.\n")
                append("تصویر پشت سکه: " + (if (backSnapshot != null) "ثبت شده" else "اختیاری / ثبت نشده") + "\n")
                append("کیفیت تصویر پشت سکه: " + backQuality + "\n")
                if (backVision != null) {
                    append("تحلیل تصویری پشت سکه: " + backVision.message + "\n")
                    if (backVision.visualDetails.isNotBlank()) append(backVision.visualDetails + "\n")
                    if (backVision.detected) append("قطر ظاهری پشت سکه: " + String.format(Locale.US, "%.1f", backVision.diameterPixels) + " پیکسل؛ بدون مقیاس فیزیکی به میلی‌متر تبدیل نمی‌شود.\n")
                }
                append("وزن واردشده: " + (weight?.let { it.toString() + " گرم" } ?: "ثبت نشده") + "\n")
                append("قطر واردشده: " + (diameter?.let { it.toString() + " میلی‌متر" } ?: "ثبت نشده") + "\n\n")
                append(measurementReport)
                append("\n\nبررسی محلی وزن و قطر فقط برای پیشنهاد نوع سکه است. نتیجه هوش مصنوعی نیز ارزیابی ظاهری عکس است و جای بررسی حضوری، سنجش عیار یا گواهی اصالت را نمی‌گیرد.")
            }
            val aiReport = if (BuildConfig.COIN_API_BASE_URL.isNotBlank()) {
                try {
                    ClaudeCoinApi.analyze(
                        BuildConfig.COIN_API_BASE_URL,
                        frontSnapshot,
                        backSnapshot,
                        selectedType,
                        expectedWeight,
                        weight
                    )
                } catch (error: Exception) {
                    "تحلیل هوش مصنوعی انجام نشد: " + (error.message ?: "خطای ارتباط با سرور")
                }
            } else {
                "موتور هوش مصنوعی هنوز به سرور متصل نشده است. نشانی API باید در تنظیمات ساخت برنامه ثبت شود."
            }
            val finalReport = fullReport + "\n\n" + aiReport
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val aiSucceeded = aiReport.startsWith("نتیجه تحلیل هوش مصنوعی")
                resultBadge.text = when {
                    aiSucceeded -> "تحلیل هوش مصنوعی تکمیل شد"
                    frontVision.detected && (backSnapshot == null || backVision?.detected == true) -> "تحلیل محلی انجام شد؛ AI در دسترس نیست"
                    else -> "بررسی تصویر ناقص است؛ عکس را واضح‌تر بگیرید"
                }
                resultBadge.setBackgroundColor(if (aiSucceeded) 0xFF315B43.toInt() else 0xFF8A4B20.toInt())
                report.text = finalReport
            }
        }.start()
    }


    private fun expectedReferenceWeight(type: String): Double? = when (type) {
        "تمام بهار آزادی - طرح امامی", "تمام بهار آزادی - طرح قدیم" -> 8.13598
        "نیم سکه" -> 4.068
        "ربع سکه" -> 2.0339
        else -> null
    }

    private fun referenceMeasurementAssessment(weight: Double?, diameter: Double?): String {
        if (weight == null && diameter == null) {
            return "برای پیشنهاد نوع سکه، وزن یا قطر را وارد کنید. تشخیص نوع از روی عکس در گزارش هوش مصنوعی جداگانه نمایش داده می‌شود."
        }
        return try {
            val json = assets.open("coin_reference_catalog.json").bufferedReader().use { org.json.JSONObject(it.readText()) }
            val refs = json.getJSONArray("references")
            val tolerance = json.getJSONObject("measurement_tolerances")
            val weightTolerance = tolerance.getDouble("weight_g")
            val diameterTolerance = tolerance.getDouble("diameter_mm")
            val matches = mutableListOf<String>()
            for (i in 0 until refs.length()) {
                val item = refs.getJSONObject(i)
                val weightMatches = weight == null || kotlin.math.abs(weight - item.getDouble("weight_g")) <= weightTolerance
                val diameterMatches = diameter == null || kotlin.math.abs(diameter - item.getDouble("diameter_mm")) <= diameterTolerance
                if (weightMatches && diameterMatches) {
                    val candidate = item.getString("denomination") + " (" + item.getString("years") + ")"
                    if (!matches.contains(candidate)) matches.add(candidate)
                }
            }
            if (matches.isNotEmpty()) {
                val basis = if (weight != null && diameter != null) "وزن و قطر" else if (weight != null) "وزن" else "قطر"
                val extra = if (weight != null && diameter == null) "\nبرای دقیق‌تر شدن نتیجه، قطر را هم اندازه بگیرید." else ""
                "تشخیص اولیه نوع سکه بر اساس " + basis + ": " + matches.joinToString("، ") +
                    extra + "\nاین نتیجه تطبیق مشخصات فیزیکی است؛ طرح امامی/قدیم، اصالت و بانکی یا غیربانکی بودن را تأیید نمی‌کند."
            } else {
                "با اندازه‌های واردشده تطبیق مرجع پیدا نشد. این نتیجه به معنی تقلبی یا غیربانکی بودن نیست؛ اندازه‌گیری را دوباره بررسی کنید."
            }
        } catch (_: Exception) {
            "خواندن بانک مرجع با خطا روبه‌رو شد؛ پیشنهاد اندازه‌ای در دسترس نیست."
        }
    }

    private fun checkForUpdate() {
        Toast.makeText(this, "در حال بررسی نسخه جدید...", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                var latestVersion: String? = null
                var apkUrl: String? = null
                var apiError = "نامشخص"

                // Primary source: GitHub Releases API
                try {
                    val connection = (URL("https://api.github.com/repos/TNT2050/NoraGoldAndroid/releases/latest").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 10000
                        readTimeout = 10000
                        setRequestProperty("Accept", "application/vnd.github+json")
                        setRequestProperty("User-Agent", "NoraGoldCoinScanner")
                    }
                    try {
                        val code = connection.responseCode
                        if (code !in 200..299) throw java.io.IOException("HTTP " + code)
                        val release = org.json.JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                        latestVersion = Regex("coin-scanner-v([0-9]+\\.[0-9]+)")
                            .find(release.optString("tag_name", ""))?.groupValues?.get(1)
                        val assets = release.optJSONArray("assets")
                        if (assets != null) for (i in 0 until assets.length()) {
                            val asset = assets.getJSONObject(i)
                            if (asset.optString("name").endsWith(".apk", true)) {
                                apkUrl = asset.optString("browser_download_url")
                                break
                            }
                        }
                    } finally { connection.disconnect() }
                } catch (e: Exception) {
                    apiError = e.javaClass.simpleName + ": " + (e.message ?: "خطای شبکه")
                }

                // Fallback source: lightweight manifest on raw.githubusercontent.com
                if (latestVersion.isNullOrBlank() || apkUrl.isNullOrBlank()) {
                    val fallback = (URL("https://raw.githubusercontent.com/TNT2050/NoraGoldAndroid/coin-scanner-v1/update.json").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 10000
                        readTimeout = 10000
                        setRequestProperty("User-Agent", "NoraGoldCoinScanner")
                        setRequestProperty("Cache-Control", "no-cache")
                    }
                    try {
                        val code = fallback.responseCode
                        if (code !in 200..299) throw java.io.IOException("HTTP " + code)
                        val manifest = org.json.JSONObject(fallback.inputStream.bufferedReader().use { it.readText() })
                        latestVersion = manifest.optString("version", "")
                        apkUrl = manifest.optString("apk_url", "")
                    } finally { fallback.disconnect() }
                }

                val version = latestVersion
                val downloadUrl = apkUrl
                runOnUiThread {
                    if (!version.isNullOrBlank() && !downloadUrl.isNullOrBlank() &&
                        android.util.Patterns.WEB_URL.matcher(downloadUrl).matches() &&
                        compareVersions(version, BuildConfig.VERSION_NAME) > 0) {
                        androidx.appcompat.app.AlertDialog.Builder(this)
                            .setTitle("نسخه جدید نورا گلد")
                            .setMessage("نسخه " + version + " آماده دانلود است. نسخه فعلی: " + BuildConfig.VERSION_NAME)
                            .setNegativeButton("بعداً", null)
                            .setPositiveButton("دانلود و نصب") { _, _ -> downloadUpdate(downloadUrl) }
                            .show()
                    } else if (!version.isNullOrBlank() && compareVersions(version, BuildConfig.VERSION_NAME) <= 0) {
                        Toast.makeText(this, "برنامه به‌روز است؛ نسخه فعلی " + BuildConfig.VERSION_NAME, Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(this, "اطلاعات نسخه معتبر دریافت نشد.", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                val detail = e.javaClass.simpleName + ": " + (e.message ?: "خطای نامشخص")
                runOnUiThread {
                    Toast.makeText(this, "دسترسی به سرور به‌روزرسانی برقرار نشد (" + detail + ").", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun compareVersions(a: String, b: String): Int {
        val aa = a.split(".").map { it.toIntOrNull() ?: 0 }
        val bb = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(aa.size, bb.size)) {
            val x = aa.getOrElse(i) { 0 }
            val y = bb.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    private fun downloadUpdate(url: String) {
        try {
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle("به‌روزرسانی NORA GOLD COIN SCANNER")
                .setDescription("دانلود نسخه جدید داخل برنامه")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "NoraGoldCoinScanner-update.apk")
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            pendingDownloadId = manager.enqueue(request)
            Toast.makeText(this, "دانلود آغاز شد؛ پس از پایان، نصب باز می‌شود.", Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            Toast.makeText(this, "شروع دانلود ممکن نشد.", Toast.LENGTH_LONG).show()
        }
    }

    private fun installDownloadedUpdate() {
        try {
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val apkUri = manager.getUriForDownloadedFile(pendingDownloadId)
            if (apkUri == null) {
                Toast.makeText(this, "دانلود کامل نشد.", Toast.LENGTH_LONG).show()
                return
            }
            if (android.os.Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("اجازه نصب به‌روزرسانی")
                    .setMessage("برای نصب نسخه جدید، اجازه نصب برنامه از این منبع را فعال کن.")
                    .setPositiveButton("تنظیمات") { _, _ ->
                        val settings = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + packageName))
                        startActivity(settings)
                    }
                    .setNegativeButton("انصراف", null)
                    .show()
                return
            }
            val install = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(install)
        } catch (_: Exception) {
            Toast.makeText(this, "باز کردن نصب‌کننده اندروید ممکن نشد.", Toast.LENGTH_LONG).show()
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