package com.monkopedia.ralkalest

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log

/** The app that links the browser to the person's AI: whether it's on the phone, and the way to it. Whether an AI is connected there, we can't tell. */
internal class Rouse(private val activity: Activity) {
    private val apps = activity.packageManager

    val there: Boolean get() = app() != null
    private fun app() = apps.getLaunchIntentForPackage(ROUSE)

    /** False if it isn't there after all, or won't open. */
    fun open(): Boolean = first(::app)
    /** Opens its page in their F-Droid app, or else what [page] finds. False if nothing opened. */
    fun get(page: () -> Intent?): Boolean = first(::store, page)

    private fun first(vararg ways: () -> Intent?) = firstToOpen({ Log.w(Agent.TAG, "no way to Rouse Context there", it) },
        *ways.map { way -> { way()?.let(activity::startActivity) != null } }.toTypedArray())

    val page: Intent get() = Intent(Intent.ACTION_VIEW, Uri.parse(ROUSE_PAGE)).addCategory(Intent.CATEGORY_BROWSABLE)

    /** An app that takes F-Droid's pages and not just any page, as a browser does. Chromium may already see every app. */
    private fun store(): Intent? {
        fun takes(page: String) = apps.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, Uri.parse(page)).addCategory(Intent.CATEGORY_BROWSABLE), PackageManager.MATCH_ALL
        ).map { it.activityInfo.packageName }
        val app = (takes(ROUSE_FDROID) - takes("https://example.com/").toSet() - activity.packageName - PLAY).firstOrNull() ?: return null
        return Intent(Intent.ACTION_VIEW, Uri.parse(ROUSE_FDROID)).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(app)
    }

    private companion object {
        const val ROUSE = "com.rousecontext"
        const val ROUSE_FDROID = "https://f-droid.org/packages/$ROUSE/"
        const val PLAY = "com.android.vending"
        const val ROUSE_PAGE = "https://github.com/Monkopedia/rouse-context/releases/latest"
    }
}
