package com.monkopedia.ralkalest

import android.app.Activity
import android.content.Context
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import java.lang.reflect.Method
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Lets Chromium draw while its window isn't showing, by giving its compositor a surface nobody sees.
 *
 * When the activity stops, Android takes the window's surface away and Chromium tells the page's
 * view that its window is hidden, so no frame is ever made. This undoes both for a moment: it reports
 * the window started and visible, and hands CompositorView an ImageReader's surface through the same
 * calls a SurfaceView makes. Afterwards it reports the window stopped and the surface gone again.
 *
 * Chromium's Java is minified, so methods are found by what Android fixes: names that override the
 * framework's, and parameter types that only one method has.
 */
class OffScreen(private val app: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val ui = main.asCoroutineDispatcher()

    /** Runs [block] while the browser draws off screen. Throws if there's no window to draw. */
    suspend fun <T> drawing(block: suspend () -> T): T {
        val stage = withContext(ui) { Stage(window()) }
        try {
            withContext(ui) { stage.start() }
            return block()
        } finally {
            withContext(kotlinx.coroutines.NonCancellable + ui) { stage.stop() }
        }
    }

    private class Window(val activity: Activity, val compositor: ViewGroup)

    private fun window(): Window {
        val factory = app.classLoader.loadClass("com.monkopedia.ralkalest.boot.AgentComponentFactory")
        @Suppress("UNCHECKED_CAST")
        val activities = factory.getMethod("activities").invoke(null) as List<Activity>
        for (activity in activities.asReversed()) {
            if (activity.isDestroyed) continue
            val view = activity.window?.peekDecorView()?.let(::compositor) ?: continue
            return Window(activity, view)
        }
        throw CdpException("the browser has no window open to draw in. read still works")
    }

    private fun compositor(view: View): ViewGroup? {
        if (view !is ViewGroup) return null
        if (view.javaClass.name == "org.chromium.chrome.browser.compositor.CompositorView") return view
        for (i in 0 until view.childCount) compositor(view.getChildAt(i))?.let { return it }
        return null
    }

    private inner class Stage(window: Window) {
        private val activity = window.activity
        private val view = window.compositor
        private val type = view.javaClass
        private val surfaceChanged = type.only("surfaceChanged", Surface::class.java, Int::class.java, Int::class.java, Int::class.java)
        private val visibility = type.getDeclaredMethod("onWindowVisibilityChanged", Int::class.java).apply { isAccessible = true }
        private val callback = type.declaredFields.firstOrNull { SurfaceHolder.Callback2::class.java.isAssignableFrom(it.type) }
            ?.apply { isAccessible = true }?.get(view) as? SurfaceHolder.Callback2 ?: throw CdpException("no surface callback on ${type.name}")
        private val holder = (view.childCount - 1 downTo 0).firstNotNullOfOrNull { view.getChildAt(it) as? SurfaceView }?.holder
            ?: throw CdpException("the compositor has no surface view")
        private val windowAndroid = type.declaredFields.first { it.type.name == "org.chromium.ui.base.WindowAndroid" }
            .apply { isAccessible = true }.get(view)!!
        private val activityState = windowAndroid.javaClass.only("onActivityStateChange", Activity::class.java, Int::class.java)
        private var reader: ImageReader? = null
        private var frames = 0

        fun start() {
            if (holder.surface?.isValid == true) return Log.i(TAG, "off screen: the window still has its surface").let {}
            val w = view.width
            val h = view.height
            if (w == 0 || h == 0) throw CdpException("the browser's window has no size yet")
            val made = ImageReader.newInstance(
                w, h, PixelFormat.RGBA_8888, 3, HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE
            )
            made.setOnImageAvailableListener({ it.acquireLatestImage()?.close(); frames++ }, main)
            reader = made
            activityState.invoke(windowAndroid, activity, STARTED)
            visibility.invoke(view, View.VISIBLE)
            callback.surfaceCreated(holder)
            withoutSurfaceControl { surfaceChanged.invoke(view, made.surface, PixelFormat.OPAQUE, w, h) }
            Log.i(TAG, "off screen: drawing at ${w}x$h")
        }

        fun stop() {
            val made = reader ?: return
            reader = null
            // If the person came back meanwhile, the window has its own surface again and must keep it.
            if (holder.surface?.isValid != true) {
                callback.surfaceDestroyed(holder)
                if (activity.window.decorView.windowVisibility != View.VISIBLE) {
                    visibility.invoke(view, View.GONE)
                    activityState.invoke(windowAndroid, activity, STOPPED)
                }
            }
            Log.i(TAG, "off screen: done, $frames frames")
            // The compositor may still be letting go of the last buffer.
            main.postDelayed({ made.close() }, 1_000)
        }

        /** An ImageReader's surface has no SurfaceControl behind it, so Chromium mustn't look for one. */
        private fun withoutSurfaceControl(run: () -> Unit) {
            val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
            val flag = SURFACE_CONTROL_FLAG[version]?.let { name -> type.getDeclaredField(name).apply { isAccessible = true } }
            val was = flag?.getBoolean(view)
            flag?.setBoolean(view, false)
            try { run() } finally { if (was != null) flag?.setBoolean(view, was) }
            Log.i(TAG, "off screen: Chromium $version, surface control was $was")
        }
    }

    private fun Class<*>.only(what: String, vararg types: Class<*>): Method {
        var c: Class<*>? = this
        while (c != null && c != Any::class.java) {
            val found = c.declaredMethods.filter { it.parameterTypes.contentEquals(types) && it.returnType == Void.TYPE }
            if (found.size == 1) return found[0].apply { isAccessible = true }
            if (found.size > 1) throw CdpException("${found.size} methods of ${c.name} could be $what")
            c = c.superclass
        }
        throw CdpException("$name has no $what")
    }

    private companion object {
        const val TAG = "Ralkalest"
        // ActivityState in Chromium's ApplicationStatus.
        const val STARTED = 2
        const val STOPPED = 5
        /** The minified name of CompositorView's "surface control is on" field, per build. */
        val SURFACE_CONTROL_FLAG = mapOf("160.0.8195.60" to "M")
    }
}
