package com.monkopedia.ralkalest

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Choreographer
import android.view.View
import android.view.ViewTreeObserver

/**
 * Moves the light on a screen's metal as the phone tilts. [view] is the screen, and [move] gets where the light is, as in
 * [Tilt.at]. It uses the sensor only while the view is on show with the focus, somebody touched it in the last two
 * minutes, and neither battery saver nor "remove animations" is on. Nothing is kept or sent.
 *
 * It can't see touches itself: the screen passes them on with [touched], such as from Activity.onUserInteraction.
 * Everything here is for the main thread. Without a sensor, or if anything goes wrong, the light stays where the pictures have it or where
 * it was: it's only decoration, and may not take the browser down.
 */
class TiltLight(private val view: View, private val move: (Float) -> Unit) {
    private val context = view.context.applicationContext ?: view.context
    private lateinit var sensors: SensorManager
    /** Gravity alone where the phone can tell. Elsewhere with the hand's shaking in it, which the easing takes out. */
    private var sensor: Sensor? = null
    private val main = Handler(Looper.getMainLooper())
    private val frames = Choreographer.getInstance()
    private val tilt = Tilt()

    private var started = false
    private var awake = false
    private var allowed = false
    private var listening = false
    private var waiting = false
    private var tree: ViewTreeObserver? = null

    val at get() = tilt.at

    private val readings = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (!listening) return
            val turned = view.display?.rotation ?: return
            if (tilt.reading(e.values[0], e.values[1], turned) && !waiting) { waiting = true; frames.postFrameCallback(frame) }
        }
        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(nanos: Long) {
            waiting = false
            if (tilt.frame(nanos)) safely { move(tilt.at) }
            // It still gets to where it was going after the sensor is off for want of a touch.
            if (started && !tilt.resting) { waiting = true; frames.postFrameCallback(this) }
        }
    }

    private val asleep = Runnable { awake = false; update() }
    private val focus = ViewTreeObserver.OnWindowFocusChangeListener { has -> if (has) touched() else update() }
    /** A view that's hidden or shown again causes a frame, and has no other sign for all of its parents. */
    private val draws = ViewTreeObserver.OnPreDrawListener { update(); true }
    private val saver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { ask(); update() }
    }
    private val animations = object : ContentObserver(main) {
        override fun onChange(self: Boolean) { ask(); update() }
    }
    private val attached = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = enter()
        override fun onViewDetachedFromWindow(v: View) = leave()
    }

    fun start() {
        if (started || !on) return
        safely {
            sensors = context.getSystemService(SensorManager::class.java) ?: return
            sensor = sensors.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            started = true
            view.addOnAttachStateChangeListener(attached)
            if (view.isAttachedToWindow) enter()
        }
    }

    fun stop() {
        if (!started) return
        started = false
        view.removeOnAttachStateChangeListener(attached)
        leave()
    }

    /** Somebody touched the screen, so the two minutes start again. */
    fun touched() {
        if (tree == null) return
        awake = true
        main.removeCallbacks(asleep)
        main.postDelayed(asleep, TOUCH)
        update()
    }

    private inline fun safely(run: () -> Unit) {
        try { run() } catch (e: Exception) { Log.w(Agent.TAG, "the light stays still", e); stop() }
    }

    private fun enter() = safely {
        if (tree != null) return
        tree = view.viewTreeObserver.also {
            it.addOnWindowFocusChangeListener(focus)
            it.addOnPreDrawListener(draws)
        }
        context.registerReceiver(saver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        context.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, animations)
        ask()
        touched()
    }

    private fun leave() {
        val from = tree ?: return
        tree = null
        (if (from.isAlive) from else view.viewTreeObserver).let {
            it.removeOnWindowFocusChangeListener(focus)
            it.removeOnPreDrawListener(draws)
        }
        // Either isn't there if that's what went wrong.
        runCatching { context.unregisterReceiver(saver) }
        runCatching { context.contentResolver.unregisterContentObserver(animations) }
        main.removeCallbacks(asleep)
        awake = false
        update()
    }

    private fun ask() {
        allowed = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode != true && Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }

    private fun update() {
        val may = tree != null && allowed && view.hasWindowFocus() && view.windowVisibility == View.VISIBLE && view.isShown
        val listen = may && awake
        if (listen != listening) {
            listening = listen
            if (listen) safely { sensors.registerListener(readings, sensor, PERIOD, main) } else runCatching { sensors.unregisterListener(readings) }
        }
        if (!may && waiting) {
            waiting = false
            frames.removeFrameCallback(frame)
            tilt.pause()
        }
    }

    companion object {
        /** Whether the light moves at all, for screens that open from now on. Only the harness turns it off, which only test builds have. */
        var on = true

        private const val TOUCH = 120_000L
        /** 30 readings a second, in µs. The light eases between them. */
        private const val PERIOD = 33_000
    }
}
