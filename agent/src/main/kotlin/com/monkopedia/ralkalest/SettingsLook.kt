package com.monkopedia.ralkalest

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/**
 * The browser's own settings in our theme, with a group for the person's AI on top. The browser goes on making its
 * lists as it likes. Before each frame, what it drew anew gets our colours and plates again.
 */
class SettingsLook private constructor(private val activity: Activity) : Application.ActivityLifecycleCallbacks {
    private val look = Look(activity)
    private val choice = Choice(activity)
    private val assistant = Assistant(activity)
    private val decor = activity.window.decorView
    private val ink = shades(look.ink)
    private val dim = shades(look.dim)
    private val wells = mutableMapOf<String, Drawable>()
    private var failed = false
    private val watch = BeforeFrame(decor) {
        if (!failed) runCatching { dress() }.onFailure { failed = true; Log.w(Agent.TAG, "settings stay as they are", it) }
    }

    private val light = TiltLight(decor, look::light)

    private val draw = View::class.java.getDeclaredMethod("onDraw", Canvas::class.java).apply { isAccessible = true }
    private val nowhere = Canvas()

    private var ours: LinearLayout? = null
    /** How far the list has to go back up once it has made room for our group. */
    private var back = 0
    private var row: View? = null
    private var toggle: View? = null
    private val folded = mutableMapOf<View, Int>()
    private var shown: String? = null

    /** What the list's first line says, to know where our group goes while it scrolls. */
    private var first: String? = null

    private fun dress() {
        val base = decor.named("edge_to_edge_base_layout") as? ViewGroup ?: return
        if (base.background !is Hero) {
            base.background = look.lit(Hero(look.hero, look.ground))
            // The browser paints the strips behind the system's bars itself, over the background.
            base.overlay.add(look.lit(Hero(look.hero, look.ground, base)).apply { setBounds(0, 0, base.resources.displayMetrics.widthPixels, base.resources.displayMetrics.heightPixels) })
        }
        for (name in listOf("settings_activity", "app_bar_layout", "action_bar", "settings_content")) {
            var v: View? = decor.named(name)
            while (v != null && v !== base) { clear(v); v = v.parent as? View }
        }
        val bar = decor.named("action_bar") as? ViewGroup
        bar?.children()?.filterIsInstance<TextView>()?.forEach {
            if (it.typeface !== look.heading) { it.typeface = look.heading; it.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f); fit(bar, it) }
            tint(it, ink)
        }
        // The field to search in, before and after it's opened.
        for (name in listOf("search_box", "search_query_container")) {
            val box = decor.named(name) as? ViewGroup ?: continue
            if (box.background !== wells[name]) {
                wells[name] = RippleDrawable(ColorStateList.valueOf(0x33808080), look.well(28), null)
                box.background = wells[name]
            }
            for (text in box.children().filterIsInstance<TextView>()) tint(text, if (name == "search_box") dim else ink)
        }
        val main = decor.named("preferences_header")?.named("recycler_view") as? ViewGroup
        lists(decor.named("settings_content")) { list(it, it === main) }
        if (main != null) group(main)
    }

    /** The browser's bar has one height whatever the text size, and cuts off a large title. */
    private fun fit(bar: View, title: TextView) {
        val needed = title.paint.fontMetricsInt.run { bottom - top } + look.dp(8)
        if (bar.layoutParams.height !in 1 until needed) return
        bar.layoutParams = bar.layoutParams.apply { height = needed }
        // The bar centres its buttons in this height, and the title in the whole of it.
        bar.minimumHeight = needed
    }

    private fun lists(root: View?, found: (ViewGroup) -> Unit) {
        if (root !is ViewGroup || root.visibility != View.VISIBLE) return
        if (root.id == LIST) found(root) else for (child in root.children()) lists(child, found)
    }

    private fun list(list: ViewGroup, leads: Boolean) {
        // The list gives its lines their plates while it's drawn, so after this and in the same frame. It does so once for
        // each change, and if that happens here, on a canvas that leads nowhere, ours are the last.
        draw.invoke(list, nowhere)
        clear(list)
        (list.parent as? View)?.let(::clear)
        val lines = list.children().filter { it.visibility == View.VISIBLE && !fold(it) }.sortedBy { it.top }
        for ((i, line) in lines.withIndex()) {
            if (!card(line)) { clear(line); words(line, dim, dim); continue }
            fun joined(other: View?) = other != null && card(other) && (if (other.top < line.top) line.top - other.bottom else other.top - line.bottom) < look.dp(8)
            // One that's half out of sight goes on, as far as can be told.
            val top = !joined(lines.getOrNull(i - 1)) && (i > 0 || line.top >= 0)
            val bottom = !joined(lines.getOrNull(i + 1)) && (i < lines.size - 1 || line.bottom <= list.height)
            val now = (line.background as? RippleDrawable)?.takeIf { it.numberOfLayers > 0 }?.getDrawable(0) as? Part
            if (now == null || now.first != top || now.last != bottom) {
                line.background = RippleDrawable(ColorStateList.valueOf(0x33808080), look.part(top, bottom, leads), null)
            }
            words(line, ink, dim)
        }
    }

    /**
     * The browser's own switch for the button has only a mark for a title, since ours replaces it (see Settings.kt in repack). The
     * list would leave room for a line that's gone, so it's a pixel high. It uses its lines again for others, which get their
     * height back. For one without a title it hides the old title but doesn't clear it.
     */
    private fun fold(line: View): Boolean {
        val title = line.findViewById<TextView>(android.R.id.title)
        if (title == null || title.visibility != View.VISIBLE || title.text.toString() != MARK) {
            folded.remove(line)?.let {
                line.layoutParams = line.layoutParams.apply { height = it }
                line.alpha = 1f
                line.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            }
            return false
        }
        if (line !in folded) folded[line] = line.layoutParams.height
        if (line.layoutParams.height != 1) line.layoutParams = line.layoutParams.apply { height = 1 }
        line.alpha = 0f
        line.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        return true
    }

    /** A title over a group is only a text. */
    private fun card(line: View) = line.background != null && line !is TextView

    private fun words(view: View, title: ColorStateList, rest: ColorStateList) {
        when (view) {
            is android.widget.Button -> Unit
            is TextView -> tint(view, if (view.id == android.R.id.title) title else rest)
            is ViewGroup -> for (child in view.children()) words(child, title, rest)
        }
    }

    /** Our group lies behind the list, in room made at the list's top, and moves along with its first line. */
    private fun group(list: ViewGroup) {
        val holder = list.parent as? FrameLayout ?: return
        val group = ours?.takeIf { it.parent === holder } ?: build(list).also {
            ours?.let { old -> (old.parent as? ViewGroup)?.removeView(old) }
            holder.addView(it, 0, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            // It's read out before the list, though it lies behind it.
            it.id = View.generateViewId()
            list.accessibilityTraversalAfter = it.id
            ours = it
            shown = null
            back = 0
        }
        val app = choice.app
        if (shown != (app?.id ?: "")) fill(app)
        toggle?.let {
            val any = choice.any
            val on = any && choice.wanted
            val switch = (it as ViewGroup).getChildAt(1) as Switch
            if (switch.isChecked != on) switch.isChecked = on
            if (it.isEnabled != any) { it.isEnabled = any; switch.isEnabled = any; it.getChildAt(0).alpha = if (any) 1f else .38f }
        }
        if (group.height == 0) return
        val room = group.height
        if (list.paddingTop != room) {
            val more = room - list.paddingTop
            val atTop = !list.canScrollVertically(-1)
            list.setPadding(list.paddingLeft, room, list.paddingRight, list.paddingBottom)
            list.clipToPadding = false
            // Not for someone further down, such as after going back.
            if (atTop) back += more
            return
        }
        if (back != 0) { list.scrollBy(0, -back); back = 0 }
        val lines = list.children().sortedBy { it.top }
        if (!list.canScrollVertically(-1)) first = lines.firstOrNull()?.let(::says)
        val top = lines.firstOrNull { first != null && says(it) == first }
        group.visibility = if (top != null) View.VISIBLE else View.INVISIBLE
        if (top != null) group.translationY = (top.top - room).toFloat()
    }

    private fun says(line: View): String? = (line as? TextView ?: line.findViewById<TextView>(android.R.id.title))?.text?.toString()

    private fun build(list: ViewGroup) = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(look.dp(16), 0, look.dp(16), look.dp(16))
        addView(look.text("Your AI", 14, look.dim).apply {
            typeface = android.graphics.Typeface.create("sans-serif-medium", 0)
            isAccessibilityHeading = true
            setPadding(look.dp(18), look.dp(8), look.dp(18), look.dp(12))
        })
        val you = settingsLine(activity, look, Sized(BitmapDrawable(activity.resources, look.disc), look.dp(36), 1f), true, false).apply {
            say("You and your AI", "How you use it, and notifications")
            setOnClickListener { activity.startActivity(Intent(activity, AnswersActivity::class.java)) }
        }
        addView(you)
        val line = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = look.dp(68)
            setPadding(look.dp(18), look.dp(9), look.dp(48), look.dp(9))
            background = RippleDrawable(ColorStateList.valueOf(0x33808080), look.part(false, false, true), null)
            addView(ImageView(activity).apply { scaleType = ImageView.ScaleType.CENTER }, LinearLayout.LayoutParams(look.dp(36), look.dp(36)))
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(look.text("Assistant button", 16))
                addView(look.text("", 14, look.dim))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = look.dp(14) })
            setOnClickListener { assistant.pick { shown = null; decor.invalidate() } }
        }
        row = line
        addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = look.dp(2) })
        val show = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = look.dp(60)
            setPadding(look.dp(18), look.dp(9), look.dp(18), look.dp(9))
            background = RippleDrawable(ColorStateList.valueOf(0x33808080), look.part(false, true, false), null)
            addView(look.text("Show in the toolbar", 16), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Switch(activity).apply {
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            setOnClickListener { if (it.isEnabled) { choice.wanted = !choice.wanted; decor.invalidate() } }
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = Switch::class.java.name
                    info.isCheckable = true
                    info.isChecked = choice.any && choice.wanted
                }
            }
        }
        toggle = show
        addView(show, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = look.dp(2) })
        // The list lies over it and gets the touches, so scrolling can start here as well.
        val taps = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = false.also { for (it in listOf(you, line, show)) it.isPressed = within(it, e) }
            override fun onSingleTapUp(e: MotionEvent) = false.also { for (it in listOf(you, line, show)) if (within(it, e)) it.performClick() }
            private fun within(line: View, e: MotionEvent): Boolean {
                if (visibility != View.VISIBLE) return false
                val at = IntArray(2).also(line::getLocationOnScreen)
                return Rect(at[0], at[1], at[0] + line.width, at[1] + line.height).contains(e.rawX.toInt(), e.rawY.toInt())
            }
        })
        list.setOnTouchListener { _, e ->
            taps.onTouchEvent(e)
            if (e.actionMasked != MotionEvent.ACTION_DOWN) for (it in listOf(you, line, show)) it.isPressed = false
            false
        }
    }

    private fun fill(app: App?) {
        val line = row as? ViewGroup ?: return
        shown = app?.id ?: ""
        val icon = app?.let { runCatching { choice.icon(it) }.getOrNull() }
        (line.getChildAt(0) as ImageView).setImageDrawable(icon?.let { Sized(it, look.dp(36), 1f) } ?: Glyph(look.dim, look.dp(24), "M12,5h.01M12,12h.01M12,19h.01"))
        ((line.getChildAt(1) as ViewGroup).getChildAt(1) as TextView).text = if (app == null) "Choose an AI app" else "Opens ${app.name}"
    }

    private fun clear(view: View) {
        // Not a see-through one: the bar at the top would make its own from that each time, and so never come to rest.
        if (view.background != null) view.background = null
        if (view.elevation != 0f) view.elevation = 0f
    }

    private fun tint(view: TextView, color: ColorStateList) { if (view.textColors !== color) view.setTextColor(color) }

    private fun shades(color: Int) = ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
        intArrayOf(color and 0xffffff or 0x61000000, color))

    private fun ViewGroup.children() = (0 until childCount).map(::getChildAt)

    private val LIST = activity.resources.getIdentifier("recycler_view", "id", activity.packageName)

    /**
     * When light or dark changes, the browser waits for the next layout to put its search field right. If Android makes the
     * activity anew before that and keeps the window, the old one hears of the new one's layout and crashes the browser.
     * So what still waits is told now, while the old one is whole.
     */
    override fun onActivityPreDestroyed(a: Activity) {
        if (a === activity) runCatching { decor.viewTreeObserver.dispatchOnGlobalLayout() }.onFailure { Log.w(Agent.TAG, "something in settings still waits for a layout", it) }
    }
    override fun onActivityDestroyed(a: Activity) {
        if (a !== activity) return
        // Android can keep the window for the activity that comes after this one, such as when it turns dark.
        decor.viewTreeObserver.removeOnPreDrawListener(watch)
        light.stop()
        assistant.stop()
        activity.unregisterActivityLifecycleCallbacks(this)
    }
    override fun onActivityCreated(a: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(a: Activity) = Unit
    /** The app may have been removed while the browser was away. */
    override fun onActivityResumed(a: Activity) { shown = null }
    override fun onActivityPaused(a: Activity) = Unit
    override fun onActivityStopped(a: Activity) = Unit
    override fun onActivitySaveInstanceState(a: Activity, out: Bundle) = Unit

    companion object {
        /** As in Settings.kt in repack. */
        private const val MARK = "\u2060"

        /** Called by the boot dex once the window has been made, and before it's drawn. */
        @JvmStatic
        fun attach(activity: Activity) {
            if (activity.isDestroyed || activity.isFinishing) return
            val it = SettingsLook(activity)
            activity.registerActivityLifecycleCallbacks(it)
            it.decor.viewTreeObserver.addOnPreDrawListener(it.watch)
            it.decor.invalidate()
            it.light.start()
            activity.window.callback = Touches(activity.window.callback, it.light::touched)
        }
    }
}

/** For a screen that isn't ours. One of ours has Activity.onUserInteraction for this. */
private class Touches(private val theirs: Window.Callback, private val touched: () -> Unit) : Window.Callback by theirs {
    override fun dispatchTouchEvent(event: MotionEvent): Boolean { touched(); return theirs.dispatchTouchEvent(event) }
    // These two have a default in Java, so Kotlin doesn't pass them on.
    override fun onProvideKeyboardShortcuts(data: List<KeyboardShortcutGroup>?, menu: Menu?, device: Int) = theirs.onProvideKeyboardShortcuts(data, menu, device)
    override fun onPointerCaptureChanged(has: Boolean) = theirs.onPointerCaptureChanged(has)
}

/** Metal at the top of the screen that fades into a plain colour. With [strips], only behind the system's bars, over that view. */
internal class Hero(private val picture: Bitmap, private val ground: Int, private val strips: View? = null) : Drawable(), Lit {
    private val shader = BitmapShader(picture, Shader.TileMode.MIRROR, Shader.TileMode.CLAMP)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = this@Hero.shader }
    private val matrix = Matrix()
    private var at = 0f

    override fun light(at: Float) { this.at = at; invalidateSelf() }

    override fun draw(canvas: Canvas) {
        val b = strips?.let { Rect(0, 0, it.width, it.height) } ?: bounds
        val inset = strips?.rootWindowInsets
        if (inset == null) return paint(canvas, b)
        for ((top, bottom) in listOf(0 to inset.systemWindowInsetTop, b.bottom - inset.systemWindowInsetBottom to b.bottom)) {
            canvas.save()
            canvas.clipRect(0, top, b.right, bottom)
            paint(canvas, b)
            canvas.restore()
        }
    }
    private fun paint(canvas: Canvas, b: Rect) {
        canvas.drawColor(ground)
        // As in the drawing: 390 by 470.
        val tall = b.width() * 470 / 390
        matrix.setScale(b.width().toFloat() / picture.width, tall.toFloat() / picture.height)
        matrix.postTranslate(b.left + at * b.width(), b.top.toFloat())
        shader.setLocalMatrix(matrix)
        canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), (b.top + tall).toFloat(), paint)
    }
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
}
