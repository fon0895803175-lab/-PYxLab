package com.pangyaxlab.compass

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

class FloatingCompassService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var overlayLayout: LinearLayout
    private lateinit var layoutParams: WindowManager.LayoutParams

    private var angleDeg = 0.0
    private var compassSizePx = 380
    private var centerOffsetX = 0f
    private var centerOffsetY = 0f
    private var isPositionLocked = false
    private var isCollapsed = false
    private var numpadOpen = false
    private var numpadBuffer = ""
    private var freshInput = true

    private var dragStartX = 0
    private var dragStartY = 0
    private var winStartX = 0
    private var winStartY = 0

    private lateinit var dragBtn: TextView
    private lateinit var lockBtn: Button
    private lateinit var bodyContainer: LinearLayout
    private lateinit var crosshairView: CrosshairView
    private lateinit var angleBtn: Button
    private lateinit var numpadPanel: LinearLayout
    private lateinit var numpadDisplay: TextView

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val typeFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            typeFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 80
        }

        overlayLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(8, 8, 8, 8)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        dragBtn = TextView(this).apply {
            text = "⠿ ลาก"
            setTextColor(Color.WHITE)
            setBackgroundColor(0xCC0F172A.toInt())
            textSize = 11f
            setPadding(12, 6, 12, 6)
            setOnTouchListener { _, motionEvent ->
                if (isPositionLocked) return@setOnTouchListener false
                when (motionEvent.action) {
                    MotionEvent.ACTION_DOWN -> {
                        dragStartX = motionEvent.rawX.roundToInt()
                        dragStartY = motionEvent.rawY.roundToInt()
                        winStartX = layoutParams.x
                        winStartY = layoutParams.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = motionEvent.rawX.roundToInt() - dragStartX
                        val dy = motionEvent.rawY.roundToInt() - dragStartY
                        layoutParams.x = (winStartX - dx).coerceAtLeast(0)
                        layoutParams.y = (winStartY + dy).coerceAtLeast(0)
                        windowManager.updateViewLayout(overlayLayout, layoutParams)
                        true
                    }
                    else -> false
                }
            }
        }

        lockBtn = makeMiniBtn("🔒 ล็อก", 0xCC475569.toInt()) {
            isPositionLocked = !isPositionLocked
            if (isPositionLocked) {
                lockBtn.text = "🔓 ปลด"
                lockBtn.setBackgroundColor(0xEECA8A04.toInt())
                lockBtn.setTextColor(0xFF0F172A.toInt())
                dragBtn.text = "📌 ล็อก"
                dragBtn.setTextColor(0xFFFACC15.toInt())
            } else {
                lockBtn.text = "🔒 ล็อก"
                lockBtn.setBackgroundColor(0xCC475569.toInt())
                lockBtn.setTextColor(Color.WHITE)
                dragBtn.text = "⠿ ลาก"
                dragBtn.setTextColor(Color.WHITE)
            }
        }

        val btnMinus = makeMiniBtn("-", 0xCC334155.toInt()) { resizeCompass(-12) }
        val btnPlus = makeMiniBtn("+", 0xCC334155.toInt()) { resizeCompass(12) }

        val btnCollapse = makeMiniBtn("ย่อ", 0xCC2563EB.toInt()) {
            isCollapsed = !isCollapsed
            bodyContainer.visibility = if (isCollapsed) View.GONE else View.VISIBLE
            (it as Button).text = if (isCollapsed) "ขยาย" else "ย่อ"
        }

        val btnClose = makeMiniBtn("✕", 0xCCDC2626.toInt()) {
            stopSelf()
        }

        topBar.addView(dragBtn)
        topBar.addView(lockBtn)
        topBar.addView(btnMinus)
        topBar.addView(btnPlus)
        topBar.addView(btnCollapse)
        topBar.addView(btnClose)
        overlayLayout.addView(topBar)

        bodyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        crosshairView = CrosshairView(this).apply {
            layoutParams = LinearLayout.LayoutParams(compassSizePx, compassSizePx)
            setOnTouchListener { _, motionEvent ->
                val maxW = crosshairView.width.toFloat().coerceAtLeast(1f)
                val maxH = crosshairView.height.toFloat().coerceAtLeast(1f)
                val clampedX = motionEvent.x.coerceIn(0f, maxW)
                val clampedY = motionEvent.y.coerceIn(0f, maxH)
                when (motionEvent.action) {
                    MotionEvent.ACTION_DOWN,
                    MotionEvent.ACTION_MOVE,
                    MotionEvent.ACTION_UP -> {
                        updateAngleFromPoint(clampedX, clampedY)
                        true
                    }
                    else -> false
                }
            }
        }
        bodyContainer.addView(crosshairView)

        val nudgeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 2)
        }
        val nudges = listOf(
            Triple("←", -2f, 0f),
            Triple("↑", 0f, -2f),
            Triple("↓", 0f, 2f),
            Triple("→", 2f, 0f)
        )
        for ((lbl, ox, oy) in nudges) {
            nudgeRow.addView(makeStepBtn(lbl) {
                centerOffsetX += ox
                centerOffsetY += oy
                crosshairView.invalidate()
            })
        }
        bodyContainer.addView(nudgeRow)

        angleBtn = Button(this).apply {
            text = "0.00° ✎"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(24, 6, 24, 6)
            background = GradientDrawable().apply {
                setColor(0xDD0F172A.toInt())
                setStroke(2, 0xFF38BDF8.toInt())
                cornerRadius = 8f
            }
            setOnClickListener { toggleNumpad() }
        }
        bodyContainer.addView(angleBtn)

        numpadPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(8, 8, 8, 8)
            setBackgroundColor(0xEE0F172A.toInt())
        }
        numpadDisplay = TextView(this).apply {
            text = ""
            setTextColor(0xFFFACC15.toInt())
            setBackgroundColor(0xFF1E293B.toInt())
            textSize = 14f
            gravity = Gravity.END
            setPadding(12, 6, 12, 6)
        }
        numpadPanel.addView(numpadDisplay)

        val grid = GridLayout(this).apply {
            columnCount = 3
        }
        val keys = listOf(
            "7", "8", "9",
            "4", "5", "6",
            "1", "2", "3",
            ".", "0", "⌫",
            "ล้าง", "ยกเลิก", "ตกลง"
        )
        for (k in keys) {
            val bg = when (k) {
                "ตกลง" -> 0xFF16A34A.toInt()
                "ยกเลิก" -> 0xFFB91C1C.toInt()
                "ล้าง", "⌫" -> 0xFF475569.toInt()
                else -> 0xFF1E293B.toInt()
            }
            val kb = Button(this).apply {
                text = k
                setTextColor(Color.WHITE)
                textSize = 11f
                setBackgroundColor(bg)
                setPadding(12, 6, 12, 6)
                setOnClickListener { handleNumpad(k) }
            }
            grid.addView(kb)
        }
        numpadPanel.addView(grid)
        bodyContainer.addView(numpadPanel)

        val flipBtn = makeStepBtn("⇄ 180°") {
            setAngle(angleDeg + 180.0)
        }
        bodyContainer.addView(flipBtn)

        val stepRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 2)
        }
        for (s in listOf(-1.0, -0.5, -0.1, 0.1)) {
            val lbl = if (s > 0) "+$s°" else "$s°"
            stepRow1.addView(makeStepBtn(lbl) { setAngle(angleDeg + s) })
        }
        bodyContainer.addView(stepRow1)

        val stepRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        for (s in listOf(0.5, 1.0)) {
            stepRow2.addView(makeStepBtn("+$s°") { setAngle(angleDeg + s) })
        }
        bodyContainer.addView(stepRow2)

        overlayLayout.addView(bodyContainer)
        windowManager.addView(overlayLayout, layoutParams)
    }

    private fun toggleNumpad() {
        numpadOpen = !numpadOpen
        if (numpadOpen) {
            numpadBuffer = ""
            freshInput = true
            numpadDisplay.text = ""
            numpadPanel.visibility = View.VISIBLE
        } else {
            numpadPanel.visibility = View.GONE
        }
    }

    private fun handleNumpad(key: String) {
        when (key) {
            "ยกเลิก" -> {
                numpadBuffer = ""
                freshInput = true
                numpadOpen = false
                numpadPanel.visibility = View.GONE
            }
            "ตกลง" -> {
                if (numpadBuffer.isNotEmpty() && numpadBuffer != ".") {
                    numpadBuffer.toDoubleOrNull()?.let { setAngle(it) }
                }
                numpadBuffer = ""
                freshInput = true
                numpadOpen = false
                numpadPanel.visibility = View.GONE
            }
            "ล้าง" -> {
                numpadBuffer = ""
                freshInput = true
                numpadDisplay.text = ""
            }
            "⌫" -> {
                if (numpadBuffer.isNotEmpty()) {
                    numpadBuffer = numpadBuffer.dropLast(1)
                    numpadDisplay.text = numpadBuffer
                }
            }
            "." -> {
                if (freshInput || numpadBuffer.isEmpty()) {
                    numpadBuffer = "0."
                    freshInput = false
                } else if (!numpadBuffer.contains(".")) {
                    numpadBuffer += "."
                }
                numpadDisplay.text = numpadBuffer
            }
            else -> {
                if (freshInput) {
                    numpadBuffer = key
                    freshInput = false
                } else if (numpadBuffer.length < 7) {
                    numpadBuffer += key
                }
                numpadDisplay.text = numpadBuffer
            }
        }
    }

    private fun setAngle(rawDeg: Double) {
        angleDeg = ((rawDeg % 360.0) + 360.0) % 360.0
        angleBtn.text = String.format("%.2f° ✎", angleDeg)
        crosshairView.invalidate()
    }

    private fun updateAngleFromPoint(x: Float, y: Float) {
        val (cx, cy, _) = crosshairView.geometry()
        val dx = x - cx
        val dy = y - cy
        if (abs(dx) < 1e-4f && abs(dy) < 1e-4f) return
        val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) + 90.0
        setAngle(deg)
    }

    private fun resizeCompass(deltaPx: Int) {
        compassSizePx = (compassSizePx + deltaPx).coerceIn(180, 760)
        crosshairView.layoutParams = LinearLayout.LayoutParams(compassSizePx, compassSizePx)
        crosshairView.requestLayout()
        crosshairView.invalidate()
    }

    private fun makeMiniBtn(text: String, bgColor: Int, onClick: (View) -> Unit): Button {
        return Button(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 10f
            setBackgroundColor(bgColor)
            setPadding(10, 4, 10, 4)
            setOnClickListener(onClick)
        }
    }

    private fun makeStepBtn(text: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 10f
            setBackgroundColor(0xCC1E293B.toInt())
            setPadding(12, 4, 12, 4)
            setOnClickListener { onClick() }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::overlayLayout.isInitialized) {
            try {
                windowManager.removeView(overlayLayout)
            } catch (_: Exception) {
            }
        }
    }

    private inner class CrosshairView(context: Context) : View(context) {
        private val redCrossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFEF4444.toInt()
            strokeWidth = 2.5f
        }
        private val centerDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val centerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFEF4444.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        private val yellowNeedlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFACC15.toInt()
            strokeWidth = 0.5f
        }

        fun geometry(): Triple<Float, Float, Float> {
            val w = width.toFloat().coerceAtLeast(10f)
            val h = height.toFloat().coerceAtLeast(10f)
            val cx = (w / 2f) + centerOffsetX
            val cy = (h / 2f) + centerOffsetY
            val maxR = min(min(cx, cy), min(w - cx, h - cy)) - 8f
            val r = maxR.coerceAtLeast(20f)
            return Triple(cx, cy, r)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val (cx, cy, r) = geometry()

            canvas.drawLine(cx - r, cy, cx + r, cy, redCrossPaint)
            canvas.drawLine(cx, cy - r, cx, cy + r, redCrossPaint)

            canvas.drawCircle(cx, cy, 4f, centerDotPaint)
            canvas.drawCircle(cx, cy, 4f, centerBorderPaint)

            val rad = Math.toRadians(angleDeg - 90.0)
            val endX = cx + (cos(rad) * r).toFloat()
            val endY = cy + (sin(rad) * r).toFloat()
            canvas.drawLine(cx, cy, endX, endY, yellowNeedlePaint)
        }
    }
}
