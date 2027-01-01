package com.monkopedia.ralkalest

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inspector.WindowInspector
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView

/** An app the button can open. */
internal class App(val id: String, val name: String)

/** Which app the assistant button opens. */
internal class Choice(private val context: Context) {
    private val kept = context.getSharedPreferences("ralkalest", Context.MODE_PRIVATE)
    private val packages: PackageManager = context.packageManager

    /** Null if none is chosen, or the chosen one was removed. */
    val app: App? get() = kept.getString("assistant", null)?.let(::installed)

    fun choose(app: App) = kept.edit().putString("assistant", app.id).apply()

    /** Whether there's anything to open or to offer. Without that the button is gone, and settings can still choose any app. */
    val any: Boolean get() = app != null || known().isNotEmpty()

    // The browser's own, which it watches, so its bar follows at once.
    private val theirs = context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)

    /** Whether the person wants the button in the bar. */
    var wanted: Boolean
        get() = theirs.getBoolean(BUTTON, true)
        set(on) = theirs.edit().putBoolean(BUTTON, on).apply()

    fun known() = KNOWN.mapNotNull(::installed)

    fun every() = packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { it.activityInfo.packageName }.distinct().filter { it != context.packageName }.mapNotNull(::installed)
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    fun open(app: App) = packages.getLaunchIntentForPackage(app.id)

    fun icon(app: App): Drawable = packages.getApplicationIcon(app.id)

    private fun installed(id: String): App? = try {
        packages.getLaunchIntentForPackage(id)?.let { App(id, packages.getApplicationLabel(packages.getApplicationInfo(id, 0)).toString()) }
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    private companion object {
        const val BUTTON = "Chrome.BottomBar.GlicButtonEnabled"

        /** Offered first. Any other app is under "Another app". */
        val KNOWN = listOf(
            "com.anthropic.claude", "com.openai.chatgpt", "com.google.android.apps.bard",
            "ai.perplexity.app.android", "ai.x.grok", "com.deepseek.chat", "ai.mistral.chat"
        )
    }
}

/**
 * The button in the browser's bottom bar that asks Gemini. Ours lies in its place, and opens the app the person
 * chose. Chromium's own stays underneath, out of sight, so it can go on changing that one as it likes. The line
 * for Gemini in the browser's menu does the same.
 */
class Assistant(private val activity: Activity) {
    private val choice = Choice(activity)
    private val watch = ViewTreeObserver.OnPreDrawListener { careful { cover() }; true }
    private var button: ImageView? = null
    private var showing: String? = null
    private var hidden: View? = null
    private var sheet: Dialog? = null

    private var failed = false

    /** These run while the browser draws, where an exception would take it down. After one, it gets its own button back. */
    private fun careful(work: () -> Unit) {
        if (failed) return
        runCatching(work).onFailure {
            failed = true
            Log.w(Agent.TAG, "no button for the person's AI app", it)
            runCatching {
                button?.let { ours -> (ours.parent as? ViewGroup)?.removeView(ours) }
                hidden?.visibility = View.VISIBLE
                theirs()?.visibility = View.VISIBLE
            }
        }
    }

    /** The menu is a window of its own, which takes the focus when it opens. */
    private val away = ViewTreeObserver.OnWindowFocusChangeListener { here -> if (!here) careful { menu() } }

    fun start() = activity.window.decorView.viewTreeObserver.run {
        addOnPreDrawListener(watch)
        addOnWindowFocusChangeListener(away)
    }

    fun stop() {
        sheet?.dismiss()
        activity.window.decorView.viewTreeObserver.run {
            removeOnPreDrawListener(watch)
            removeOnWindowFocusChangeListener(away)
        }
    }

    /** The app may have been removed or updated while the browser was away. */
    fun refresh() { showing = null }

    private fun cover() {
        val theirs = theirs()
        if (!choice.wanted) {
            // The browser takes its button away itself, and may put something else there. So nothing of ours stays.
            button?.let { (it.parent as? ViewGroup)?.removeView(it); if (theirs?.visibility == View.INVISIBLE) theirs.visibility = View.VISIBLE }
            button = null
            hidden = null
            return
        }
        val holder = theirs?.parent as? FrameLayout
        // Its place in the bar goes too, so the others spread out. It comes back if the browser puts something else there.
        hidden?.takeIf { it !== holder }?.let { it.visibility = View.VISIBLE; hidden = null }
        if (theirs == null || holder == null) return
        if (showing == null) {
            val any = choice.any
            if (!any) hidden = holder else if (hidden != null) { holder.visibility = View.VISIBLE; hidden = null }
        }
        if (hidden != null) {
            showing = ""
            if (holder.visibility != View.GONE) holder.visibility = View.GONE
            return
        }
        if (theirs.visibility == View.VISIBLE) theirs.visibility = View.INVISIBLE
        val ours = button?.takeIf { it.parent === holder } ?: ImageView(activity).also {
            it.scaleType = ImageView.ScaleType.CENTER
            it.background = RippleDrawable(ColorStateList.valueOf(0x33808080), null, null)
            it.setOnClickListener { press() }
            it.setOnLongClickListener { pick(); true }
            holder.addView(it, FrameLayout.LayoutParams(theirs.layoutParams as FrameLayout.LayoutParams))
            button = it
            showing = null
        }
        val app = if (showing == null) choice.app else null
        if (showing == null) {
            showing = app?.id ?: ""
            val icon = app?.let { runCatching { choice.icon(it) }.getOrNull() }
            val size = Look(activity).dp(24)
            val plain = icon?.let(::oneColour)
            ours.setImageDrawable(when {
                icon == null -> theirs.drawable?.constantState?.newDrawable(activity.resources)?.mutate()
                plain != null -> Sized(plain, size, 108f / 60)
                else -> Sized(icon, size, 1f)
            })
            coloured = icon != null && plain == null
            ours.contentDescription = says(app)
            ours.tooltipText = ours.contentDescription
        }
        // The bar's colour follows the page and the theme.
        // Chromium fades its own where Gemini can't be used, such as in Incognito. Ours works there, so it gets that colour at full strength.
        val tint = if (coloured) null else theirs.imageTintList?.getColorForState(theirs.drawableState, theirs.imageTintList!!.defaultColor)?.or(0xff000000.toInt())
        if (ours.imageTintList?.defaultColor != tint) ours.imageTintList = tint?.let(ColorStateList::valueOf)
    }

    private var coloured = false
    private var chose: () -> Unit = {}

    private fun says(app: App?) = if (app == null) "Choose an AI app" else "Open ${app.name}"

    private fun menu() {
        val menu = WindowInspector.getGlobalWindowViews().firstOrNull { it !== activity.window.decorView && it.named("app_menu_list") != null } ?: return
        val app = choice.app
        val any = choice.any
        val says = says(app)
        var small: View? = null
        var height = 0
        val size = Look(activity).dp(24)
        val icon = app?.let { runCatching { choice.icon(it) }.getOrNull() }
            ?.let { icon -> oneColour(icon)?.let { Sized(it, size, 108f / 60) } ?: Sized(icon, size, 1f, tinted = false) }
        val open = View.OnClickListener {
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) menu.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_BACK))
            press()
        }
        // Each time, since the browser can fill in the same line again. The list also uses its lines for other items,
        // and then only puts back what it set itself. So nothing goes on here that wasn't there.
        fun line() {
            val line = menu.named("glic_menu_id")
            // The browser never sets these, so it wouldn't put them back for the next item in this line.
            small?.takeIf { it !== line }?.let {
                it.alpha = 1f
                it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                it.layoutParams = it.layoutParams.apply { this.height = height }
                small = null
            }
            if (line == null) return
            if (!any) {
                // The list would leave room for a line that's gone, and gives one of no height its usual one. So it's a pixel.
                if (small == null) { small = line; height = line.layoutParams.height }
                if (line.layoutParams.height != 1) line.layoutParams = line.layoutParams.apply { this.height = 1 }
                line.alpha = 0f
                line.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                line.setOnTouchListener(null)
                line.setOnClickListener(null)
                line.isClickable = false // the browser's own click listener on the next item changes that back
                return
            }
            val text = line.named("menu_item_text") as? TextView ?: return
            if (text.text.toString() != says) text.text = says
            for (view in listOf(line, text)) if (view.contentDescription != null && view.contentDescription != says) view.contentDescription = says
            (line.named("menu_item_icon") as? ImageView)?.let { if (icon != null && it.drawable !== icon) it.setImageDrawable(icon) }
            line.setOnClickListener(open)
            // The browser's own takes the clicks of a mouse before the one above.
            line.setOnTouchListener(null)
        }
        line()
        menu.viewTreeObserver.addOnPreDrawListener { careful { line() }; true }
    }

    /** Only the one for Gemini: Chromium can put other things in this place. */
    private fun theirs(): ImageView? = (activity.window.decorView.named("extra_button") as? ImageView)
        ?.takeIf { it.parent is FrameLayout && "Gemini" in (it.contentDescription ?: "") }

    private fun oneColour(icon: Drawable) = if (Build.VERSION.SDK_INT >= 33) (icon as? AdaptiveIconDrawable)?.monochrome else null

    private fun press() {
        val intent = choice.app?.let(choice::open) ?: return pick()
        try {
            activity.startActivity(intent)
        } catch (e: RuntimeException) { // it's gone, or doesn't let others open it
            pick()
        }
    }

    /** [then] is called once one is chosen. */
    fun pick(then: () -> Unit = {}) {
        chose = then
        val look = Look(activity)
        val known = choice.known()
        sheet?.dismiss()
        sheet = Dialog(activity).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setTitle("Which app should this button open?")
            if (known.isEmpty()) setContentView(every(look, this, null)) else setContentView(first(look, this, known))
            window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                setDimAmount(.6f)
                setGravity(Gravity.BOTTOM)
                setLayout(minOf(activity.window.decorView.width, look.dp(560)), ViewGroup.LayoutParams.WRAP_CONTENT)
                navigationBarColor = Color.TRANSPARENT
                // Down to the screen's edge, behind the system's own buttons.
                if (Build.VERSION.SDK_INT >= 30) {
                    setDecorFitsSystemWindows(false)
                    attributes = attributes.apply { fitInsetsTypes = 0 }
                }
            }
            show()
        }
    }

    private fun first(look: Look, dialog: Dialog, known: List<App>): View = plate(look).apply {
        addView(look.title("Which app should this button open?"), margins(look, 4, 0, 4, 16))
        addView(ScrollView(activity).apply {
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = look.well(18)
                clipToOutline = true
                val now = choice.app?.id
                for (app in known) { addView(row(look, app, app.id == now) { chosen(dialog, app) }); addView(look.cut()) }
                addView(line(look, "Another app", Glyph(look.dim, look.dp(24), DOTS), Glyph(look.dim, look.dp(20), NEXT)) {
                    dialog.setContentView(every(look, dialog, known))
                })
            })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(look.text("This is the app the button opens. The AI that can use your tabs is the one linked in Rouse Context.", 15), margins(look, 6, 16, 6, 0))
    }

    /** [known] is where Back leads, or null if this is the first thing shown. */
    private fun every(look: Look, dialog: Dialog, known: List<App>?): View = plate(look).apply {
        addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            if (known != null) addView(ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER
                setImageDrawable(Glyph(look.ink, look.dp(24), BACK))
                contentDescription = "Back"
                background = RippleDrawable(ColorStateList.valueOf(0x33808080), null, null)
                setOnClickListener { dialog.setContentView(first(look, dialog, known)) }
            }, LinearLayout.LayoutParams(look.dp(48), look.dp(48)))
            addView(look.title(if (known == null) "Which app should this button open?" else "Every app"))
        }, margins(look, if (known == null) 4 else -8, 0, 4, 8))
        val apps = choice.every()
        val now = choice.app?.id
        addView(ListView(activity).apply {
            background = look.well(18)
            clipToOutline = true
            divider = look.cut().background
            dividerHeight = look.dp(1)
            adapter = object : BaseAdapter() {
                override fun getCount() = apps.size
                override fun getItem(at: Int) = apps[at]
                override fun getItemId(at: Int) = at.toLong()
                override fun getView(at: Int, old: View?, parent: ViewGroup) = row(look, apps[at], apps[at].id == now) { chosen(dialog, apps[at]) }
            }
            now?.let { id -> setSelection((apps.indexOfFirst { it.id == id } - 2).coerceAtLeast(0)) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, look.dp(470), 1f))
        if (known == null) addView(look.text("The AI that can use your tabs is the one linked in Rouse Context.", 15), margins(look, 6, 16, 6, 0))
    }

    private fun chosen(dialog: Dialog, app: App) {
        choice.choose(app)
        refresh()
        activity.window.decorView.invalidate()
        dialog.dismiss()
        chose()
    }

    private fun plate(look: Look) = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        background = look.sheet(26)
        val side = look.dp(20)
        setPadding(side, look.dp(26), side, look.dp(30))
        setOnApplyWindowInsetsListener { v, insets ->
            val below = if (Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.systemBars()).bottom else 0
            v.setPadding(side, look.dp(26), side, look.dp(30) + below)
            insets
        }
    }

    private fun row(look: Look, app: App, on: Boolean, press: () -> Unit) =
        line(look, app.name, Sized(runCatching { choice.icon(app) }.getOrDefault(ColorDrawable(look.dim)), look.dp(40), 1f), look.dot(on), press).apply {
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = "android.widget.RadioButton"
                    info.isCheckable = true
                    info.isChecked = on
                }
            }
        }

    private fun line(look: Look, name: String, icon: Drawable, end: Drawable, press: () -> Unit) = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = look.dp(62)
        setPadding(look.dp(18), look.dp(9), look.dp(18), look.dp(9))
        background = RippleDrawable(ColorStateList.valueOf(0x33808080), null, ColorDrawable(Color.WHITE))
        addView(ImageView(activity).apply { setImageDrawable(icon); scaleType = ImageView.ScaleType.CENTER }, LinearLayout.LayoutParams(look.dp(40), look.dp(40)))
        addView(look.text(name, 17).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", 0) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = look.dp(16); marginEnd = look.dp(12) })
        addView(ImageView(activity).apply { setImageDrawable(end) })
        setOnClickListener { press() }
    }

    private fun margins(look: Look, left: Int, top: Int, right: Int, bottom: Int) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(look.dp(left), look.dp(top), look.dp(right), look.dp(bottom)) }

    private companion object {
        const val BACK = "M20,12H5M11,5l-7,7l7,7"
        const val NEXT = "M9,5l7,7l-7,7"
        const val DOTS = "M12,5h.01M12,12h.01M12,19h.01"
    }
}

/** [inner] at a fixed size. [zoom] cuts off the empty rim of an icon's layer. One that isn't [tinted] keeps its own colours. */
internal class Sized(private val inner: Drawable, private val size: Int, private val zoom: Float, private val tinted: Boolean = true) : Drawable() {
    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size
    override fun draw(canvas: Canvas) {
        val half = (size * zoom / 2).toInt()
        val b = bounds
        inner.setBounds(b.centerX() - half, b.centerY() - half, b.centerX() + half, b.centerY() + half)
        inner.draw(canvas)
    }
    override fun setTintList(tint: ColorStateList?) { if (tinted) inner.setTintList(tint) }
    // Without the view's state, a list of colours gives the one for a view that's off.
    override fun isStateful() = inner.isStateful
    override fun onStateChange(state: IntArray) = inner.setState(state)
    override fun setAlpha(alpha: Int) { inner.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { if (tinted) inner.colorFilter = filter }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
