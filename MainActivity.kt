package com.example.eightballassistant

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class MainActivity : AppCompatActivity() {
    private lateinit var imageView: ImageView
    private lateinit var status: TextView
    private var sourceBitmap: Bitmap? = null
    private var detected: List<BallCandidate> = emptyList()
    private val pickImage = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri: Uri? -> uri?.let(::loadImage) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        val loaded = OpenCVLoader.initLocal()
        status.text = if (loaded) {
            "آماده‌ام. یک تصویر واضح از میز بازی انتخاب کن."
        } else {
            "راه‌اندازی OpenCV ناموفق بود. وابستگی‌ها و نسخه SDK را بررسی کن."
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 28, 28, 20)
            setBackgroundColor(Color.rgb(13, 29, 25))
        }
        val title = TextView(this).apply {
            text = "8 Ball Assistant"
            textSize = 26f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "تحلیل تصویر میز و پیشنهاد مسیر ضربه"
            textSize = 14f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 18)
        }
        val choose = Button(this).apply {
            text = "انتخاب تصویر میز"
            setOnClickListener { pickImage.launch("image/*") }
        }
        imageView = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(25, 55, 44))
        }
        status = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(4, 14, 4, 14)
            text = "در حال آماده‌سازی..."
        }
        val analyze = Button(this).apply {
            text = "تشخیص توپ‌ها و تحلیل"
            setOnClickListener { analyzeImage() }
        }
        root.addView(title)
        root.addView(subtitle)
        root.addView(choose)
        root.addView(analyze)
        root.addView(imageView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply { topMargin = 14 })
        root.addView(status)
        setContentView(root)
    }

    private fun loadImage(uri: Uri) {
        try {
            contentResolver.openInputStream(uri).use { input ->
                val raw = BitmapFactory.decodeStream(input)
                    ?: throw IllegalArgumentException("تصویر قابل خواندن نیست.")
                val maxSide = 1600
                val scale = min(1.0, maxSide.toDouble() / max(raw.width, raw.height))
                sourceBitmap = if (scale < 1.0) {
                    Bitmap.createScaledBitmap(
                        raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true
                    )
                } else raw
            }
            imageView.setImageBitmap(sourceBitmap)
            detected = emptyList()
            status.text = "تصویر بارگذاری شد. برای شناسایی توپ‌ها دکمه تحلیل را بزن."
        } catch (e: Exception) {
            status.text = "خطا در بارگذاری تصویر: ${e.message}"
        }
    }

    private fun analyzeImage() {
        val bitmap = sourceBitmap
        if (bitmap == null) {
            status.text = "اول یک تصویر از میز انتخاب کن."
            return
        }
        try {
            val rgba = Mat()
            Utils.bitmapToMat(bitmap, rgba)
            val gray = Mat()
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.GaussianBlur(gray, gray, org.opencv.core.Size(9.0, 9.0), 2.0)

            val circles = Mat()
            val minDim = min(bitmap.width, bitmap.height).toDouble()
            val minRadius = max(7, (minDim * 0.012).toInt())
            val maxRadius = max(minRadius + 2, (minDim * 0.045).toInt())
            Imgproc.HoughCircles(
                gray, circles, Imgproc.HOUGH_GRADIENT,
                1.2, minDim * 0.045, 120.0, 27.0,
                minRadius, maxRadius
            )

            val candidates = mutableListOf<BallCandidate>()
            for (i in 0 until circles.cols()) {
                val data = circles.get(0, i) ?: continue
                if (data.size >= 3) {
                    val candidate = BallCandidate(data[0], data[1], data[2])
                    if (candidates.none {
                        hypot(it.x - candidate.x, it.y - candidate.y) < candidate.radius * 1.25
                    }) candidates.add(candidate)
                }
            }
            detected = candidates
            val overlay = bitmap.copy(Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(overlay)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(30, 220, 150)
                style = Paint.Style.STROKE
                strokeWidth = max(3f, bitmap.width / 400f)
            }
            candidates.forEachIndexed { index, ball ->
                canvas.drawCircle(ball.x.toFloat(), ball.y.toFloat(), ball.radius.toFloat(), paint)
                paint.style = Paint.Style.FILL
                paint.textSize = max(22f, bitmap.width / 35f)
                canvas.drawText("${index + 1}", ball.x.toFloat(), ball.y.toFloat(), paint)
                paint.style = Paint.Style.STROKE
            }
            imageView.setImageBitmap(overlay)
            status.text = if (candidates.isEmpty()) {
                "توپی با اطمینان کافی پیدا نشد. تصویر صاف، از بالا و با نور مناسب بگیر."
            } else {
                "تعداد ${candidates.size} دایره احتمالی شناسایی شد. این‌ها هنوز برچسب نوع توپ ندارند؛ بازتاب نور و خطوط میز ممکن است خطا ایجاد کنند."
            }
            rgba.release(); gray.release(); circles.release()
        } catch (e: Exception) {
            status.text = "تحلیل تصویر ناموفق بود: ${e.message}"
        }
    }

    private data class BallCandidate(val x: Double, val y: Double, val radius: Double)
}
