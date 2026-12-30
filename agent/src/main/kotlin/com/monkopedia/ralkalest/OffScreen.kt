package com.monkopedia.ralkalest

import android.app.Activity
import android.app.Application
import android.app.Application.ActivityLifecycleCallbacks
import android.content.Context
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import java.lang.reflect.Method
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Lets Chromium draw while its window isn't showing, by giving its compositor a surface nobody sees.
 * It draws for a few seconds after each call and then stops, so it costs nothing while Claude is idle.
 *
 * When the activity stops, Android takes the window's surface away and Chromium tells the page's
 * view that its window is hidden, so no frame is ever made. This undoes both for a moment: it reports
 * the window started and visible, and hands CompositorView an ImageReader's surface through the same
 * calls a SurfaceView makes. Afterwards it reports the window stopped and the surface gone again.
 *
 * Chromium's Java is minified, so methods are found by what Android fixes: names that override the
 * framework's, and parameter types that only one method has.
 */
class OffScreen(private val app: Context) : Browser.Drawer {
    private val main = Handler(Looper.getMainLooper())
    private val ui = main.asCoroutineDispatcher()

    // All of this is touched on the main thread only.
    private var stage: Stage? = null
    private val end = Runnable { finish() }

    /**
     * An activity starts before its window gets a surface, and Chromium must have let go of ours by
     * then, so this ends it as soon as the person comes back.
     */
    private val started = object : HashSet<Activity>(), ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) { add(activity); finish() }
        override fun onActivityStopped(activity: Activity) { remove(activity) }
        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    init { (app.applicationContext as Application).registerActivityLifecycleCallbacks(started) }

    override suspend fun hold(): String? = withContext(ui) {
        main.removeCallbacks(end)
        try {
            if (stage == null) {
                val next = Stage(window())
                // Android takes the window's surface a moment after the person leaves.
                for (i in 1..20) if (next.hasWindow()) delay(100)
                if (next.hasWindow()) return@withContext null
                stage = next
                next.start()
            }
            null
        } catch (e: Exception) {
            Log.w(TAG, "off screen", e)
            finish()
            (e as? CdpException)?.message ?: "the browser can't draw off screen ($e)"
        } finally {
            main.postDelayed(end, HOLD_MS)
        }
    }

    override suspend fun release() = withContext(ui) { finish() }

    /** Chromium brings its window forward for a newly selected tab unless Android said it's already in front. */
    override suspend fun quietly(block: suspend () -> Unit) {
        val activity = withContext(ui) { window().activity.also { if (it !in started) it.onTopResumedActivityChanged(true) } }
        try {
            block()
        } finally {
            withContext(NonCancellable + ui) { if (activity !in started) activity.onTopResumedActivityChanged(false) }
        }
    }

    private fun finish() {
        main.removeCallbacks(end)
        val done = stage ?: return
        stage = null
        runCatching { done.stop() }.onFailure { Log.w(TAG, "off screen: stopping", it) }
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
        throw CdpException("the browser has no window open to draw in")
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

        fun hasWindow() = activity in started || holder.surface?.isValid == true

        /**
         * Asks for the browser's own part of the frame again, as Android does before it shows a window.
         * That part says where the page goes, and Chromium only redoes it when told to. If it was made
         * before the page was ready, the page would stay out of the picture.
         */
        private val compose = object : Runnable {
            override fun run() {
                if (reader == null) return
                callback.surfaceRedrawNeededAsync(holder) {}
                main.postDelayed(this, COMPOSE_MS)
            }
        }

        fun start() {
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
            compose.run()
        }

        /** Puts everything back as Android left it. */
        fun stop() {
            val made = reader ?: return
            reader = null
            callback.surfaceDestroyed(holder)
            if (activity !in started) {
                visibility.invoke(view, View.GONE)
                activityState.invoke(windowAndroid, activity, STOPPED)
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
        const val HOLD_MS = 5_000L
        const val COMPOSE_MS = 100L
        /** The minified name of CompositorView's "surface control is on" field, per build. */
        val SURFACE_CONTROL_FLAG = mapOf("160.0.8195.60" to "M")
    }
}
