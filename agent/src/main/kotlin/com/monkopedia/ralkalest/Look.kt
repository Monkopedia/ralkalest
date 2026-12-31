package com.monkopedia.ralkalest

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.TextView

/** The brushed aluminium theme, for the screens we add. Its pictures and font are in assets/ralkalest/look. */
class Look(private val context: Context) {
    private val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    val ink = if (dark) 0xffeceef0.toInt() else 0xff1a1d20.toInt()
    val dim = if (dark) 0xffb4babf.toInt() else 0xff474e55.toInt()
    private val link = if (dark) 0xff5cc8bd.toInt() else 0xff0e5f57.toInt()
    private val high = if (dark) 0x33ffffff else 0xf2ffffff.toInt()
    private val low = if (dark) 0x8c000000.toInt() else 0x4728323c
    private val edge = if (dark) 0x99000000.toInt() else 0x593c4650
    private val metal by lazy { picture(if (dark) "menuq-d" else "menuq-l") }
    private val teal by lazy { picture("teal") }
    private val sora by lazy {
        Typeface.Builder(context.assets, "ralkalest/look/Sora.ttf").setFontVariationSettings("'wght' 600").setWeight(600).build() ?: Typeface.DEFAULT_BOLD
    }

    private fun picture(name: String): Bitmap = context.assets.open("ralkalest/look/$name.jpg").use { BitmapFactory.decodeStream(it) }

    fun dp(n: Number) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, n.toFloat(), context.resources.displayMetrics).toInt()

    fun plate(radius: Int): Drawable = Metal(metal, dp(radius).toFloat(), high, low, edge, dp(1).toFloat())

    fun text(value: String, size: Int, color: Int = ink) = TextView(context).apply {
        text = value
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size.toFloat())
    }

    fun title(value: String) = text(value, 22).apply { typeface = sora; letterSpacing = -.014f; isAccessibilityHeading = true }

    /** The teal button. */
    fun button(value: String, height: Int, size: Int, press: () -> Unit) = pressable(value, height, size, 0xff0b1f1d.toInt(), press).apply {
        val round = height / 2
        background = RippleDrawable(
            ColorStateList.valueOf(0x40000000),
            Metal(teal, dp(round).toFloat(), 0x99ffffff.toInt(), 0x59000000, 0x40000000, dp(1).toFloat()), null
        )
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        elevation = dp(2).toFloat()
    }

    /** A button that's only words. */
    fun link(value: String, press: () -> Unit) = pressable(value, 48, 16, link, press).apply {
        background = RippleDrawable(ColorStateList.valueOf(0x33808080), null, Metal(teal, dp(24).toFloat(), 0, 0, 0, 0f))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun pressable(value: String, height: Int, size: Int, color: Int, press: () -> Unit) = text(value, size, color).apply {
        gravity = Gravity.CENTER
        minHeight = dp(height)
        isFocusable = true
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = "android.widget.Button"
            }
        }
        setOnClickListener { press() }
    }
}

/** A picture of metal, stretched over a rounded shape, with a lit top edge, a dark bottom one and a thin outline. */
private class Metal(
    private val picture: Bitmap, private val radius: Float,
    private val high: Int, private val low: Int, private val edge: Int, private val line: Float
) : Drawable() {
    private val shader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = this@Metal.shader }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = line }
    private val shape = RectF()

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        shape.set(bounds)
        shader.setLocalMatrix(Matrix().apply {
            setScale(shape.width() / picture.width, shape.height() / picture.height)
            postTranslate(shape.left, shape.top)
        })
    }

    private fun corner() = minOf(radius, shape.height() / 2, shape.width() / 2)

    override fun draw(canvas: Canvas) {
        val r = corner()
        canvas.drawRoundRect(shape, r, r, fill)
        if (line == 0f) return
        ring(canvas, r, line * 1.5f, high, top = true)
        ring(canvas, r, line * 1.5f, low, top = false)
        ring(canvas, r, line / 2, edge, top = null)
    }

    private fun ring(canvas: Canvas, r: Float, inset: Float, color: Int, top: Boolean?) {
        stroke.color = color
        canvas.save()
        // The lit edge follows the corners a little way down, and the dark one a little way up.
        if (top == true) canvas.clipRect(shape.left, shape.top, shape.right, shape.top + r * .35f)
        if (top == false) canvas.clipRect(shape.left, shape.bottom - r * .35f, shape.right, shape.bottom)
        canvas.drawRoundRect(shape.left + inset, shape.top + inset, shape.right - inset, shape.bottom - inset, r - inset, r - inset, stroke)
        canvas.restore()
    }

    override fun getOutline(outline: Outline) {
        outline.setRoundRect(bounds, corner())
    }

    override fun setAlpha(alpha: Int) { fill.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { fill.colorFilter = filter }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
