package com.monkopedia.ralkalest

import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * What the person sees in the browser while a tab waits for them: a dialog with what to do when they come to that
 * tab, and a bar at the bottom of it with a button to hand it back.
 */
class TurnBar private constructor(private val activity: Activity) : Application.ActivityLifecycleCallbacks {
    private val agent = Agent.get(activity)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate +
        // Without the bar there's still the notification. Without this, the browser would crash.
        CoroutineExceptionHandler { _, e -> Log.w(Agent.TAG, "no bar for the person's turn", e); runCatching { hide() } })

    /** Looked up late: while the browser starts, it puts another view in this place. */
    private val content: FrameLayout by lazy { activity.findViewById(android.R.id.content) }
    private var look = Look(activity)
    private var bar: View? = null
    private var dialog: Dialog? = null
    private var resumed = true

    /** The browser's own bar at the bottom, which slides away as the page scrolls. */
    private val bottom: View? get() = content.named("bottom_app_bar_container") ?: content.named("bottom_controls_wrapper")
    private val follow = ViewTreeObserver.OnPreDrawListener { place(); true }

    private fun start() {
        activity.registerActivityLifecycleCallbacks(this)
        bars += this
        assistant.start()
        FirstStart(activity).start()
        waiting.start()
        scope.launch {
            agent.turn.current.collectLatest { turn ->
                hide()
                waiting.refresh()
                while (turn != null) {
                    // If it goes wrong once, it's tried again, and later turns still get their bar.
                    runCatching {
                        if (visible() && runCatching { agent.browser.showing() }.getOrDefault(false) && visible()) show(turn) else hide()
                    }.onFailure { Log.w(Agent.TAG, "no bar for the person's turn", it); runCatching { hide() } }
                    delay(LOOK_MS)
                }
            }
        }
    }

    /** Whether the person is looking at a page: not at another app, nor at the list of tabs. */
    private fun visible() = resumed && content.windowVisibility == View.VISIBLE && content.named(LIST_OF_TABS)?.isShown != true

    private fun show(turn: Turn.Request) {
        if (bar == null) {
            bar = build().also {
                content.addView(it, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                    setMargins(look.dp(12), 0, look.dp(12), look.dp(12))
                })
                content.viewTreeObserver.addOnPreDrawListener(follow)
            }
        }
        // Until they've answered it, and then not again this turn, also if Android rebuilds the window meanwhile.
        if (!turn.told && dialog == null) instruct(turn)
    }

    private fun hide() {
        dialog?.dismiss()
        dialog = null
        bar?.let { content.viewTreeObserver.removeOnPreDrawListener(follow); content.removeView(it) }
        bar = null
    }

    private fun build(): View = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = look.dp(60)
        setPadding(look.dp(16), look.dp(8), look.dp(8), look.dp(8))
        background = look.plate(18)
        elevation = look.dp(6).toFloat()
        isClickable = true // so a tap beside the button doesn't reach the page
        addView(View(activity).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(CORAL) } },
            LinearLayout.LayoutParams(look.dp(10), look.dp(10)).apply { marginEnd = look.dp(10) })
        addView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = look.dp(48)
            gravity = Gravity.CENTER_VERTICAL
            addView(look.text("Your turn", 16).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", 0) })
            addView(look.text("Show instructions", 15, look.dim))
            setOnClickListener { agent.turn.current.value?.let(::instruct) }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(look.button("Hand back", 44, 15) { agent.handBack() }.apply { setPadding(look.dp(18), 0, look.dp(18), 0) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = look.dp(10) })
    }

    /** Keeps the bar just above the browser's own, or above the system's when that has slid away. */
    private fun place() {
        val bar = bar ?: return
        val insets = content.rootWindowInsets ?: return
        // While they type, it would cover the page's fields.
        val typing = if (android.os.Build.VERSION.SDK_INT >= 30) insets.isVisible(WindowInsets.Type.ime()) else false
        bar.visibility = if (typing) View.INVISIBLE else View.VISIBLE
        val at = IntArray(2).also(content::getLocationInWindow)
        val floor = at[1] + content.height - insets.systemWindowInsetBottom
        val theirs = bottom?.takeIf { it.isShown && it.height > 0 }?.let { IntArray(2).also(it::getLocationInWindow)[1] } ?: floor
        val lift = (at[1] + content.height - minOf(floor, theirs)).coerceAtLeast(0).toFloat()
        if (bar.translationY != -lift) bar.translationY = -lift
        // Sideways, the browser keeps clear of the camera and the system's buttons, and so does this.
        val page = content.named("coordinator") ?: content
        val left = IntArray(2).also(page::getLocationInWindow)[0] - at[0] + look.dp(12)
        val right = content.width - (left - look.dp(12)) - page.width + look.dp(12)
        val margins = bar.layoutParams as FrameLayout.LayoutParams
        if (margins.leftMargin != left || margins.rightMargin != right) {
            margins.leftMargin = left; margins.rightMargin = right
            bar.post { bar.requestLayout() }
        }
    }

    private fun instruct(turn: Turn.Request) {
        dialog?.dismiss()
        val title = "${turn.from ?: "Your AI"} needs you"
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(look.dp(22), look.dp(26), look.dp(22), look.dp(14))
            background = look.plate(26)
            addView(look.title(title))
        }
        dialog = Dialog(activity).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            val full = ViewGroup.LayoutParams.MATCH_PARENT
            val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
            // It scrolls if it's long, and the buttons stay in view.
            box.addView(ScrollView(activity).apply { addView(look.text("“${turn.message}”", 17, look.dim).apply { setLineSpacing(0f, 1.2f) }) },
                LinearLayout.LayoutParams(full, wrap, 1f).apply { topMargin = look.dp(12); bottomMargin = look.dp(22) })
            box.addView(look.button("OK", 54, 17) { cancel() }, LinearLayout.LayoutParams(full, wrap))
            box.addView(look.link("Hand back without doing it") { agent.handBack(undone = true) }, LinearLayout.LayoutParams(full, wrap).apply { topMargin = look.dp(4) })
            setContentView(box)
            window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                setDimAmount(.6f)
                setTitle(title)
                // The name the system lists the window under, which the tests look for, so without the AI's own.
                attributes = attributes.apply { this.title = "Your AI needs you" }
                val room = Rect().also(content::getWindowVisibleDisplayFrame)
                setLayout(minOf(room.width() - look.dp(48), look.dp(420)), wrap)
            }
            // By OK, Back or a tap beside it, but not when we put it away ourselves.
            setOnCancelListener { turn.told = true; dialog = null }
            show()
        }
    }

    override fun onActivityDestroyed(a: Activity) {
        if (a !== activity) return
        bars -= this
        hide()
        assistant.stop()
        waiting.stop()
        scope.cancel()
    }
    override fun onActivityCreated(a: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(a: Activity) = Unit
    override fun onActivityResumed(a: Activity) {
        resumed = true
        assistant.refresh()
        // Light or dark may have changed without the window being rebuilt.
        if (night(a) != night) { night = night(a); look = Look(a); hide() }
    }
    private var night = night(activity)
    private val assistant = Assistant(activity)
    private val waiting = Waiting(activity, agent.turn)
    private fun night(a: Activity) = a.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    override fun onActivityPaused(a: Activity) { resumed = false }
    override fun onActivityStopped(a: Activity) = Unit
    override fun onActivitySaveInstanceState(a: Activity, out: Bundle) = Unit

    companion object {
        private const val LOOK_MS = 600L
        private const val CORAL = 0xffe8737d.toInt()

        /** The browser's list of tabs, which covers the page in the same window. */
        private const val LIST_OF_TABS = "tab_switcher_view_holder"

        private val bars = mutableListOf<TurnBar>()

        /** Called by the boot dex once the browser has made its window, and before that's drawn. */
        @JvmStatic
        fun attach(activity: Activity) {
            if (activity.isDestroyed || activity.isFinishing) return
            runCatching { TurnBar(activity).start() }.onFailure { Log.w(Agent.TAG, "no bar for the person's turn", it) }
        }

        /** Called by the boot dex when the browser's menu opens, with a view in it. */
        @JvmStatic
        fun menu(mark: View) {
            val owner = generateSequence(mark.context) { (it as? ContextWrapper)?.baseContext }.firstOrNull { it is Activity }
            bars.firstOrNull { it.activity === owner }?.assistant?.menu(mark.rootView)
        }
    }
}

/**
 * Does [work] before each frame of [root]'s window. If that moves things, the frame waits until they're in place, or
 * the browser's own look would show in it. Not for long, in case it never comes to rest.
 */
internal class BeforeFrame(private val root: View, private val work: () -> Unit) : ViewTreeObserver.OnPreDrawListener {
    private var waited = 0
    override fun onPreDraw(): Boolean {
        work()
        if (!root.isLayoutRequested) { waited = 0; return true }
        return waited++ >= 5
    }
}

private val ids = HashMap<String, Int>()

/** The view with this id's name. Its number changes with every Chromium, and looking it up is slow, so that's done once. */
internal fun View.named(name: String): View? {
    val id = ids.getOrPut(name) { resources.getIdentifier(name, "id", context.packageName) }
    return if (id == 0) null else findViewById(id)
}
