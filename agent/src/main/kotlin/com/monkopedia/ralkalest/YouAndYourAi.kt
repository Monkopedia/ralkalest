package com.monkopedia.ralkalest

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

// "You and your AI" in settings. These views know nothing of the browser: they're given what to show, and say what was pressed.

/** The page: a line for each question, with the answer so far, and one for the step that can be skipped in the onboarding. */
class YouAndYourAi(context: Context, private val look: Look, private val open: (Question) -> Unit, private val connect: () -> Unit) : LinearLayout(context) {
    init { orientation = VERTICAL }

    /** [rouse] is whether Rouse Context is on the phone. */
    fun show(questions: List<Question>, rouse: Boolean) {
        // The same lines stay, so that whoever is on one with TalkBack stays there.
        if (childCount != questions.size + 1) {
            removeAllViews()
            for (i in questions.indices) addView(settingsLine(context, look, null, i == 0, false), below(if (i == 0) 0 else 2))
            addView(settingsLine(context, look, null, false, true).apply { setOnClickListener { connect() } }, below(2))
        }
        questions.forEachIndexed { i, question ->
            (getChildAt(i) as SettingsLine).apply { say(question.line, question.now); setOnClickListener { open(question) } }
        }
        (getChildAt(questions.size) as SettingsLine).say("Connect your AI", if (rouse) "Opens Rouse Context" else "Rouse Context isn't on this phone yet")
    }

    private fun below(top: Int) = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = look.dp(top) }
}

/** One question, to change its answer. [choose] gets the answer's name, and [android] is for Android's own settings for our notifications. */
class YourAnswer(context: Context, private val look: Look, private val choose: (String) -> Unit, private val android: () -> Unit) : LinearLayout(context) {
    private var shown: Question? = null

    init { orientation = VERTICAL }

    fun show(question: Question) {
        val before = shown
        if (question == before) return
        shown = question
        if (question.name != before?.name) {
            removeAllViews()
            add(look.words(question.asks, 18, look.ink).apply { typeface = MEDIUM; isAccessibilityHeading = true }, 0, 6)
            question.under?.let { add(look.words(it, 16), 4, 6) }
            for (answer in question.answers) add(line(answer), 14)
        }
        for (i in 0 until childCount) (getChildAt(i).tag as? Answer)?.let { select(getChildAt(i) as ViewGroup, it.name == question.chosen) }
        findViewWithTag<View>(OFF)?.let(::removeView)
        if (question.blocked) add(off(), 20)
    }

    private fun add(view: View, top: Int, side: Int = 0) = addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
        topMargin = look.dp(top); marginStart = look.dp(side); marginEnd = look.dp(side)
    })

    private fun line(answer: Answer) = LinearLayout(context).apply {
        tag = answer
        gravity = Gravity.CENTER_VERTICAL
        setPaddingRelative(look.dp(18), look.dp(15), look.dp(16), look.dp(16))
        background = RippleDrawable(ColorStateList.valueOf(0x33808080), look.plate(18), null)
        elevation = look.dp(2).toFloat()
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(look.line(answer.title, 17).apply { typeface = MEDIUM })
            addView(look.words(answer.says, 15))
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = look.dp(14) })
        addView(ImageView(context), LayoutParams(look.dp(24), look.dp(24)))
        setOnClickListener { if (shown?.chosen != answer.name || shown?.blocked == true) choose(answer.name) }
        accessibilityDelegate = object : AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = "android.widget.RadioButton"
                info.isCheckable = true
                info.isChecked = host.isSelected
                info.isSelected = false
            }
        }
    }

    private fun select(line: ViewGroup, on: Boolean) {
        line.isSelected = on
        line.foreground = if (on) GradientDrawable().apply { cornerRadius = look.dp(18).toFloat(); setStroke(look.dp(2), 0xff26a69a.toInt()) } else null
        (line.getChildAt(1) as ImageView).setImageDrawable(look.dot(on))
    }

    /** The onboarding's words for it. */
    private fun off() = LinearLayout(context).apply {
        tag = OFF
        orientation = VERTICAL
        background = look.well(18)
        setPadding(look.dp(18), look.dp(15), look.dp(18), look.dp(4))
        // It comes up after an answer, so it's read out.
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        addView(look.line("Notifications are off", 17).apply { typeface = MEDIUM })
        addView(look.words("Android won't let Ralkalest notify you. When a tab is waiting, you'll see a dot on the tabs button instead.", 15))
        addView(look.link("Open Android settings", android), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    private companion object { const val OFF = "off" }
}

/** A line of a plate that leads on: in the group "Your AI", and on the page behind it. */
class SettingsLine internal constructor(context: Context, private val look: Look, icon: Drawable?, first: Boolean, last: Boolean) : LinearLayout(context) {
    private val name = look.line("", 16).apply { typeface = MEDIUM }
    private val says = look.line("", 14, look.dim)
    /** Null while Android makes this view: with some themes, as in the browser's settings, it asks for the direction of the text before we're there. */
    private val more: ImageView? = ImageView(context).apply { setImageDrawable(Glyph(look.dim, look.dp(20), "M9,5l7,7l-7,7")) }

    init {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = look.dp(68)
        setPaddingRelative(look.dp(18), look.dp(9), look.dp(14), look.dp(9))
        background = RippleDrawable(ColorStateList.valueOf(0x33808080), look.part(first, last, false), null)
        if (icon != null) addView(ImageView(context).apply { setImageDrawable(icon) }, LayoutParams(look.dp(36), look.dp(36)).apply { marginEnd = look.dp(14) })
        addView(LinearLayout(context).apply { orientation = VERTICAL; addView(name); addView(says) }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = look.dp(14) })
        addView(more, LayoutParams(look.dp(20), look.dp(20)))
        accessibilityDelegate = button()
    }

    fun say(name: String, says: String) { this.name.text = name; this.says.text = says }

    override fun onRtlPropertiesChanged(direction: Int) { super.onRtlPropertiesChanged(direction); more?.scaleX = if (direction == LAYOUT_DIRECTION_RTL) -1f else 1f }
}

/** [icon] is for the group "Your AI", where the first line leads here. */
fun settingsLine(context: Context, look: Look, icon: Drawable?, first: Boolean, last: Boolean) = SettingsLine(context, look, icon, first, last)

/** A screen as settings have it, for a page that isn't in Chromium's own: metal behind, the way back, and the page's name. */
class SettingsFrame(context: Context, private val look: Look, back: () -> Unit) : LinearLayout(context) {
    private val name = look.title("").apply { textSize = 24f; textAlignment = TEXT_ALIGNMENT_VIEW_START }
    private val arrow: ImageView? = ImageView(context).apply {
        setImageDrawable(Glyph(look.ink, look.dp(24), "M20,12H4M10,6l-6,6l6,6"))
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = "Back"
        background = RippleDrawable(ColorStateList.valueOf(0x33808080), null, null)
        setOnClickListener { back() }
        accessibilityDelegate = button()
    }
    private val scroll = ScrollView(context).apply { clipToPadding = false; setPaddingRelative(look.dp(16), look.dp(12), look.dp(16), look.dp(24)) }

    init {
        orientation = VERTICAL
        background = look.lit(Hero(look.hero, look.ground))
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = look.dp(56)
            setPaddingRelative(look.dp(8), look.dp(4), look.dp(16), look.dp(4))
            addView(arrow, LayoutParams(look.dp(48), look.dp(48)))
            addView(name, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = look.dp(4) })
        })
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun show(title: String, page: View) {
        name.text = title
        scroll.removeAllViews()
        scroll.addView(page, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        scroll.scrollTo(0, 0)
    }

    override fun onRtlPropertiesChanged(direction: Int) { super.onRtlPropertiesChanged(direction); arrow?.scaleX = if (direction == LAYOUT_DIRECTION_RTL) -1f else 1f }
}

private val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

private fun Look.words(value: String, size: Int, color: Int = dim): TextView = line(value, size, color).apply { setLineSpacing(0f, 1.2f) }

/** Beside the page's start, also when the text runs the other way than the phone's language. */
private fun Look.line(value: String, size: Int, color: Int = ink): TextView = text(value, size, color).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START }

private fun button() = object : View.AccessibilityDelegate() {
    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        info.className = "android.widget.Button"
    }
}
