package com.monkopedia.ralkalest

import android.app.Activity
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver

/**
 * A dot on the browser's button for its tabs while one of them waits for the person, for those who don't want a
 * notification. Before each frame, since the browser makes that button when it likes. It lies over the button and
 * doesn't change it.
 */
internal class Waiting(private val activity: Activity, private val turn: Turn) : ViewTreeObserver.OnPreDrawListener {
    private val answers = Answers(activity)
    private var button: View? = null
    private var dot: Drawable? = null
    private var said: CharSequence? = null

    fun start() = activity.window.decorView.viewTreeObserver.addOnPreDrawListener(this)

    /** With the activity. Android can keep the window for the next one. */
    fun stop() {
        activity.window.decorView.viewTreeObserver.removeOnPreDrawListener(this)
        mark(null)
    }

    /** A turn began or ended, and nothing else may be drawing. */
    fun refresh() = activity.window.decorView.invalidate()

    override fun onPreDraw(): Boolean {
        val now = if (turn.asked != null && answers.tell == Tell.SHOW) shown(activity.window.decorView) else null
        if (now !== button) mark(now)
        // Its bounds are the button's, which can change. The button isn't drawn again by itself.
        val dot = dot
        if (now != null && dot != null && (dot.bounds.width() != now.width || dot.bounds.height() != now.height)) {
            dot.setBounds(0, 0, now.width, now.height)
            now.invalidate()
            dot.invalidateSelf()
        }
        return true
    }

    private fun mark(now: View?) {
        dot?.let { button?.overlay?.remove(it) }
        if (Build.VERSION.SDK_INT >= 30) {
            button?.stateDescription = said
            said = now?.stateDescription
            now?.stateDescription = "One tab is waiting for you"
        }
        dot = now?.let { Dot(Look(activity)).also(it.overlay::add) }
        button = now
    }

    /** The button that can be seen. With its bar at the bottom, the browser has a hidden one at the top as well. */
    private fun shown(view: View): View? {
        if (view.visibility != View.VISIBLE) return null
        if (id != 0 && view.id == id) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) shown(view.getChildAt(i))?.let { return it }
        return null
    }
    private val id = activity.resources.getIdentifier("tab_switcher_button", "id", activity.packageName)

    private class Dot(private val look: Look) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas: Canvas) {
            val x = bounds.exactCenterX() + look.dp(9)
            val y = bounds.exactCenterY() - look.dp(9)
            paint.color = Look.CORAL
            canvas.drawCircle(x, y, look.dp(4.5f).toFloat(), paint)
        }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
