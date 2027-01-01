package com.monkopedia.ralkalest

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.util.Collections
import java.util.WeakHashMap

/** The brushed aluminium theme, for the screens we add. Its pictures and font are in assets/ralkalest/look. */
class Look(private val context: Context) {
    private val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    val ink = if (dark) 0xffeceef0.toInt() else 0xff1a1d20.toInt()
    val dim = if (dark) 0xffb4babf.toInt() else 0xff474e55.toInt()
    internal val link = if (dark) 0xff5cc8bd.toInt() else 0xff0e5f57.toInt()
    private val high = if (dark) 0x33ffffff else 0xf2ffffff.toInt()
    private val low = if (dark) 0x8c000000.toInt() else 0x4728323c
    private val edge = if (dark) 0x99000000.toInt() else 0x593c4650

    /** A button that can't be used, a question that's still to come, and the ground of a hollow. The other three are for the onboarding's pictures. */
    val off = if (dark) 0xff3a3f44.toInt() else 0xffcdd2d6.toInt()
    val hollow = if (dark) 0xff1b1e21.toInt() else 0xfffbfcfc.toInt()
    val tab = if (dark) 0xff8d959c.toInt() else 0xff8a939b.toInt()
    val field = if (dark) 0xff33373b.toInt() else Color.WHITE
    val card = if (dark) 0xff2b2f33.toInt() else Color.WHITE
    val disc: Bitmap by lazy { context.assets.open("ralkalest/look/disc.png").use { BitmapFactory.decodeStream(it) } }
    private val metal by lazy { picture(if (dark) "menuq-d" else "menuq-l") }
    private val teal by lazy { picture("teal") }
    private val sora by lazy {
        Typeface.Builder(context.assets, "ralkalest/look/Sora.ttf").setFontVariationSettings("'wght' 600").setWeight(600).build() ?: Typeface.DEFAULT_BOLD
    }

    private fun picture(name: String): Bitmap = context.assets.open("ralkalest/look/$name.jpg").use { BitmapFactory.decodeStream(it) }

    fun dp(n: Number) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, n.toFloat(), context.resources.displayMetrics).toInt()

    private val lit = Collections.newSetFromMap(WeakHashMap<Lit, Boolean>())
    private var at = 0f

    /** Puts the light on all this look's metal at [at], from -1 to 1. 0 is where the pictures have it. See [TiltLight]. */
    fun light(at: Float) {
        this.at = at
        for (it in lit) it.light(at)
    }

    /** Metal that [light] moves the light on. */
    internal fun <T : Lit> lit(metal: T): T = metal.also { lit += it; if (at != 0f) it.light(at) }

    fun plate(radius: Int): Drawable = lit(Metal(metal, dp(radius).toFloat(), high, low, edge, dp(1).toFloat()))

    /** A plate that goes on below the screen's edge. */
    fun sheet(radius: Int): Drawable = lit(Metal(metal, dp(radius).toFloat(), high, low, edge, dp(1).toFloat(), open = true))

    val ground = if (dark) 0xff17191b.toInt() else 0xffdde0e3.toInt()

    /** The top of a full screen: metal that fades into [ground]. */
    val hero: Bitmap by lazy { picture(if (dark) "heroq-d" else "heroq-l") }

    /** One line of a plate that's a list. Its corners are round where the plate begins or ends, and [more] is a mark that it leads on. */
    fun part(first: Boolean, last: Boolean, more: Boolean): Drawable =
        lit(Part(metal, first, last, dp(18).toFloat(), high, low, dp(1).toFloat(), if (more) Glyph(dim, dp(20), "M9,5l7,7l-7,7") else null, dp(14)))

    val heading: Typeface get() = sora

    /** A hollow in the metal, for lists. */
    fun well(radius: Int): Drawable = GradientDrawable().apply {
        setColor(hollow)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), low)
    }

    /** A groove between two lines of a list. */
    fun cut() = View(context).apply {
        background = ColorDrawable(low)
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** The mark of the one that's chosen, or of one that isn't. */
    fun dot(on: Boolean): Drawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setSize(dp(24), dp(24))
        setColor(if (on) Color.WHITE else Color.TRANSPARENT)
        setStroke(dp(if (on) 7 else 2), if (on) 0xff26a69a.toInt() else dim)
    }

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
            lit(Metal(teal, dp(round).toFloat(), 0x99ffffff.toInt(), 0x59000000, 0x40000000, dp(1).toFloat())), null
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

    companion object {
        const val TEAL = 0xff26a69a.toInt()
        const val CORAL = 0xffe8737d.toInt()
    }
}

/** Metal whose light can move. The brushing runs across, so its picture can slide that way without the metal seeming to. */
internal interface Lit { fun light(at: Float) }

/** A picture of metal, stretched over a rounded shape, with a lit top edge, a dark bottom one and a thin outline. */
private class Metal(
    private val picture: Bitmap, private val radius: Float,
    private val high: Int, private val low: Int, private val edge: Int, private val line: Float,
    private val open: Boolean = false
) : Drawable(), Lit {
    private val shader = BitmapShader(picture, Shader.TileMode.MIRROR, Shader.TileMode.CLAMP)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = this@Metal.shader }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = line }
    private val shape = RectF()
    private val matrix = Matrix()
    private var at = 0f

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        shape.set(bounds)
        if (open) shape.bottom += radius
        place()
    }

    private fun place() {
        matrix.setScale(shape.width() / picture.width, shape.height() / picture.height)
        matrix.postTranslate(shape.left + at * shape.width(), shape.top)
        shader.setLocalMatrix(matrix)
    }

    override fun light(at: Float) { this.at = at; place(); invalidateSelf() }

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
        outline.setRoundRect(shape.left.toInt(), shape.top.toInt(), shape.right.toInt(), shape.bottom.toInt(), corner())
    }

    override fun setAlpha(alpha: Int) { fill.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { fill.colorFilter = filter }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A line of a list on a plate. The picture keeps its proportions, since lines differ in height. */
internal class Part(
    picture: Bitmap, val first: Boolean, val last: Boolean, private val radius: Float,
    private val high: Int, private val low: Int, private val line: Float, private val more: Drawable?, private val side: Int
) : Drawable(), Lit {
    private val shader = BitmapShader(picture, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR)
    private val wide = picture.width
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = this@Part.shader }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = line }
    private val shape = Path()
    private val matrix = Matrix()
    private var at = 0f

    private fun place() {
        val scale = bounds.width().toFloat() / wide
        matrix.setScale(scale, scale)
        matrix.postTranslate(bounds.left + at * bounds.width(), bounds.top.toFloat())
        shader.setLocalMatrix(matrix)
    }

    override fun light(at: Float) { this.at = at; place(); invalidateSelf() }

    override fun onBoundsChange(b: android.graphics.Rect) {
        place()
        val up = if (first) radius else 0f
        val down = if (last) radius else 0f
        shape.reset()
        shape.addRoundRect(RectF(b), floatArrayOf(up, up, up, up, down, down, down, down), Path.Direction.CW)
        more?.let {
            val x = b.right - side - it.intrinsicWidth
            val y = b.centerY() - it.intrinsicHeight / 2
            it.setBounds(x, y, x + it.intrinsicWidth, y + it.intrinsicHeight)
        }
    }

    override fun draw(canvas: Canvas) {
        canvas.drawPath(shape, fill)
        val b = bounds
        edge.color = high
        val up = if (first) radius * .6f else 0f
        canvas.drawLine(b.left + up, b.top + line / 2, b.right - up, b.top + line / 2, edge)
        edge.color = low
        val down = if (last) radius * .6f else 0f
        canvas.drawLine(b.left + down, b.bottom - line / 2, b.right - down, b.bottom - line / 2, edge)
        more?.draw(canvas)
    }

    override fun getOutline(outline: Outline) { outline.setEmpty() }
    override fun setAlpha(alpha: Int) { fill.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { fill.colorFilter = filter }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A line drawing on a 24 by 24 grid. [lines] is a path of absolute M, H and L, and relative l and h. */
internal class Glyph(color: Int, private val size: Int, lines: String) : Drawable() {
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; style = Paint.Style.STROKE; strokeWidth = 2f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }

    init {
        var y = 0f
        for ((what, numbers) in Regex("([MHlh])([^MHlh]*)").findAll(lines).map { it.destructured }) {
            val n = numbers.split(',').map { it.toFloat() }
            when (what) {
                "M" -> { path.moveTo(n[0], n[1]); y = n[1] }
                "H" -> path.lineTo(n[0], y)
                "l" -> { path.rLineTo(n[0], n[1]); y += n[1] }
                "h" -> path.rLineTo(n[0], 0f)
            }
        }
    }

    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size
    override fun draw(canvas: Canvas) {
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / 24f, bounds.height() / 24f)
        canvas.drawPath(path, paint)
        canvas.restore()
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
