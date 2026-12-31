package moe.imken.muguhl

import android.content.Context
import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import moe.imken.muguhl.views.CheckerboardColorView
import kotlin.math.roundToInt

class ColorPickerDialog(
    private val ctx: Context,
    initialColor: Int,
    private val onColorConfirmed: (Int) -> Unit
) {

    private val presetSwatches = intArrayOf(
        Color.argb(255, 0, 0, 0),       // 100% Black
        Color.argb(230, 18, 18, 18),    // 90% Near-Black
        Color.argb(180, 0, 0, 0),       // 70% Black
        Color.argb(128, 0, 0, 0),       // 50% Black
        Color.argb(255, 48, 48, 48),    // Dark Gray
        Color.argb(255, 117, 117, 117), // Mid Gray
        Color.argb(255, 200, 200, 200), // Light Gray
        Color.argb(255, 255, 255, 255)  // Solid White
    )

    private var currentColor: Int = initialColor

    fun show() {
        val view = LayoutInflater.from(ctx).inflate(R.layout.dialog_color_picker, null)

        val preview = view.findViewById<CheckerboardColorView>(R.id.color_preview)
        val hexInput = view.findViewById<TextInputEditText>(R.id.hex_input)
        val swatchesContainer = view.findViewById<LinearLayout>(R.id.swatches_container)

        val sliderAlpha = view.findViewById<Slider>(R.id.slider_alpha)
        val sliderRed = view.findViewById<Slider>(R.id.slider_red)
        val sliderGreen = view.findViewById<Slider>(R.id.slider_green)
        val sliderBlue = view.findViewById<Slider>(R.id.slider_blue)

        val valueAlpha = view.findViewById<TextView>(R.id.value_alpha)
        val valueRed = view.findViewById<TextView>(R.id.value_red)
        val valueGreen = view.findViewById<TextView>(R.id.value_green)
        val valueBlue = view.findViewById<TextView>(R.id.value_blue)

        var updatingUi = false

        fun applyColorToUi(color: Int, updateHexText: Boolean) {
            updatingUi = true
            currentColor = color
            val a = Color.alpha(color)
            val r = Color.red(color)
            val g = Color.green(color)
            val b = Color.blue(color)

            preview.previewColor = color
            sliderAlpha.value = a.toFloat()
            sliderRed.value = r.toFloat()
            sliderGreen.value = g.toFloat()
            sliderBlue.value = b.toFloat()

            val alphaPct = (a * 100f / 255f).roundToInt()
            valueAlpha.text = "$alphaPct%"
            valueRed.text = r.toString()
            valueGreen.text = g.toString()
            valueBlue.text = b.toString()

            if (updateHexText) {
                val hex = String.format("%08X", color)
                if (hexInput.text?.toString()?.uppercase() != hex) {
                    hexInput.setText(hex)
                    hexInput.setSelection(hex.length)
                }
            }
            updatingUi = false
        }

        val swatchSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 32f, ctx.resources.displayMetrics
        ).roundToInt()
        val swatchMargin = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 4f, ctx.resources.displayMetrics
        ).roundToInt()

        for (swatchColor in presetSwatches) {
            val swatchView = CheckerboardColorView(ctx).apply {
                previewColor = swatchColor
                cornerRadiusDp = 16f
                layoutParams = LinearLayout.LayoutParams(swatchSize, swatchSize).apply {
                    setMargins(swatchMargin, swatchMargin, swatchMargin, swatchMargin)
                }
                setOnClickListener {
                    applyColorToUi(swatchColor, updateHexText = true)
                }
            }
            swatchesContainer.addView(swatchView)
        }

        val sliderListener = Slider.OnChangeListener { _, _, fromUser ->
            if (!fromUser || updatingUi) return@OnChangeListener
            val color = Color.argb(
                sliderAlpha.value.roundToInt(),
                sliderRed.value.roundToInt(),
                sliderGreen.value.roundToInt(),
                sliderBlue.value.roundToInt()
            )
            applyColorToUi(color, updateHexText = true)
        }

        sliderAlpha.addOnChangeListener(sliderListener)
        sliderRed.addOnChangeListener(sliderListener)
        sliderGreen.addOnChangeListener(sliderListener)
        sliderBlue.addOnChangeListener(sliderListener)

        hexInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (updatingUi) return
                val raw = s?.toString()?.trim()?.removePrefix("#") ?: return
                val parsed = when (raw.length) {
                    6 -> runCatching { Color.parseColor("#FF$raw") }.getOrNull()
                    8 -> runCatching { Color.parseColor("#$raw") }.getOrNull()
                    else -> null
                }
                if (parsed != null) {
                    applyColorToUi(parsed, updateHexText = false)
                }
            }
        })

        applyColorToUi(currentColor, updateHexText = true)

        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.color_picker_title)
            .setView(view)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.confirm) { _, _ ->
                onColorConfirmed(currentColor)
            }
            .show()
    }
}
