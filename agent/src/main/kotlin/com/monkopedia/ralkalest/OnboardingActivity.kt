package com.monkopedia.ralkalest

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.monkopedia.ralkalest.Onboarding.Step

/** What the person answered in the onboarding. Null for someone who never saw it, and then the browser behaves as before. */
internal class Answers(private val context: Context) {
    private val kept = context.getSharedPreferences("ralkalest", Context.MODE_PRIVATE)

    val use: Use? get() = kept.getString("use", null)?.let { s -> Use.entries.firstOrNull { it.name == s } }
    val tell: Tell? get() = kept.getString("tell", null)?.let { s -> Tell.entries.firstOrNull { it.name == s } }

    /** Where they left off, if they did. */
    var at: Onboarding
        get() = Onboarding.at(kept.getString("onboarding", null), use, tell)
        set(it) = kept.edit().putString("onboarding", it.place()).putString("use", it.use?.name).putString("tell", it.tell?.name).apply()

    /** Whether they came to the end of it, once. Chromium's own marks don't say who is new. */
    val complete: Boolean get() = kept.getBoolean("onboarded", false)

    fun done() = kept.edit().putBoolean("onboarded", true).remove("onboarding").apply()

    /** Whether the onboarding may come up. See [Tries]. */
    fun due() = before().due(System.currentTimeMillis(), version())

    /** It comes to the front. Whatever ends the app from here on, a fault in it or not, leaves this on the disk as a miss. */
    fun begin() { if (!front) { front = true; keep(before().next(System.currentTimeMillis(), version())).commit() } }

    /** The person left it. Earlier misses still count, since the fault may be in something they haven't pressed this time. */
    fun left() { front = false; keep(before()).apply() }

    /** Android didn't show it, which stays a miss. */
    fun dropped() { front = false; before = null }

    private fun before() = before ?: Tries(kept.getInt("missed", 0), kept.getLong("tried", 0), kept.getLong("version", 0)).also { before = it }
    private fun keep(it: Tries) = kept.edit().putInt("missed", it.missed).putLong("tried", it.at).putLong("version", it.version)
    private fun version() = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime

    private companion object {
        var before: Tries? = null
        var front = false
    }
}

/**
 * The first thing a person sees. It lies over the browser's window, which [FirstStart] covers meanwhile: that decides
 * when to show this, and uncovers the browser once the answers are in.
 */
class OnboardingActivity : Activity() {
    private lateinit var look: Look
    private lateinit var answers: Answers
    private lateinit var root: FrameLayout
    private var now = Onboarding()
    private var picture: FrameLayout? = null
    private var go: TextView? = null

    override fun onCreate(state: Bundle?) {
        // Whatever theme the manifest has for this.
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar)
        super.onCreate(state)
        fault("create")
        answers = Answers(this)
        now = answers.at
        root = FrameLayout(this)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        // The ground goes on beside the camera when the phone is on its side.
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        root.setOnApplyWindowInsetsListener { v, insets ->
            val hole = insets.displayCutout
            v.setPadding(
                maxOf(insets.systemWindowInsetLeft, hole?.safeInsetLeft ?: 0), maxOf(insets.systemWindowInsetTop, hole?.safeInsetTop ?: 0),
                maxOf(insets.systemWindowInsetRight, hole?.safeInsetRight ?: 0), maxOf(insets.systemWindowInsetBottom, hole?.safeInsetBottom ?: 0)
            )
            insets
        }
        setContentView(root)
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(0) { back() }
        paint()
        light = TiltLight(window.decorView) { look.light(it) }.also { it.start() }
    }

    private var light: TiltLight? = null
    override fun onUserInteraction() { super.onUserInteraction(); light?.touched() }
    override fun onDestroy() { super.onDestroy(); light?.stop() }

    /** Turning, dark and light: the manifest says that we deal with these ourselves. */
    override fun onConfigurationChanged(new: Configuration) {
        super.onConfigurationChanged(new)
        paint()
    }

    private fun paint() {
        look = Look(this)
        light?.let { look.light(it.at) }
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        @Suppress("DEPRECATION")
        window.apply { statusBarColor = Color.TRANSPARENT; navigationBarColor = Color.TRANSPARENT }
        if (Build.VERSION.SDK_INT >= 30) {
            val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (night) 0 else light, light)
        }
        show()
    }

    private fun go(to: Onboarding) {
        now = to
        answers.at = to
        show()
    }

    private fun next() = go(now.next())

    private fun back() {
        val to = now.back()
        if (to == null) moveTaskToBack(true) else go(to)
    }

    @Deprecated("Deprecated in Java") override fun onBackPressed() = back()

    override fun onStart() { super.onStart(); started++; answers.begin() }
    override fun onStop() { super.onStop(); if (--started == 0) answers.left() }

    override fun onResume() {
        super.onResume()
        // They may have been in Android's settings, or have installed the app that was missing.
        if (now.step == Step.DENIED && allowed()) go(now.copy(tell = Tell.NOTIFY).next()) else if (now.step == Step.CONNECT) show()
    }

    // ---- what it does ----

    private fun allowed() = getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    private fun told() {
        when {
            now.tell != Tell.NOTIFY || allowed() -> next()
            Build.VERSION.SDK_INT >= 33 -> requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), ASK)
            else -> go(now.denied())
        }
    }

    override fun onRequestPermissionsResult(code: Int, asked: Array<out String>, said: IntArray) {
        // Empty if the question was cut short, and then they can press the button again.
        if (code != ASK || said.isEmpty() || now.step != Step.TELL) return
        if (said[0] == PackageManager.PERMISSION_GRANTED && allowed()) next() else go(now.denied())
    }

    private fun rouse() = packageManager.getLaunchIntentForPackage(ROUSE)

    private fun connect() {
        val app = rouse() ?: return show()
        now = now.copy(later = false)
        next()
        startActivity(app)
    }

    /** In their F-Droid app, or else on its page in another browser. This one can't open a page before we're done here. */
    private fun get() {
        store()?.let {
            try {
                return startActivity(it)
            } catch (e: ActivityNotFoundException) {
                Log.w(Agent.TAG, "no F-Droid app after all", e)
            }
        }
        val page = Intent(Intent.ACTION_VIEW, Uri.parse(ROUSE_PAGE)).addCategory(Intent.CATEGORY_BROWSABLE)
        val theirs = packageManager.resolveActivity(page, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val other = if (theirs != null && theirs != packageName) page else
            packageManager.queryIntentActivities(page, PackageManager.MATCH_ALL).map { it.activityInfo.packageName }
                .firstOrNull { it != packageName }?.let { Intent(page).setPackage(it) }
        try {
            if (other != null) return startActivity(other)
        } catch (e: ActivityNotFoundException) {
            Log.w(Agent.TAG, "no other browser after all", e)
        }
        go(now.copy(later = true).next())
        leave(page.data)
    }

    /** An app that takes F-Droid's pages and not just any page, as a browser does. Chromium may already see every app. */
    private fun store(): Intent? {
        fun takes(page: String) = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, Uri.parse(page)).addCategory(Intent.CATEGORY_BROWSABLE), PackageManager.MATCH_ALL
        ).map { it.activityInfo.packageName }
        val app = (takes(ROUSE_FDROID) - takes("https://example.com/").toSet() - packageName - PLAY).firstOrNull() ?: return null
        return Intent(Intent.ACTION_VIEW, Uri.parse(ROUSE_FDROID)).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(app)
    }

    private fun default() {
        val roles = getSystemService(RoleManager::class.java)
        if (!roles.isRoleAvailable(RoleManager.ROLE_BROWSER) || roles.isRoleHeld(RoleManager.ROLE_BROWSER)) return leave()
        @Suppress("DEPRECATION")
        startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER), ROLE)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) { if (code == ROLE) leave() }

    /** The answers are in, and the person goes on to the browser, and to [page] if there is one. */
    private fun leave(page: Uri? = null) {
        answers.done()
        // It's underneath, unless Android put only this back after it stopped the app.
        if (page != null || isTaskRoot) startActivity(Intent(if (page != null) Intent.ACTION_VIEW else null, page)
            .setClassName(this, "org.chromium.chrome.browser.ChromeTabbedActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    // ---- what it looks like ----

    private fun show() {
        if (now.step == Step.TELL) fault("later")
        picture = null
        go = null
        val page = when (now.step) {
            Step.WELCOME -> welcome()
            Step.USE -> question("What will you use Ralkalest for?", null, 1, now.use, listOf(
                Option(Use.AI, "Just AI control", "Your AI works here. You step in when it needs you."),
                Option(Use.ALL, "All my browsing", "It's your everyday browser, with your AI in it too.")
            ), { use -> go { copy(use = use) } }, ::next) { look.uses(this, now.use) }
            Step.TELL -> question("Tell you when a tab is waiting?", "Sometimes your AI needs you, for a sign-in or a choice.", 2, now.tell, listOf(
                Option(Tell.NOTIFY, "Send a notification", "It says what's needed. Tap it to go to the tab."),
                Option(Tell.SHOW, "Just show it in Ralkalest", "You'll see it the next time you open the app.")
            ), { tell -> go { copy(tell = tell) } }, ::told) { look.tells(this, now.tell) }
            Step.DENIED -> plain("Notifications are off", "Android won't let Ralkalest notify you. When a tab is waiting, you'll see a dot on the tabs button instead.",
                look.waiting(this, 46), "Continue", ::next, "Open Android settings") {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
            Step.CONNECT -> if (rouse() != null) plain("Connect your AI", "Rouse Context links Ralkalest to Claude or another AI. Add Ralkalest there, then come back.",
                look.link(this, true), "Open Rouse Context", ::connect, "Do this later", ::skip)
            else plain("You also need Rouse Context", "It's a separate app that lets your AI reach this browser. It isn't on this phone yet.",
                look.link(this, false), "Get Rouse Context", ::get, "Do this later", ::skip)
            Step.FINISH -> end()
        }
        // Metal only on the first screen, as in the drawings.
        root.background = if (now.step == Step.WELCOME) look.lit(Hero(look.hero, look.ground)) else android.graphics.drawable.ColorDrawable(look.ground)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(look.ground))
        root.removeAllViews()
        root.addView(ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(FrameLayout(context).apply { addView(page, FrameLayout.LayoutParams(minOf(MATCH, resources.displayMetrics.widthPixels), MATCH, Gravity.CENTER_HORIZONTAL).apply {
                // On a wide screen, a column in the middle.
                if (resources.configuration.screenWidthDp > WIDE) width = look.dp(WIDE)
            }) })
        }, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun skip() = go(now.copy(later = true).next())

    /** An answer changes what's on the screen, without making it anew. */
    private fun go(change: Onboarding.() -> Onboarding) {
        now = now.change()
        answers.at = now
    }

    private fun column(vararg bottom: View, fill: LinearLayout.() -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(look.dp(24), look.dp(24), look.dp(24), look.dp(28))
        fill()
        bottom.forEachIndexed { i, it -> addView(it, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = look.dp(if (i == 0) 20 else 6) }) }
    }

    private fun LinearLayout.add(view: View, top: Int = 0, height: Int = WRAP) =
        addView(view, LinearLayout.LayoutParams(MATCH, if (height > 0) look.dp(height) else height).apply { topMargin = look.dp(top) })

    private fun LinearLayout.space() = addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))

    private fun heading(value: String, size: Int = 28) = look.title(value).apply { textSize = size.toFloat() }

    private fun words(value: String, size: Int, color: Int = look.dim) = look.text(value, size, color).apply { setLineSpacing(0f, 1.2f) }

    private fun welcome() = column(look.button("Get started", 54, 17, ::next)) {
        space()
        addView(look.mark(context, 148), LinearLayout.LayoutParams(look.dp(148), look.dp(148)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = look.dp(24) })
        add(heading("Ralkalest", 38).apply { gravity = Gravity.CENTER }, 30)
        add(words("A browser you and your AI share.", 18, look.ink).apply { gravity = Gravity.CENTER }, 12)
        space()
        add(words("Two questions first, so it knows how to behave.", 16).apply { gravity = Gravity.CENTER }, 24)
    }

    private fun bar(number: Int?) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(ImageView(context).apply {
            setImageDrawable(Glyph(look.ink, look.dp(24), "M20,12H4M10,6l-6,6l6,6"))
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = "Back"
            background = RippleDrawable(ColorStateList.valueOf(0x33808080), null, null)
            setOnClickListener { back() }
            accessibilityDelegate = speaks("android.widget.Button")
        }, LinearLayout.LayoutParams(look.dp(48), look.dp(48)).apply { marginStart = look.dp(-12); marginEnd = look.dp(4) })
        if (number != null) addView(LinearLayout(context).apply {
            contentDescription = "Question $number of $QUESTIONS"
            for (i in 1..QUESTIONS) addView(View(context).apply {
                background = GradientDrawable().apply { cornerRadius = look.dp(3).toFloat(); setColor(if (i <= number) Look.TEAL else look.off) }
            }, LinearLayout.LayoutParams(0, look.dp(5), 1f).apply { if (i > 1) marginStart = look.dp(6) })
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
    }

    private class Option<T>(val answer: T, val name: String, val says: String)

    private fun <T> question(title: String, under: String?, number: Int, chosen: T?, options: List<Option<T>>, choose: (T) -> Unit, then: () -> Unit, draw: () -> View): View {
        val button = look.button("Continue", 54, 17, then)
        button.usable(chosen != null)
        return column(button) {
            add(bar(number))
            add(heading(title), 14)
            if (under != null) add(words(under, 16), 8)
            val art = FrameLayout(context).apply {
                background = look.well(18)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                addView(draw(), FrameLayout.LayoutParams(MATCH, MATCH))
            }
            add(art, 18, 148)
            val lines = mutableListOf<Pair<T, View>>()
            fun mark(answer: T?) { for ((it, line) in lines) select(line, it == answer) }
            options.forEachIndexed { i, option ->
                val line = choice(option.name, option.says) {
                    fault("button")
                    choose(option.answer)
                    mark(option.answer)
                    art.removeAllViews()
                    art.addView(draw(), FrameLayout.LayoutParams(MATCH, MATCH))
                    button.usable(true)
                }
                lines += option.answer to line
                add(line, if (i == 0) 18 else 12)
            }
            mark(chosen)
            space()
        }
    }

    /** The disabled state: flat and grey. */
    private fun TextView.usable(on: Boolean) {
        if (isEnabled == on && tag == null) return
        if (tag == null) tag = background
        isEnabled = on
        background = if (on) tag as android.graphics.drawable.Drawable else GradientDrawable().apply { cornerRadius = look.dp(27).toFloat(); setColor(look.off) }
        setTextColor(if (on) 0xff0b1f1d.toInt() else look.dim)
        elevation = if (on) look.dp(2).toFloat() else 0f
    }

    private fun choice(name: String, says: String, press: () -> Unit) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(look.dp(18), look.dp(15), look.dp(16), look.dp(16))
        background = RippleDrawable(ColorStateList.valueOf(0x33808080), look.plate(18), null)
        elevation = look.dp(2).toFloat()
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(look.text(name, 17).apply { typeface = MEDIUM })
            addView(words(says, 15))
        }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = look.dp(14) })
        addView(ImageView(context), LinearLayout.LayoutParams(look.dp(24), look.dp(24)))
        setOnClickListener { press() }
        accessibilityDelegate = speaks("android.widget.RadioButton")
    }

    private fun select(line: View, on: Boolean) {
        line.isSelected = on
        line.foreground = if (on) GradientDrawable().apply { cornerRadius = look.dp(18).toFloat(); setStroke(look.dp(2), Look.TEAL) } else null
        ((line as ViewGroup).getChildAt(1) as ImageView).setImageDrawable(look.dot(on))
    }

    private fun speaks(kind: String) = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = kind
            if (!kind.endsWith("RadioButton")) return
            info.isCheckable = true
            info.isChecked = host.isSelected
            info.isSelected = false
        }
    }

    private fun plain(title: String, says: String, art: View, go: String, press: () -> Unit, other: String, otherwise: () -> Unit) =
        column(look.button(go, 54, 17, press), look.link(other, otherwise)) {
            add(bar(null))
            space()
            add(FrameLayout(context).apply {
                background = look.well(18)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                addView(art, FrameLayout.LayoutParams(MATCH, MATCH))
            }, 12, 168)
            add(heading(title), 30)
            add(words(says, 17), 14)
            space()
        }

    private fun end(): View {
        val all = now.use != Use.AI
        val start = look.button(if (all) "Start browsing" else "Done", 54, 17) { leave() }
        return column(*if (all) arrayOf(start, look.link("Make this my default browser", ::default)) else arrayOf(start)) {
            add(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(look.mark(context, 64).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(look.dp(64), look.dp(64)))
                addView(heading("You're all set"), LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = look.dp(16) })
            }, 36)
            add(row("Used for", if (all) "All my browsing" else "Just AI control", true) { go(now.edit(Step.USE)) }, 24)
            add(row("When a tab is waiting", if (now.tell == Tell.NOTIFY) "Send a notification" else "Just show it in Ralkalest", false) { go(now.edit(Step.TELL)) }, 2)
            add(words(if (now.later) "Your AI isn't connected yet." else "To try it, ask your AI: “Open Wikipedia in Ralkalest.”", 15, look.ink).apply { setPadding(look.dp(6), 0, look.dp(6), 0) }, 18)
            space()
        }
    }

    private fun row(name: String, value: String, first: Boolean, press: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = look.dp(66)
        setPadding(look.dp(18), look.dp(9), look.dp(48), look.dp(9))
        background = RippleDrawable(ColorStateList.valueOf(0x33808080), look.part(first, !first, true), null)
        addView(look.text(name, 16).apply { typeface = MEDIUM })
        addView(look.text(value, 14, look.dim))
        setOnClickListener { press() }
        accessibilityDelegate = speaks("android.widget.Button")
    }

    companion object {
        /** Whether it lies over the browser. Android can start a new one before it stops the old. */
        val showing get() = started > 0
        @Volatile private var started = 0

        /** What should go wrong. Only the harness sets it, which only test builds have. */
        var fault: String? = null
        private fun fault(where: String) { if (fault == where) throw NoSuchMethodError("a fault for the tests") }

        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val WIDE = 480
        private const val QUESTIONS = 2
        private const val ASK = 1
        private const val ROLE = 2
        private const val ROUSE = "com.rousecontext"
        private const val ROUSE_FDROID = "https://f-droid.org/packages/$ROUSE/"
        private const val PLAY = "com.android.vending"
        private const val ROUSE_PAGE = "https://github.com/Monkopedia/rouse-context/releases/latest"
        private val MEDIUM: android.graphics.Typeface = android.graphics.Typeface.create("sans-serif-medium", 0)
    }
}

/** Ralkalest's icon, as a round thing that lies on the metal. */
internal fun Look.mark(context: Context, size: Int) = ImageView(context).apply {
    setImageBitmap(disc)
    contentDescription = "Ralkalest icon"
    elevation = dp(if (size > 100) 10 else if (size > 60) 4 else 0).toFloat()
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) = outline.setOval(0, 0, view.width, view.height)
    }
}
