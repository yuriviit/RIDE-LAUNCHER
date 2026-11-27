package dev.ride.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

object CarPlayTheme {
    const val BG_TOP = 0xFF1E1B26.toInt()
    const val BG_MID = 0xFF141822.toInt()
    const val BG_BOTTOM = 0xFF0C0F16.toInt()

    const val DOCK_BG = 0xCC16181F.toInt()
    const val DOCK_FLOAT_BG = 0xD916181F.toInt()
    const val DOCK_BORDER = 0x26FFFFFF

    const val CARD_BG = 0xC81C1F28.toInt()
    const val CARD_BORDER = 0x22FFFFFF
    const val PILL_BG = 0xFF2A2E3A.toInt()
    const val ICON_BACKDROP = 0xFF252934.toInt()

    const val ACCENT_GREEN = 0xFF34C759.toInt()
    const val ACCENT_AMBER = 0xFFFF9F0A.toInt()
    const val ACCENT_BLUE = 0xFF0A84FF.toInt()
    const val ACCENT_RED = 0xFFFF453A.toInt()
    const val TEXT_PRIMARY = 0xFFFFFFFF.toInt()
    const val TEXT_SECONDARY = 0xB3FFFFFF.toInt()

    fun dp(context: Context, value: Number): Int =
        (value.toFloat() * context.resources.displayMetrics.density).roundToInt()

    fun dpF(context: Context, value: Number): Float =
        value.toFloat() * context.resources.displayMetrics.density

    fun glassCardDrawable(
        context: Context,
        cornerDp: Float = 22f,
        bgColor: Int = CARD_BG,
        borderColor: Int = CARD_BORDER
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(bgColor)
        cornerRadius = dpF(context, cornerDp)
        setStroke(dp(context, 1).coerceAtLeast(1), borderColor)
    }

    fun pillDrawable(
        context: Context,
        bgColor: Int = PILL_BG,
        cornerDp: Float = 16f,
        borderColor: Int = 0x1FFFFFFF
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(bgColor)
        cornerRadius = dpF(context, cornerDp)
        if (borderColor != 0) setStroke(1, borderColor)
    }

    fun createSquircleIcon(context: Context, source: Drawable, sizePx: Int): Bitmap {
        val safeSize = sizePx.coerceAtLeast(16)
        val temp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val tempCanvas = Canvas(temp)
        val clone = source.constantState?.newDrawable(context.resources)?.mutate() ?: source

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && clone is AdaptiveIconDrawable) {
            val pad = (safeSize * 0.18f).roundToInt()
            val left = -pad
            val top = -pad
            val right = safeSize + pad
            val bottom = safeSize + pad
            tempCanvas.drawColor(ICON_BACKDROP)
            clone.background?.let { bg ->
                bg.setBounds(left, top, right, bottom)
                bg.draw(tempCanvas)
            }
            clone.foreground?.let { fg ->
                fg.setBounds(left, top, right, bottom)
                fg.draw(tempCanvas)
            }
        } else {
            tempCanvas.drawColor(ICON_BACKDROP)
            val inset = (safeSize * 0.08f).roundToInt()
            clone.setBounds(inset, inset, safeSize - inset, safeSize - inset)
            clone.draw(tempCanvas)
        }

        val out = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val outCanvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFilterBitmap = true
            shader = BitmapShader(temp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        val radius = safeSize * 0.225f
        outCanvas.drawRoundRect(RectF(0f, 0f, safeSize.toFloat(), safeSize.toFloat()), radius, radius, paint)
        temp.recycle()
        return out
    }
}

class CarPlayWallpaperDrawable : Drawable() {
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowRightPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val w = bounds.width().coerceAtLeast(1).toFloat()
        val h = bounds.height().coerceAtLeast(1).toFloat()
        basePaint.shader = LinearGradient(
            0f, 0f, w * 0.35f, h,
            intArrayOf(CarPlayTheme.BG_TOP, CarPlayTheme.BG_MID, CarPlayTheme.BG_BOTTOM),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        glowLeftPaint.shader = RadialGradient(
            w * 0.18f, h * 0.18f, (w.coerceAtLeast(h)) * 0.58f,
            intArrayOf(0x3644385E, 0x00141822),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        glowRightPaint.shader = RadialGradient(
            w * 0.85f, h * 0.82f, (w.coerceAtLeast(h)) * 0.62f,
            intArrayOf(0x301B3B6F, 0x000C0F16),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        val r = RectF(bounds)
        canvas.drawRect(r, basePaint)
        canvas.drawRect(r, glowLeftPaint)
        canvas.drawRect(r, glowRightPaint)
    }

    override fun setAlpha(alpha: Int) {
        basePaint.alpha = alpha
        glowLeftPaint.alpha = alpha
        glowRightPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        basePaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

/** Ícone inferior-esquerdo idêntico ao botão de alternância Grade/Dashboard do CarPlay. */
class CarPlayToggleIconView(context: Context) : View(context) {
    var showingDashboard: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CarPlayTheme.TEXT_PRIMARY
        style = Paint.Style.FILL
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = width.coerceAtMost(height) * 0.2f
        val left = pad
        val top = pad
        val right = width - pad
        val bottom = height - pad
        val w = (right - left).coerceAtLeast(1f)
        val h = (bottom - top).coerceAtLeast(1f)

        if (showingDashboard) {
            val cols = 4
            val rows = 2
            val gapX = w * 0.10f
            val gapY = h * 0.16f
            val cellW = (w - gapX * (cols - 1)) / cols
            val cellH = (h - gapY * (rows - 1)) / rows
            val cellSize = cellW.coerceAtMost(cellH)
            val totalW = cellSize * cols + gapX * (cols - 1)
            val totalH = cellSize * rows + gapY * (rows - 1)
            val startX = left + (w - totalW) / 2f
            val startY = top + (h - totalH) / 2f
            val r = cellSize * 0.28f
            for (row in 0 until rows) {
                for (col in 0 until cols) {
                    val x = startX + col * (cellSize + gapX)
                    val y = startY + row * (cellSize + gapY)
                    rect.set(x, y, x + cellSize, y + cellSize)
                    canvas.drawRoundRect(rect, r, r, paint)
                }
            }
        } else {
            val gap = w * 0.12f
            val leftColW = (w - gap) * 0.46f
            val rightColX = left + leftColW + gap
            val smallH = (h - gap) / 2f
            val r = w * 0.14f

            rect.set(left, top, left + leftColW, bottom)
            canvas.drawRoundRect(rect, r, r, paint)

            rect.set(rightColX, top, right, top + smallH)
            canvas.drawRoundRect(rect, r, r, paint)

            rect.set(rightColX, top + smallH + gap, right, bottom)
            canvas.drawRoundRect(rect, r, r, paint)
        }
    }
}

class CarPlayStatusClusterView(context: Context) : LinearLayout(context) {
    private val clockView: TextView
    private val signalView: SignalBarsView
    private val netLabelView: TextView
    private val batteryView: BatteryPillView
    private val batteryTextView: TextView

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(
            CarPlayTheme.dp(context, 4),
            CarPlayTheme.dp(context, 4),
            CarPlayTheme.dp(context, 4),
            CarPlayTheme.dp(context, 2)
        )

        clockView = TextView(context).apply {
            setTextColor(CarPlayTheme.TEXT_PRIMARY)
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            text = "--:--"
        }
        addView(clockView)

        val netRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, CarPlayTheme.dp(context, 2), 0, 0)
        }
        signalView = SignalBarsView(context)
        netLabelView = TextView(context).apply {
            setTextColor(CarPlayTheme.TEXT_PRIMARY)
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(CarPlayTheme.dp(context, 3), 0, 0, 0)
            text = "--"
        }
        netRow.addView(signalView, LayoutParams(CarPlayTheme.dp(context, 16), CarPlayTheme.dp(context, 10)))
        netRow.addView(netLabelView)
        addView(netRow)

        val batRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, CarPlayTheme.dp(context, 4), 0, 0)
        }
        batteryView = BatteryPillView(context)
        batteryTextView = TextView(context).apply {
            setTextColor(CarPlayTheme.TEXT_SECONDARY)
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(CarPlayTheme.dp(context, 3), 0, 0, 0)
            text = "--%"
        }
        batRow.addView(batteryView, LayoutParams(CarPlayTheme.dp(context, 18), CarPlayTheme.dp(context, 9)))
        batRow.addView(batteryTextView)
        addView(batRow)
    }

    fun updateStatus(clockText: String, bars: Int, netLabel: String, batteryPct: Int, charging: Boolean) {
        clockView.text = clockText
        signalView.bars = bars
        netLabelView.text = netLabel
        batteryView.level = batteryPct
        batteryView.charging = charging
        batteryTextView.text = if (charging) "⚡$batteryPct%" else "$batteryPct%"
    }

    private class SignalBarsView(context: Context) : View(context) {
        var bars: Int = 0
            set(value) {
                field = value.coerceIn(0, 4)
                invalidate()
            }
        private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CarPlayTheme.TEXT_PRIMARY }
        private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x45FFFFFF }
        private val barRect = RectF()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val count = 4
            val gap = width * 0.1f
            val barW = (width - gap * (count - 1)) / count
            for (i in 0 until count) {
                val frac = 0.34f + i * 0.22f
                val barH = height * frac
                val x = i * (barW + gap)
                val y = height - barH
                barRect.set(x, y, x + barW, height.toFloat())
                canvas.drawRoundRect(barRect, barW * 0.35f, barW * 0.35f, if (i < bars) activePaint else dimPaint)
            }
        }
    }

    private class BatteryPillView(context: Context) : View(context) {
        var level: Int = 100
            set(value) {
                field = value.coerceIn(0, 100)
                invalidate()
            }
        var charging: Boolean = false
            set(value) {
                field = value
                invalidate()
            }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xAAFFFFFF.toInt()
            style = Paint.Style.STROKE
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val body = RectF()
        private val fill = RectF()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val stroke = CarPlayTheme.dpF(context, 1).coerceAtLeast(1f)
            borderPaint.strokeWidth = stroke
            val capW = CarPlayTheme.dpF(context, 2)
            val w = width - capW - stroke
            body.set(stroke / 2f, stroke / 2f, w, height - stroke / 2f)
            val r = height * 0.28f
            canvas.drawRoundRect(body, r, r, borderPaint)

            fillPaint.color = when {
                charging || level >= 35 -> CarPlayTheme.ACCENT_GREEN
                level >= 15 -> CarPlayTheme.ACCENT_AMBER
                else -> CarPlayTheme.ACCENT_RED
            }
            val innerPad = stroke * 1.4f
            val availW = (body.width() - innerPad * 2).coerceAtLeast(0f)
            val fillW = availW * (level / 100f)
            if (fillW > 0f) {
                fill.set(body.left + innerPad, body.top + innerPad, body.left + innerPad + fillW, body.bottom - innerPad)
                canvas.drawRoundRect(fill, r * 0.5f, r * 0.5f, fillPaint)
            }

            fillPaint.color = 0xAAFFFFFF.toInt()
            canvas.drawRect(w + stroke * 0.4f, height * 0.3f, width.toFloat(), height * 0.7f, fillPaint)
        }
    }
}

/** Ícone vermelho estilizado de desligar (⏻) para encerrar o modo CarPlay completamente. */
class PowerIconView(context: Context) : View(context) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CarPlayTheme.ACCENT_RED
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33FFFFFF
        style = Paint.Style.STROKE
    }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CarPlayTheme.TEXT_PRIMARY
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val bgRect = RectF()
    private val arcRect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val minDim = w.coerceAtMost(h)
        val corner = minDim * 0.28f

        bgRect.set(0.5f, 0.5f, w - 0.5f, h - 0.5f)
        canvas.drawRoundRect(bgRect, corner, corner, bgPaint)
        borderPaint.strokeWidth = CarPlayTheme.dpF(context, 1).coerceAtLeast(1f)
        canvas.drawRoundRect(bgRect, corner, corner, borderPaint)

        val cx = w / 2f
        val cy = h / 2f + minDim * 0.03f
        val r = minDim * 0.24f
        glyphPaint.strokeWidth = (minDim * 0.085f).coerceAtLeast(2.5f)

        arcRect.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(arcRect, -50f, 280f, false, glyphPaint)
        canvas.drawLine(cx, cy - r * 1.15f, cx, cy - r * 0.1f, glyphPaint)
    }
}
