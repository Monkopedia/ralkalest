"""Tries the light that follows the phone's tilt, in settings and the onboarding of an installed test build on an emulator.

Usage: ANDROID_SERIAL=emulator-N tilt.py <package> <out dir> [look|motion|stops|turn|onboarding|timeout|none ...]. "none" is for an emulator without a sensor. It moves the emulator's sensor.
Battery saver, animations and night mode are changed on the way, so this is for a throwaway emulator.
"""
import math, os, re, subprocess, sys, threading, time
import phone
P, OUT = sys.argv[1], sys.argv[2]; ALL = ["look", "motion", "stops", "turn", "onboarding", "timeout"]; only = phone.choose(sys.argv[3:], ALL + ["none"]) or ALL; rows = []; os.makedirs(OUT, exist_ok=True)
assert os.environ.get("ANDROID_SERIAL", "").startswith("emulator-"), "say which emulator with ANDROID_SERIAL"
def adb(*a, t=60): return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=t).stdout
def sh(c, t=60): return adb("shell", c, t=t)
def row(what, good, note=""): rows.append(good); print("pass" if good else "FAIL", what, note, sep=" ; ", flush=True)
def lean(degrees):
    """Leans the phone to the right, by so much from upright."""
    a = math.radians(degrees); adb("emu", "sensor", "set", "acceleration", f"{-9.81 * math.sin(a):.3f}:{9.81 * math.cos(a):.3f}:0")
class Sway:
    """Leans it to and fro, 25 degrees each way in 4 seconds, for as long as this is open."""
    def __enter__(self): self.on = True; self.thread = threading.Thread(target=self.run); self.thread.start(); return self
    def run(self):
        start = time.time()
        while self.on: lean(25 * math.sin((time.time() - start) * math.pi / 2)); time.sleep(.01)
    def __exit__(self, *_): self.on = False; self.thread.join(); lean(0)
def listening():
    """Whether our process has the sensor on, as the system sees it."""
    return "TiltLight" in sensors().split("Previous Registrations")[0]
def sensors():
    """What the system says of its sensors. Without the part that says which are on, nobody knows."""
    said = sh("dumpsys sensorservice"); assert "Sensor List:" in said and "Active sensors:" in said, f"Android didn't say which sensors are on: {said[-300:]!r}"; return said
known = set()
def no_crash():
    """Since this was last asked. Android takes a moment to write a native one down."""
    time.sleep(3); new = {pid: said for pid, said in phone.crashes(sh, P).items() if pid not in known}; known.update(new); row("no crash", not new, " ".join(new.values()).replace("\n", " | ")[:300])
def frames(seconds):
    sh(f"dumpsys gfxinfo {P} reset"); start = time.time(); time.sleep(seconds); out = sh(f"dumpsys gfxinfo {P}"); took = time.time() - start
    def n(name): m = re.search(name + r": (\d+)", out); assert m, f"Android gave no count of {name.lower()}: {out[:300]!r}"; return int(m.group(1))
    return {"n": n("Total frames rendered"), "rate": n("Total frames rendered") / took, "janky": n("Janky frames"), "p50": n("50th percentile"), "p90": n("90th percentile"), "p99": n("99th percentile"),
            "gpu50": n("50th gpu percentile"), "gpu90": n("90th gpu percentile")}
def screen(name=None):
    raw = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=30).stdout
    if name: open(f"{OUT}/{name}.png", "wb").write(raw)
    return raw
def picture(raw):
    """The screen without the system's bar, small and grey."""
    small = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", "-", "-vf", "crop=iw:ih*9/10:0:ih/20,scale=54:108,format=gray", "-f", "rawvideo", "-"], input=raw, capture_output=True).stdout
    assert len(small) == 54 * 108 and max(small) - min(small) > 20, f"no picture of the screen, or one with nothing on it: {len(raw)} bytes, {len(small)} points"; return small
def change(a, b): return sum(abs(x - y) for x, y in zip(a, b)) / len(a)
# The emulator works gravity out from its other sensors and takes a while to settle, so the light can end up a little beside where it began.
def ui(text):
    for _ in range(4):
        sh("uiautomator dump /sdcard/u.xml"); x = sh("cat /sdcard/u.xml")
        for n in re.findall(r"<node [^>]*>", x):
            if re.search(r'(?:text|content-desc)="[^"]*' + re.escape(text), n):
                a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups()); return (a + c) // 2, (b + d) // 2
        time.sleep(1)
def top(): return sh("dumpsys activity activities | grep topResumedActivity")
def tap(text):
    at = ui(text); assert at, f"no {text} on the screen"; sh(f"input tap {at[0]} {at[1]}")
W, H = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
def harmless(): sh(f"input tap {W // 2} {H * 8 // 100}")  # A touch on the title.
def settings(light=True):
    sh(f"am force-stop {P}"); sh(f"content call --uri content://{P}.harness --method tilt --arg {'on' if light else 'off'}")
    sh(f"am start -W -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(6)
    tap("Customize and control"); time.sleep(2); sh(f"input swipe {W*7//10} {H*3//4} {W*7//10} {H*3//10} 300"); time.sleep(2); tap("Settings"); time.sleep(4)
    assert "SettingsActivity" in sh("dumpsys activity activities | grep topResumedActivity"), "settings didn't open"
def saver(on):
    """Android refuses battery saver while it still takes the phone for plugged in, so this asks until it's on."""
    for _ in range(10):
        sh("dumpsys battery unplug; sleep .5; cmd power set-mode 1" if on else "cmd power set-mode 0; dumpsys battery reset")
        if sh("settings get global low_power").strip() == str(int(on)): break
    else: assert False, "Android didn't change battery saver"
    time.sleep(2)
def animations(on): sh("; ".join(f"settings put global {it}_scale {int(on)}" for it in ("window_animation", "transition_animation", "animator_duration"))); time.sleep(2)
sh("logcat -b crash -c"); animations(True); saver(False); sh("cmd uimode night no; settings put system accelerometer_rotation 0; settings put system user_rotation 0; svc power stayon true; settings put system screen_off_timeout 1800000"); lean(0)

if "look" in only:
    for night in ("no", "yes"):
        sh("cmd uimode night " + night); time.sleep(3); name = "dark" if night == "yes" else "light"
        settings(False); row(f"{name}: turned off, there's no sensor", not listening()); still = picture(screen(name + "-without"))
        settings(); row(f"{name}: turned on, there is", listening()); at = picture(screen(name + "-rest"))
        row(f"{name}: at rest it looks as it does turned off", change(still, at) < .4, f"{change(still, at):.3f} of 255")
        for way, degrees in (("left", -15), ("right", 15)):
            lean(degrees); time.sleep(4); now = picture(screen(f"{name}-{way}")); row(f"{name}: leaning {way} moves the light", change(still, now) > .8, f"{change(still, now):.2f} of 255")
        lean(0); time.sleep(4); now = picture(screen()); row(f"{name}: and back", change(still, now) < .8, f"{change(still, now):.3f} of 255")
    sh("cmd uimode night no"); time.sleep(3); no_crash()
if "motion" in only:
    settings(); harmless(); time.sleep(3)
    f = frames(10); row("nothing is drawn while the phone lies still", f["n"] < 3, f"{f['n']} frames in 10 s"); row("with the sensor on", listening())
    with Sway(): time.sleep(2); f = frames(10)
    row("60 frames a second at most while it moves", 20 < f["rate"] <= 61, str(f))
    time.sleep(12); f = frames(5); row("and none once it's still again", f["n"] < 3, f"{f['n']} frames in 5 s"); no_crash()
def off(what, start, end):
    """Both the sensor and the drawing have to stop, and come back."""
    harmless(); time.sleep(1); before = listening()
    with Sway():
        start(); time.sleep(3); gone = not listening(); n = frames(5)["n"]; end(); time.sleep(3); back = listening(); m = frames(5)["n"]
    row(what, before and gone and n < 3 and back and m > 50, f"sensor on before: {before}, off: {gone}, {n} frames in 5 s; on again: {back}, {m} frames")
    time.sleep(2)
if "stops" in only:
    settings()
    off("battery saver", lambda: saver(True), lambda: saver(False)); off("remove animations", lambda: animations(False), lambda: animations(True))
    off("another window has the focus", lambda: sh("cmd statusbar expand-notifications"), lambda: sh("cmd statusbar collapse"))
    off("the screen is off", lambda: sh("input keyevent KEYCODE_SLEEP"), lambda: sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard"))
    off("the home screen", lambda: sh("input keyevent HOME"), lambda: sh(f"am start --activity-reorder-to-front -n {P}/org.chromium.chrome.browser.settings.SettingsActivity 2>&1 || true; input keyevent APP_SWITCH; sleep 2; input tap {W // 2} {H // 2}"))
    sh("input keyevent BACK"); time.sleep(3); row("no sensor once settings are closed", not listening() and "ChromeTabbedActivity" in top(), sh("dumpsys activity activities | grep topResumedActivity").strip()[-60:]); no_crash()
if "turn" in only:
    settings(); lean(15); time.sleep(3); film = subprocess.Popen(["adb", "shell", "screenrecord --time-limit 8 /data/local/tmp/turn.mp4"]); time.sleep(2)
    sh("settings put system user_rotation 1"); film.wait(); adb("pull", "/data/local/tmp/turn.mp4", f"{OUT}/turn.mp4"); screen("turned")
    row("after turning the screen it listens", listening() and "SettingsActivity" in sh("dumpsys activity activities | grep topResumedActivity")); f = frames(5); row("and rests", f["n"] < 3, f"{f['n']} frames in 5 s")
    sh("settings put system user_rotation 0"); time.sleep(3); lean(0)
    no_crash()
def onboarding():
    phone.wipe(sh, P); sh(f"am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {P}/com.google.android.apps.chrome.Main"); time.sleep(6)
    assert "Onboarding" in top(), "the onboarding didn't open: " + top()
if "onboarding" in only:
    lean(0); onboarding(); row("the onboarding listens", listening()); at = picture(screen("welcome-rest"))
    for way, degrees in (("left", -15), ("right", 15)):
        lean(degrees); time.sleep(4); now = picture(screen("welcome-" + way)); row(f"welcome: leaning {way} moves the light", change(at, now) > .8, f"{change(at, now):.2f} of 255")
    with Sway(): time.sleep(2); f = frames(10)
    row("welcome: 60 frames a second at most", 20 < f["rate"] <= 61, str(f)); time.sleep(12)
    f = frames(5); row("welcome: none once it's still", f["n"] < 3, f"{f['n']} frames in 5 s")
    lean(15); time.sleep(4); before = picture(screen()); sh("cmd uimode night yes"); time.sleep(4); screen("welcome-dark"); row("turning dark keeps it going", listening() and "Onboarding" in top())
    sh("cmd uimode night no"); time.sleep(4); now = picture(screen()); row("and keeps the light where it was", change(before, now) < .8, f"{change(before, now):.2f} of 255")
    tap("Get started"); time.sleep(2); tap("All my browsing"); time.sleep(2); at = picture(screen("question-right")); lean(-15); time.sleep(4); now = picture(screen("question-left")); row("the plates and the button follow too", change(at, now) > .15, f"{change(at, now):.2f} of 255")
    off("battery saver, onboarding", lambda: saver(True), lambda: saver(False))
    sh(f"am start -W -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(4)
    row("no sensor while browsing", not listening() and P in top() and "Onboarding" not in top(), top().strip()[-60:]); no_crash()
if "none" in only:
    row("there's no sensor", not re.search(r"android\.sensor\.(accelerometer|gravity)\(", sensors()))
    for name, screen_ in (("settings", settings), ("onboarding", onboarding)):
        screen_(); harmless(); time.sleep(2); f = frames(5); row(f"{name} without a sensor", f["n"] < 3 and not listening() and ("Settings" if name == "settings" else "Onboarding") in top(), f"{f['n']} frames in 5 s, {top().strip()[-50:]}"); screen("none-" + name)
    no_crash()
if "timeout" in only:
    settings(); harmless(); start = time.time(); time.sleep(100); row("100 s after a touch it's on", listening())
    harmless(); touch = time.time(); time.sleep(110); row("110 s after the next one too", listening())
    while listening() and time.time() - touch < 150: time.sleep(.5)
    took = time.time() - touch; row("two minutes after that one it stops", 119 <= took < 124, f"{took:.0f} s")
    with Sway(): n = frames(5)["n"]
    row("and draws nothing", n < 3, f"{n} frames in 5 s"); harmless(); time.sleep(1); row("a touch starts it again", listening()); no_crash()
print(f"{sum(rows)} of {len(rows)} passed"); sys.exit(not rows or not all(rows))
