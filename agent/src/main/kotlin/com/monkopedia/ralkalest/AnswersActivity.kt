package com.monkopedia.ralkalest

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowInsetsController
import android.view.WindowManager

/**
 * "You and your AI", which the first line of settings opens: what the onboarding asked, to change it, and the way to Rouse
 * Context. It's a screen of our own, so the browser's settings need nothing for it but that line.
 */
class AnswersActivity : Activity() {
    private lateinit var look: Look
    private lateinit var frame: SettingsFrame
    private lateinit var answers: Answers
    private lateinit var rouse: Rouse
    /** The name of the question that's open, or null for the page that lists them. */
    private var open: String? = null
    /** They chose a notification here and Android said no. Until they choose again, that's said, and if they then allow it in Android, it counts. */
    private var refused = false
    private var light: TiltLight? = null
    private var list: YouAndYourAi? = null
    private var answer: YourAnswer? = null

    override fun onCreate(state: Bundle?) {
        // Whatever theme the manifest has for this.
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar)
        super.onCreate(state)
        answers = Answers(this)
        rouse = Rouse(this)
        open = state?.getString("open")
        refused = state?.getBoolean("refused") == true
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(0) { back() }
        paint()
        light = TiltLight(window.decorView) { look.light(it) }.also { it.start() }
    }

    override fun onUserInteraction() { super.onUserInteraction(); light?.touched() }
    override fun onDestroy() { super.onDestroy(); light?.stop() }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("open", open)
        out.putBoolean("refused", refused)
    }

    /** Turning, dark and light, and the size of text: the manifest says that we deal with these ourselves. */
    override fun onConfigurationChanged(new: Configuration) {
        super.onConfigurationChanged(new)
        paint()
    }

    private fun paint() {
        look = Look(this)
        frame = SettingsFrame(this, look, ::back).apply {
            setOnApplyWindowInsetsListener { v, insets ->
                val hole = insets.displayCutout
                v.setPadding(
                    maxOf(insets.systemWindowInsetLeft, hole?.safeInsetLeft ?: 0), maxOf(insets.systemWindowInsetTop, hole?.safeInsetTop ?: 0),
                    maxOf(insets.systemWindowInsetRight, hole?.safeInsetRight ?: 0), maxOf(insets.systemWindowInsetBottom, hole?.safeInsetBottom ?: 0)
                )
                insets
            }
        }
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        @Suppress("DEPRECATION")
        window.apply { statusBarColor = Color.TRANSPARENT; navigationBarColor = Color.TRANSPARENT; setBackgroundDrawable(ColorDrawable(look.ground)) }
        setContentView(frame)  // before the next lines, since the window has no insets controller until then
        if (Build.VERSION.SDK_INT >= 30) {
            val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (night) 0 else light, light)
        }
        light?.let { look.light(it.at) }
        show()
    }

    /** They may have been in Android's settings, or have installed the app that was missing. */
    override fun onResume() {
        super.onResume()
        if (refused && Agent.mayNotify(this)) choose(Question.TELL, Question.NOTIFY) else refresh()
        // Turned on again in Android, which also goes for a tab that waits already.
        Agent.get(this).answered()
    }

    private fun questions() = yourAnswers(answers.use?.name, answers.tell?.name, !Agent.mayNotify(this) && (refused || answers.tell == Tell.NOTIFY))

    private fun show() {
        list = null; answer = null
        val question = questions().firstOrNull { it.name == open }
        title = question?.line ?: "You and your AI"
        if (question != null) frame.show(question.line, YourAnswer(this, look, { choose(question.name, it) }, ::android).also { answer = it })
        else frame.show("You and your AI", YouAndYourAi(this, look, { go(it.name) }, ::connect).also { list = it })
        refresh()
    }

    private fun refresh() {
        list?.show(questions(), rouse.there)
        questions().firstOrNull { it.name == open }?.let { answer?.show(it) }
    }

    private fun go(to: String?) { open = to; refused = false; show() }
    private fun back() = if (open == null) finish() else go(null)
    @Deprecated("Deprecated in Java") override fun onBackPressed() = back()

    private fun choose(question: String, name: String) {
        if (question == Question.USE) answers.use = Use.valueOf(name) else when {
            name != Question.NOTIFY -> tell(Tell.SHOW)
            Agent.mayNotify(this) -> tell(Tell.NOTIFY)
            Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ->
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), ASK)
            else -> tell(Tell.SHOW, refused = true)
        }
        refresh()
    }

    override fun onRequestPermissionsResult(code: Int, asked: Array<out String>, said: IntArray) {
        // Empty if the question was cut short, and then nothing has changed.
        if (code != ASK || said.isEmpty()) return
        if (Agent.mayNotify(this)) tell(Tell.NOTIFY) else tell(Tell.SHOW, refused = true)
        refresh()
    }

    /** As in the onboarding: if Android won't let us notify them, the answer is the other one. */
    private fun tell(tell: Tell, refused: Boolean = false) {
        this.refused = refused
        answers.tell = tell
        Agent.get(this).answered()
    }

    private fun android() = startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))

    /** As in the onboarding, but the browser can show a page by now, so that goes wherever the phone opens links. */
    private fun connect() { if (!rouse.open()) rouse.get { rouse.page } }

    private companion object { const val ASK = 1 }
}
