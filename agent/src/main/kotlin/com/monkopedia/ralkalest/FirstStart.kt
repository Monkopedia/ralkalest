package com.monkopedia.ralkalest

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup

/**
 * Shows the onboarding once, to someone new as well as someone who just updated, over the browser's own window. That
 * window starts as always underneath, so the AI's tools work meanwhile, with a plain cover on it until we're done.
 *
 * Only a start from the home screen brings it up. A link, a notification or a shortcut goes where it leads, and the
 * onboarding waits for the next normal start, also if it was already open.
 *
 * If the app ends twice while the onboarding is in front, the browser opens without it. See [Tries].
 */
internal class FirstStart(private val activity: Activity) : Application.ActivityLifecycleCallbacks {
    private val answers = Answers(activity)
    private var seen: Intent? = null
    private var wanted = false
    private var resumed = false
    private var cover: View? = null

    /** Ends with the window. Called before its first frame. */
    fun start() { if (!answers.complete) activity.registerActivityLifecycleCallbacks(this) }

    /** Before the window is drawn, and after the browser got the intent it was opened with. */
    override fun onActivityResumed(a: Activity) {
        resumed = true
        runCatching {
            if (a.intent !== seen) { seen = a.intent; wanted = a.intent.normal() }
            wanted = wanted && answers.due()
            if (answers.complete || !wanted) return uncover()
            answers.begin()
            hush()
            cover()
            if (OnboardingActivity.fault != "drop") a.startActivity(Intent(a, OnboardingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION))
            // Android can drop a start without a word. Then this window stays the one in front.
            cover?.removeCallbacks(late)
            cover?.postDelayed(late, LATE_MS)
        }.onFailure { Log.w(Agent.TAG, "no onboarding", it); uncover() }
    }

    private val late = Runnable { if (resumed && !OnboardingActivity.showing) { Log.w(Agent.TAG, "the onboarding didn't come up"); answers.dropped(); wanted = false; uncover() } }

    private fun Intent?.normal() = this != null && action == Intent.ACTION_MAIN && hasCategory(Intent.CATEGORY_LAUNCHER)

    /**
     * From the third start on, the browser asks to be the default one, and that would come on top of our own questions. It
     * counts a start only after this, so it begins again once we're done. Its name is the same in every recent Chromium.
     */
    private fun hush() = activity.getSharedPreferences("${activity.packageName}_preferences", Context.MODE_PRIVATE).edit()
        .putInt("Chrome.DefaultBrowserPromo.SessionCount", 0).apply()

    private fun cover() {
        if (cover != null) return
        cover = View(activity).apply {
            setBackgroundColor(Look(activity).ground)
            elevation = 1000f
            isClickable = true // so nothing reaches the browser
        }.also { (activity.window.decorView as ViewGroup).addView(it, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) }
    }

    private fun uncover() {
        cover?.let { it.removeCallbacks(late); (it.parent as? ViewGroup)?.removeView(it) }
        cover = null
        if (answers.complete) activity.unregisterActivityLifecycleCallbacks(this)
    }

    override fun onActivityCreated(a: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(a: Activity) = Unit
    override fun onActivityPaused(a: Activity) { resumed = false }
    override fun onActivityStopped(a: Activity) = Unit
    override fun onActivitySaveInstanceState(a: Activity, out: Bundle) = Unit
    /** Android can keep the window for the browser's next activity. */
    override fun onActivityDestroyed(a: Activity) = uncover()

    private companion object {
        const val LATE_MS = 3_000L
    }
}
