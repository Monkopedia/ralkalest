package com.monkopedia.ralkalest.boot;

import android.app.Activity;
import android.app.AppComponentFactory;
import android.app.Application;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentProvider;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import dalvik.system.InMemoryDexClassLoader;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Creates Ralkalest's own components from a separate class loader and leaves the rest to Chromium.
 *
 * <p>Chromium ships shrunk copies of Kotlin and AndroidX. On one class path its copies would win
 * over ours and miss methods, so our dex sits in assets/ and sees only the framework.
 */
public final class AgentComponentFactory extends AppComponentFactory {
    private static final String CHROMIUM =
            "org.chromium.chrome.browser.base.SplitCompatAppComponentFactory";
    private static final String BROWSER = "org.chromium.chrome.browser.ChromeTabbedActivity";
    private static final String SETTINGS = "org.chromium.chrome.browser.settings.SettingsActivity";
    private static final String OURS = "com.monkopedia.ralkalest.";

    /** Whether Chromium shows off its toolbar at the bottom, "A new look for easy access to your essentials". */
    private static final String SHOW_OFF = "Chrome.Flags.FeatureParamCached.AndroidBottomBar:education_enabled";

    private static String sApk;
    private static Application sBrowser;
    private static ClassLoader sAgent;
    private static final Object LOADING = new Object();
    private static final List<WeakReference<Activity>> sActivities = new ArrayList<>();
    private AppComponentFactory mChromium;

    /** The browser's own activities, oldest first. OffScreen looks for the window in them. */
    public static synchronized List<Activity> activities() {
        List<Activity> alive = new ArrayList<>();
        for (WeakReference<Activity> ref : sActivities) {
            Activity a = ref.get();
            if (a != null) alive.add(a);
        }
        return alive;
    }

    private static synchronized Activity remember(Activity activity) {
        sActivities.removeIf(ref -> ref.get() == null);
        sActivities.add(new WeakReference<>(activity));
        return activity;
    }

    private synchronized AppComponentFactory chromium(ClassLoader cl) {
        if (mChromium == null) {
            try {
                mChromium = (AppComponentFactory)
                        Class.forName(CHROMIUM, true, cl).getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        return mChromium;
    }

    /** Has a lock of its own, so that it can load while the browser makes its activities. */
    private static ClassLoader agent() {
        synchronized (LOADING) {
            return load();
        }
    }

    private static ClassLoader load() {
        if (sAgent == null) {
            List<ByteBuffer> dex = new ArrayList<>();
            try (ZipFile apk = new ZipFile(sApk)) {
                for (int i = 1; ; i++) {
                    ZipEntry e = apk.getEntry("assets/ralkalest/classes" + (i == 1 ? "" : i) + ".dex");
                    if (e == null) break;
                    byte[] b = new byte[(int) e.getSize()];
                    try (InputStream in = apk.getInputStream(e)) {
                        int n = 0;
                        while (n < b.length) {
                            int r = in.read(b, n, b.length - n);
                            if (r < 0) throw new IOException("short dex");
                            n += r;
                        }
                    }
                    dex.add(ByteBuffer.wrap(b));
                }
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            sAgent = new InMemoryDexClassLoader(
                    dex.toArray(new ByteBuffer[0]), Context.class.getClassLoader());
        }
        return sAgent;
    }

    private static boolean ours(String name) {
        return name.startsWith(OURS);
    }

    @Override
    public ClassLoader instantiateClassLoader(ClassLoader cl, ApplicationInfo info) {
        sApk = info.sourceDir;
        return chromium(cl).instantiateClassLoader(cl, info);
    }

    @Override
    public Application instantiateApplication(ClassLoader cl, String name)
            throws ClassNotFoundException, IllegalAccessException, InstantiationException {
        // Chromium's other processes have a name of their own, and nothing of ours.
        boolean main = !Application.getProcessName().contains(":");
        if (main) new Thread(AgentComponentFactory::warm, "ralkalest").start();
        Application app = chromium(cl).instantiateApplication(cl, name);
        if (main) sBrowser = app;
        return app;
    }

    /**
     * Keeps Chromium from showing off its toolbar. It sets this back at every start, for the next one, but only after it has read it.
     * Android makes the providers before anything else of the app runs, whatever the process was started for.
     */
    private static synchronized void dontShowOff() {
        if (sBrowser == null) return;
        try {
            sBrowser.getSharedPreferences(sBrowser.getPackageName() + "_preferences", Context.MODE_PRIVATE)
                    .edit().putBoolean(SHOW_OFF, false).apply();
        } catch (Throwable e) {
            Log.w("Ralkalest", "the browser may show off its toolbar", e);
        }
        sBrowser = null;
    }

    @Override
    public Activity instantiateActivity(ClassLoader cl, String name, Intent intent)
            throws ClassNotFoundException, IllegalAccessException, InstantiationException {
        if (ours(name)) return super.instantiateActivity(agent(), name, intent);
        Activity activity = remember(chromium(cl).instantiateActivity(cl, name, intent));
        String part = name.equals(BROWSER) ? "TurnBar" : name.equals(SETTINGS) ? "SettingsLook" : null;
        if (part != null) activity.registerActivityLifecycleCallbacks(new Dress(part));
        return activity;
    }

    /** Loading our parts takes a moment, so it starts with the process. By the time a window is made, they're there. */
    private static void warm() {
        try {
            for (String part : new String[] {"TurnBar", "SettingsLook"}) {
                Class.forName(OURS + part, true, agent());
            }
        } catch (Throwable e) {
            Log.w("Ralkalest", "our parts didn't load early", e);
        }
    }

    /** Hands one of our parts something of the browser's. */
    private static <T> void tell(String part, String what, Class<T> type, T value) {
        try {
            agent().loadClass(OURS + part).getMethod(what, type).invoke(null, value);
        } catch (Throwable e) {
            Log.w("Ralkalest", "this window stays as it is", e);
        }
    }

    /** The browser's menu is about to be shown. See MenuMark. */
    static void menu(View mark) {
        tell("TurnBar", "menu", View.class, mark);
    }

    /** Adds our own parts to one of the browser's windows, before its first frame. Any later and Chromium's look shows first. */
    private static final class Dress implements Application.ActivityLifecycleCallbacks {
        private final String mPart;

        Dress(String part) {
            mPart = part;
        }

        @Override
        public void onActivityPostCreated(Activity activity, Bundle state) {
            tell(mPart, "attach", Activity.class, activity);
        }

        @Override public void onActivityCreated(Activity activity, Bundle state) {}
        @Override public void onActivityStarted(Activity activity) {}
        @Override public void onActivityResumed(Activity activity) {}
        @Override public void onActivityPaused(Activity activity) {}
        @Override public void onActivityStopped(Activity activity) {}
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
        @Override public void onActivityDestroyed(Activity activity) {}
    }

    @Override
    public BroadcastReceiver instantiateReceiver(ClassLoader cl, String name, Intent intent)
            throws ClassNotFoundException, IllegalAccessException, InstantiationException {
        return ours(name) ? super.instantiateReceiver(agent(), name, intent)
                : chromium(cl).instantiateReceiver(cl, name, intent);
    }

    @Override
    public Service instantiateService(ClassLoader cl, String name, Intent intent)
            throws ClassNotFoundException, IllegalAccessException, InstantiationException {
        return ours(name) ? super.instantiateService(agent(), name, intent)
                : chromium(cl).instantiateService(cl, name, intent);
    }

    @Override
    public ContentProvider instantiateProvider(ClassLoader cl, String name)
            throws ClassNotFoundException, IllegalAccessException, InstantiationException {
        dontShowOff();
        return ours(name) ? super.instantiateProvider(agent(), name)
                : chromium(cl).instantiateProvider(cl, name);
    }
}
