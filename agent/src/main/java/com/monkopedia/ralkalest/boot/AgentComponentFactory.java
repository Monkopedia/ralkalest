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
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import dalvik.system.InMemoryDexClassLoader;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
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

    private static String sApk;
    private static ClassLoader sAgent;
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

    private static synchronized ClassLoader agent() {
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
        return chromium(cl).instantiateApplication(cl, name);
    }

    @Override
    public Activity instantiateActivity(ClassLoader cl, String name, Intent intent)
            throws ClassNotFoundException, IllegalAccessException, InstantiationException {
        if (ours(name)) return super.instantiateActivity(agent(), name, intent);
        Activity activity = remember(chromium(cl).instantiateActivity(cl, name, intent));
        String part = name.equals(BROWSER) ? "TurnBar" : name.equals(SETTINGS) ? "SettingsLook" : null;
        if (part != null) new Thread(() -> dress(activity, part), "ralkalest").start();
        return activity;
    }

    /** Adds our own parts to one of the browser's windows. Loading them takes a moment, so not on the main thread. */
    private static void dress(Activity activity, String part) {
        try {
            Method attach = agent().loadClass(OURS + part).getMethod("attach", Activity.class);
            // By the time the main thread gets to this, the window has been made.
            new Handler(Looper.getMainLooper()).post(() -> {
                try {
                    attach.invoke(null, activity);
                } catch (Throwable e) {
                    Log.w("Ralkalest", "this window stays as it is", e);
                }
            });
        } catch (Throwable e) {
            Log.w("Ralkalest", "this window stays as it is", e);
        }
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
        return ours(name) ? super.instantiateProvider(agent(), name)
                : chromium(cl).instantiateProvider(cl, name);
    }
}
