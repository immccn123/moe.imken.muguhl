package moe.imken.muguhl.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View

class CheckerboardColorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var previewColor: Int = Color.BLACK
        set(value) {
            field = value
            colorPaint.color = value
            invalidate()
        }

    var cornerRadiusDp: Float = 12f
        set(value) {
            field = value
            cornerRadiusPx = dpToPx(value)
            invalidate()
        }

    private var cornerRadiusPx = dpToPx(cornerRadiusDp)
    private val cellSizePx = dpToPx(6f)
    private val clipPath = Path()
    private val boundsRect = RectF()

    private val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(230, 230, 230)
        style = Paint.Style.FILL
    }

    private val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(185, 185, 185)
        style = Paint.Style.FILL
    }

    private val colorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = previewColor
        style = Paint.Style.FILL
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(60, 128, 128, 128)
        style = Paint.Style.STROKE
        strokeWidth = dpToPx(1f)
    }

    private fun dpToPx(dp: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, resources.displayMetrics)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        boundsRect.set(0f, 0f, w, h)
        clipPath.reset()
        clipPath.addRoundRect(boundsRect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)

        val saveCount = canvas.save()
        canvas.clipPath(clipPath)

        // Draw checkerboard background so alpha transparency is obvious
        canvas.drawRect(boundsRect, lightPaint)
        var row = 0
        var y = 0f
        while (y < h) {
            var col = row % 2
            var x = col * cellSizePx
            while (x < w) {
                canvas.drawRect(x, y, x + cellSizePx, y + cellSizePx, darkPaint)
                x += cellSizePx * 2f
            }
            y += cellSizePx
            row++
        }

        // Draw actual color with alpha
        canvas.drawRect(boundsRect, colorPaint)
        canvas.restoreToCount(saveCount)

        // Subtle outer border
        val inset = borderPaint.strokeWidth / 2f
        boundsRect.set(inset, inset, w - inset, h - inset)
        canvas.drawRoundRect(boundsRect, cornerRadiusPx, cornerRadiusPx, borderPaint)
    }
}
