package com.monkopedia.ralkalest

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.util.Log
import com.rousecontext.provider.McpProviderService
import io.modelcontextprotocol.kotlin.sdk.server.Server
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What Rouse binds. It runs in the browser's own process. */
class RalkalestProviderService : McpProviderService() {
    override fun createServer(): Server = Agent.get(this).tools.server()
}

/** The one instance per browser process. */
class Agent private constructor(private val app: Context) {
    val turn = Turn()
    val browser = Browser(::connect, ::onScreen, OffScreen(app), ::cropPicture)
    val tools = Tools(browser, turn, ::notifyPerson) { Answers(app).tell == Tell.SHOW }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Another Chrome may hold the plain socket name, in which case ours has the process id on the
     * end. The peer's uid says whose it is, so a page never goes to the wrong browser.
     */
    private fun connect(): Pipe {
        for (name in listOf("chrome_devtools_remote_${Process.myPid()}", "chrome_devtools_remote")) {
            val socket = LocalSocket()
            try {
                socket.connect(LocalSocketAddress(name, LocalSocketAddress.Namespace.ABSTRACT))
                if (socket.peerCredentials.uid == Process.myUid()) {
                    return Pipe(socket.inputStream, socket.outputStream) {
                        runCatching { socket.shutdownInput() }
                        runCatching { socket.shutdownOutput() }
                        socket.close()
                    }
                }
            } catch (e: IOException) {
                Log.d(TAG, "$name: ${e.message}")
            }
            socket.close()
        }
        throw CdpException("the browser isn't running. Ask the person to open Ralkalest, then try again")
    }

    /** Whether the browser is what the person is looking at. With the onboarding over it, its window is stopped as when they're elsewhere. */
    fun onScreen(): Boolean {
        if (OnboardingActivity.showing) return false
        val info = android.app.ActivityManager.RunningAppProcessInfo()
        android.app.ActivityManager.getMyMemoryState(info)
        return info.importance == android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND &&
            app.getSystemService(PowerManager::class.java).isInteractive
    }

    private fun notifyPerson(message: String): String? {
        val manager = app.getSystemService(NotificationManager::class.java)
        // They'd rather see it in the browser: see Waiting.
        if (Answers(app).tell == Tell.SHOW) return null
        if (!manager.areNotificationsEnabled()) return "notifications are off for Ralkalest, so the person can't be told it's their turn"
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Your turn", NotificationManager.IMPORTANCE_HIGH)
        )
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val show = PendingIntent.getActivity(app, 0, Intent(app, ShowTabActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
        val back = PendingIntent.getBroadcast(app, 0, Intent(app, HandBackReceiver::class.java), flags)
        manager.notify(
            NOTIFICATION,
            Notification.Builder(app, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_edit)
                .setContentTitle("Your turn")
                .setContentText(message)
                .setStyle(Notification.BigTextStyle().bigText(message))
                .setContentIntent(show)
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .addAction(Notification.Action.Builder(null, "Give back to Claude", back).build())
                .build()
        )
        return null
    }

    fun handBack(undone: Boolean = false) {
        turn.handBack(undone)
        app.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)
    }

    companion object {
        const val TAG = "Ralkalest"
        private const val CHANNEL = "your_turn"
        private const val NOTIFICATION = 0x5a1

        private var instance: Agent? = null

        @Synchronized
        fun get(context: Context): Agent = instance ?: Agent(context.applicationContext).also { instance = it }
    }
}

/** Opened from the notification: brings the browser forward with Claude's tab showing. */
class ShowTabActivity : Activity() {
    private companion object {
        const val BROWSER = "org.chromium.chrome.browser.ChromeTabbedActivity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val agent = Agent.get(this)
        // Not the launcher's intent: Chromium answers that one with a new tab page on top.
        startActivity(Intent().setClassName(this, BROWSER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        agent.scope.launch {
            // The window has to be up first, and may have to be rebuilt.
            repeat(20) {
                delay(300)
                if (agent.onScreen() && runCatching { agent.browser.showTab() }.getOrDefault(false)) return@launch
            }
        }
        finish()
    }
}

class HandBackReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Agent.get(context).handBack()
}
