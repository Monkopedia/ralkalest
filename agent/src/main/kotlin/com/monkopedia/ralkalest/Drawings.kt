package com.monkopedia.ralkalest

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

// The small pictures in the onboarding, which show what an answer does.

/** Something drawn on a grid of [wide] by [high] dp. */
private class Sketch(private val look: Look, private val wide: Int, private val high: Int, private val draw: Canvas.(Paint) -> Unit) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun getIntrinsicWidth() = look.dp(wide)
    override fun getIntrinsicHeight() = look.dp(high)
    override fun draw(canvas: Canvas) {
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / wide.toFloat(), bounds.height() / high.toFloat())
        canvas.draw(paint)
        canvas.restore()
    }
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

private fun Paint.fill(color: Int) { reset(); isAntiAlias = true; style = Paint.Style.FILL; this.color = color }
private fun Paint.line(color: Int, width: Float) { reset(); isAntiAlias = true; style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; this.color = color }

private fun row(context: Context, look: Look, gap: Int, vararg things: View) = LinearLayout(context).apply {
    gravity = Gravity.CENTER
    things.forEachIndexed { i, it -> addView(it, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { if (i > 0) marginStart = look.dp(gap) }) }
}

private fun image(context: Context, picture: Drawable) = ImageView(context).apply { setImageDrawable(picture) }

/** [n] tabs, two in a row. Without a colour, only their outlines. */
private fun Look.tabs(n: Int, color: Int?): Drawable = Sketch(this, 62, if (n > 2) 50 else 22) { p ->
    for (i in 0 until n) {
        val x = i % 2 * 34f
        val y = i / 2 * 28f
        if (color == null) {
            p.line(tab, 2f)
            p.pathEffect = DashPathEffect(floatArrayOf(4f, 4f), 0f)
            drawRoundRect(x + 1, y + 1, x + 27, y + 21, 4f, 4f, p)
        } else {
            p.fill(color)
            drawRoundRect(x, y, x + 28, y + 22, 5f, 5f, p)
            p.color = 0x47000000
            save()
            clipRect(x, y, x + 28, y + 5)
            drawRoundRect(x, y, x + 28, y + 22, 5f, 5f, p)
            restore()
        }
    }
}

internal fun Look.uses(context: Context, use: Use?): View = when (use) {
    null -> row(context, this, 0, image(context, tabs(4, null)))
    Use.AI -> row(context, this, 0, image(context, tabs(4, Look.TEAL)))
    Use.ALL -> row(context, this, 14, image(context, tabs(4, tab)), image(context, tabs(2, Look.TEAL)))
}

/** The browser's button for its tabs, with a dot. */
private fun Look.count(size: Int, dot: Int): Drawable = Sketch(this, 44, 44) { p ->
    // 34 across, and the dot sticks out at the corner.
    p.line(ink, 3f)
    drawRoundRect(1.5f, 11.5f, 32.5f, 42.5f, 7.5f, 7.5f, p)
    p.fill(ink)
    p.textSize = 16f
    p.textAlign = Paint.Align.CENTER
    p.typeface = android.graphics.Typeface.DEFAULT_BOLD
    drawText("3", 17f, 32.8f, p)
    p.color = hollow
    drawCircle(34f, 10f, 10f, p)
    p.color = dot
    drawCircle(34f, 10f, 7f, p)
}.let { object : android.graphics.drawable.InsetDrawable(it, 0) {
    override fun getIntrinsicWidth() = dp(44 * size / 34)
    override fun getIntrinsicHeight() = dp(44 * size / 34)
} }

internal fun Look.waiting(context: Context, size: Int): View = row(context, this, 0, image(context, count(size, Look.CORAL)))

internal fun Look.tells(context: Context, tell: Tell?): View = when (tell) {
    null -> row(context, this, 0, image(context, count(34, off)))
    Tell.SHOW -> row(context, this, 14, image(context, count(34, Look.CORAL)), text("One tab is waiting for you", 15))
    Tell.NOTIFY -> FrameLayout(context).apply {
        setPadding(dp(14), dp(16), dp(14), dp(16))
        clipToPadding = false // its shadow
        addView(LinearLayout(context).apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(card) }
            elevation = dp(3).toFloat()
            addView(mark(context, 36), LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(12) })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text("Your turn", 14).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", 0) })
                addView(text("Sign in to the library, so I can renew your books.", 14))
                addView(text("Give back to your AI", 14, link).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", 0) })
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }
}

/** Ralkalest and Rouse Context, with a line between them if [both] are there. */
internal fun Look.link(context: Context, both: Boolean): View {
    fun named(picture: View, name: String) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        addView(picture, LinearLayout.LayoutParams(dp(60), dp(60)))
        addView(text(name, 13), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(8) })
    }
    val rouse = image(context, Sketch(this, 60, 60) { p ->
        if (both) { p.fill(field); drawCircle(30f, 30f, 30f, p) } else {
            p.line(tab, 2f)
            p.pathEffect = DashPathEffect(floatArrayOf(4f, 4f), 0f)
            drawCircle(30f, 30f, 29f, p)
        }
        translate(15f, 15f)
        scale(1.25f, 1.25f)
        p.line(ink, 2f)
        drawLine(9f, 12f, 15f, 12f, p)
        for (left in listOf(true, false)) {
            val path = android.graphics.Path()
            if (left) { path.moveTo(10f, 8f); path.lineTo(8f, 8f); path.arcTo(RectF(4f, 8f, 12f, 16f), -90f, -180f); path.lineTo(10f, 16f) }
            else { path.moveTo(14f, 8f); path.lineTo(16f, 8f); path.arcTo(RectF(12f, 8f, 20f, 16f), -90f, 180f); path.lineTo(14f, 16f) }
            drawPath(path, p)
        }
    })
    val line = image(context, Sketch(this, 36, 24) { p ->
        p.line(if (both) Look.TEAL else tab, 3f)
        if (!both) p.pathEffect = DashPathEffect(floatArrayOf(.1f, 6f), 0f)
        // As high as the middle of the two pictures, which have names under them.
        drawLine(2f, 1.5f, 34f, 1.5f, p)
    })
    return row(context, this, 16, named(mark(context, 60), "Ralkalest"), line, named(rouse, "Rouse Context"))
}
