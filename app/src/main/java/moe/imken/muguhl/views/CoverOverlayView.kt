package moe.imken.muguhl.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import kotlin.math.min

class CoverOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var coverColor: Int = Color.argb(230, 18, 18, 18)
        set(value) {
            if (field != value) {
                field = value
                fillPaint.color = value
                updateGuideColors()
                invalidate()
            }
        }

    var posLocked: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var sizeLocked: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val density = resources.displayMetrics.density

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = coverColor
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dpToPx(1.5f)
    }

    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dpToPx(2.2f)
        strokeCap = Paint.Cap.ROUND
    }

    init {
        updateGuideColors()
    }

    private fun dpToPx(dp: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, resources.displayMetrics)

    private fun updateGuideColors() {
        val alpha = Color.alpha(coverColor)
        val r = Color.red(coverColor)
        val g = Color.green(coverColor)
        val b = Color.blue(coverColor)
        val luminance = (0.299 * r + 0.587 * g + 0.114 * b)
        val useDarkGuide = alpha > 120 && luminance > 160.0

        borderPaint.color = if (useDarkGuide) Color.argb(140, 0, 0, 0) else Color.argb(150, 255, 255, 255)
        handlePaint.color = if (useDarkGuide) Color.argb(215, 0, 0, 0) else Color.argb(225, 255, 255, 255)
    }

    fun isInResizeRegion(localX: Float, localY: Float): Boolean {
        if (sizeLocked || width <= 0 || height <= 0) return false
        val maxTouchRegion = dpToPx(40f)
        val minTouchRegion = dpToPx(20f)
        val regionW = min(maxTouchRegion, width * 0.45f).coerceAtLeast(min(minTouchRegion, width * 0.5f))
        val regionH = min(maxTouchRegion, height * 0.45f).coerceAtLeast(min(minTouchRegion, height * 0.5f))
        return localX >= (width - regionW) && localY >= (height - regionH)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Always draw the cover itself
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        // When fully locked, render a completely clean cover with no guides
        if (posLocked && sizeLocked) return

        // Subtle boundary border while editable
        val halfStroke = borderPaint.strokeWidth / 2f
        canvas.drawRect(halfStroke, halfStroke, w - halfStroke, h - halfStroke, borderPaint)

        // Draw bottom-right resize grip when size is unlocked
        if (!sizeLocked) {
            val inset = 5f * density
            val gripLen = min(14f * density, min(w, h) * 0.35f)
            if (gripLen > 4f * density) {
                // Corner L-bracket
                canvas.drawLine(w - inset - gripLen, h - inset, w - inset, h - inset, handlePaint)
                canvas.drawLine(w - inset, h - inset - gripLen, w - inset, h - inset, handlePaint)

                // Two diagonal grip lines inside the corner
                val diag1 = gripLen * 0.65f
                val diag2 = gripLen * 0.35f
                val diagOffset = inset + 3f * density
                canvas.drawLine(
                    w - diagOffset - diag1, h - diagOffset,
                    w - diagOffset, h - diagOffset - diag1,
                    handlePaint
                )
                canvas.drawLine(
                    w - diagOffset - diag2, h - diagOffset,
                    w - diagOffset, h - diagOffset - diag2,
                    handlePaint
                )
            }
        }
    }
}
