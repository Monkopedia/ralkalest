"""Does the soft keyboard come up when the person taps a field, during their turn and in a tab of their own?

Coordinates are fixed and the page reports for itself, because uiautomator switches Chromium's
accessibility on and attaching DevTools emulates focus: either could hide the fault being looked for.
"""
import json, os, re, shlex, subprocess, sys, threading, time, urllib.request
import phone
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import unquote
P, OUT = sys.argv[1], sys.argv[2]; only = sys.argv[3:]
MAIN = f"{P}/org.chromium.chrome.browser.ChromeTabbedActivity"
def at(name, default): return tuple(map(int, os.environ.get(name, default).split(",")))
# For a 720x1600 screen at 280 dpi. On another one, say where the test page's field, an empty spot and Google's email field are.
FIELD, BLANK, GOOGLE = at("FIELD", "360,395"), at("BLANK", "360,1000"), at("GOOGLE", "360,566")
PORT = int(os.environ.get("SITE_PORT", 8001))  # on this machine; the device always sees 8001
DEVTOOLS = os.environ.get("DEVTOOLS_PORT", "9222")  # on this machine too
t0 = time.time(); rows = []
def say(*a): print(f"{time.time()-t0:6.1f}", *a, flush=True)
class Site(SimpleHTTPRequestHandler):
    def __init__(self, *a): super().__init__(*a, directory="ci/site")
    def log_message(self, *a): pass
    def do_GET(self):
        if self.path.startswith("/say?"):
            say("   page", unquote(self.path[5:])); self.send_response(204); self.end_headers()
        else: super().do_GET()
threading.Thread(target=ThreadingHTTPServer(("127.0.0.1", PORT), Site).serve_forever, daemon=True).start()
def adb(*a, t=60): return (lambda r: (r.stdout + r.stderr).decode(errors="replace").strip())(subprocess.run(["adb", *a], capture_output=True, timeout=t))
def sh(c, t=60): return adb("shell", c, t=t)
adb("reverse", "tcp:8001", f"tcp:{PORT}"); adb("forward", f"tcp:{DEVTOOLS}", "localabstract:chrome_devtools_remote")
def tool(name, **args):
    out = sh(f"content call --uri content://{P}.harness --method {name} --arg {shlex.quote(json.dumps(args))}", t=70)
    say("  ", name, args, "->", re.sub(r"\s+", " ", out)[:170]); return out
def close_tabs(all=False):
    """Closes Claude's tab (and the person's test tabs), so each case starts with a tab of its own."""
    try:
        for t in json.load(urllib.request.urlopen(f"http://localhost:{DEVTOOLS}/json/list", timeout=5)):
            if t.get("type") == "page" and re.search(r"8001|google|example|iana|blank", t["url"]):
                urllib.request.urlopen(f"http://localhost:{DEVTOOLS}/json/close/{t['id']}", timeout=5).read()
    except Exception as e: say("   close:", e)
def tap(p): sh(f"input tap {p[0]} {p[1]}")
def shown():
    d = sh("dumpsys input_method"); w = sh("dumpsys window InputMethod")
    return "mInputShown=true" in d, "isVisible=true" in w or "isOnScreen=true" in w, " ".join(x.strip() for x in re.findall(r"^\s*(?:mCurFocusedWindow=.*|mServedView=.*|mServedInputConnection.*|mInputShown=\S*|mShowRequested=\S*)$", d, re.M))[:420]
def shot(n):
    with open(f"{OUT}/{n}.png", "wb") as f: subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, timeout=30)
def look(case, step):
    time.sleep(2.5); a, b, detail = shown(); rows.append((case, step, "KEYBOARD" if a else "none", b))
    say("  >>", case, "|", step, "|", "KEYBOARD" if a else "none", "| window visible", b, "|", detail)
    shot(f"{case}-{step}".replace(" ", "-")); return a
def tries(case, field=FIELD):
    say("   focus:", re.sub(r"\s+", " ", sh("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'"))[:300])
    look(case, "0 before any tap")
    adb("logcat", "-c"); tap(field)
    ok = look(case, "1 tap field")
    print(adb("logcat", "-d", t=60) and "\n".join(l[:230] for l in adb("logcat", "-d").splitlines() if re.search(r"ImeTracker|InputMethodManager|IMMS|InputMethodManagerService|cr_Ime|ImeAdapter|InputConnection", l))[:3500], flush=True)
    if ok: return
    tap(field); 
    if look(case, "2 tap again"): return
    tap(BLANK); time.sleep(1); tap(field)
    if look(case, "3 blank then field"): return
    x, y = BLANK; sh(f"input swipe {x} {y} {x} {y * 7 // 10} 200"); time.sleep(1); sh(f"input swipe {x} {y * 7 // 10} {x} {y} 200"); time.sleep(1); tap(field)
    if look(case, "4 scroll then field"): return
    sh("input keyevent HOME"); time.sleep(2); sh(f"am start -n {MAIN}"); time.sleep(3); tap(field)
    look(case, "5 leave and return")
def home(): sh("input keyevent HOME"); time.sleep(2.5)
def reads(): tool("read")
ROOT = "uid=0" in sh("id")
def shade(text):
    """Taps something in the notification shade."""
    sh("cmd statusbar expand-notifications"); time.sleep(2); sh("uiautomator dump /sdcard/u.xml")
    m = re.search(r'text="%s[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % text, sh("cat /sdcard/u.xml"))
    say("  ", text, "at", m and m.groups())
    if m: a, b, c, d = map(int, m.groups()); tap(((a + c) // 2, (b + d) // 2))
def show(message):
    """What the notification's tap does. Only root may start the activity itself; on a phone it takes the real tap."""
    say("  ", sh(f"am start -n {P}/com.monkopedia.ralkalest.ShowTabActivity")) if ROOT else shade(message)
def answer():
    """Puts away the dialog over the page. By Back, since uiautomator may leave Chromium's accessibility on."""
    there = "Your AI needs you" in sh("dumpsys window | grep mCurrentFocus"); say("   dialog:", there)
    if there: sh("input keyevent BACK"); time.sleep(1.5)
def give_back():
    if ROOT: sh(f"am broadcast -n {P}/com.monkopedia.ralkalest.HandBackReceiver")
    else: shade("Give back to"); sh("cmd statusbar collapse")
def notification():
    """Taps the real notification. uiautomator only runs over the shade here, but may leave Chromium's accessibility on."""
    shade("Sign in")
def first_turn():
    """A whole turn that was already given back, with the browser left showing."""
    r = threading.Thread(target=lambda: tool("your_turn", message="Look")); r.start(); time.sleep(3)
    show("Look"); time.sleep(5); answer(); shot("first-turn")
    give_back(); r.join()
def turn(case, field=FIELD, real=False):
    r = []; th = threading.Thread(target=lambda: r.append(tool("your_turn", message="Sign in"))); th.start(); time.sleep(3)
    notification() if real else show("Sign in"); time.sleep(6); answer()
    for _ in range(10):  # a slow machine may still be bringing the window up
        if P in sh("dumpsys window | grep mCurrentFocus"): break
        time.sleep(1)
    else: raise RuntimeError("the browser didn't come to the front, so there's no field to tap")
    tries(case, field); th.join()
    give_back(); time.sleep(1); tool("your_turn")
def url(case, auto=False, host="localhost"): return f"http://{host}:8001/signin.html?n={case}" + ("&auto=1" if auto else "")
def ref(name):
    m = re.search(re.escape(name) + r'[^\n]*\[ref=(\d+)\]', tool("read")); return int(m.group(1)) if m else 0
names = []
def case(name):
    def deco(f):
        names.append(name)
        if only and name not in only: return f
        say(f"== {name}")
        try: close_tabs(); sh(f"am start -n {MAIN}"); time.sleep(2); f(name)
        except Exception as e: say("   CASE ERROR", repr(e)); rows.append((name, "error", repr(e)[:80], ""))
        sh("input keyevent HOME"); time.sleep(1); return f
    return deco
def person(c, u): sh(f"am start -W -a android.intent.action.VIEW -d {shlex.quote(u)} -n {MAIN}"); time.sleep(5); tries(c)
@case("person")
def _(c): person(c, url(c))
@case("person-auto")
def _(c): person(c, url(c, True))
@case("bg-open")
def _(c): home(); tool("open", url=url(c)); turn(c)
@case("bg-auto")
def _(c): home(); tool("open", url=url(c, True)); turn(c)
@case("bg-click")
def _(c): home(); tool("open", url=url(c)); tool("click", ref=ref('"Email"')); turn(c)
@case("bg-type")
def _(c): home(); tool("open", url=url(c)); tool("type", ref=ref('"Email"'), text="a@b.c"); turn(c)
@case("bg-crosssite")
def _(c): home(); tool("open", url="http://localhost:8001/done.html?name=blank"); tool("read"); tool("open", url=url(c, True, "127.0.0.1")); turn(c)
@case("fg-open")
def _(c): tool("open", url=url(c, True)); turn(c)
@case("fg-click")
def _(c): tool("open", url=url(c)); tool("click", ref=ref('"Email"')); turn(c)
@case("off-auto")
def _(c):
    home(); sh("input keyevent KEYCODE_SLEEP"); time.sleep(4); tool("open", url=url(c, True)); tool("read")
    sh("input keyevent KEYCODE_WAKEUP"); sh("wm dismiss-keyguard"); time.sleep(2); turn(c)
@case("gone-auto")
def _(c):
    sh("settings put global always_finish_activities 1"); home(); time.sleep(3); tool("open", url=url(c, True)); tool("read")
    try: turn(c)
    finally: sh("settings put global always_finish_activities 0")
@case("again")
def _(c): home(); tool("open", url=url(c)); first_turn(); home(); tool("open", url=url(c, True)); turn(c)
@case("again-screenshot")
def _(c): home(); tool("open", url=url(c)); first_turn(); tool("screenshot"); home(); tool("open", url=url(c, True)); turn(c)
@case("again-stay")
def _(c): home(); tool("open", url=url(c)); first_turn(); tool("read"); tool("open", url=url(c, True)); turn(c)
@case("other-keyboard")
def _(c):
    home(); tool("open", url=url(c, True)); sh("am start -a android.settings.APP_SEARCH_SETTINGS"); time.sleep(4); tap((360, 150)); time.sleep(2); shot(c + "-before"); turn(c)
@case("notification")
def _(c): home(); tool("open", url=url(c, True)); turn(c, real=True)
@case("replay")
def _(c):
    # The calls made on the phone, in order.
    home(); tool("open", url="https://example.com"); tool("read"); tool("screenshot"); tool("click", ref=ref("Learn more") or ref("More information")); tool("read")
    first_turn(); tool("screenshot"); home()
    tool("open", url="https://play.google.com/console"); tool("read"); tool("open", url="https://accounts.google.com/"); turn(c, GOOGLE, real=True)
def procs(): say("   process:", re.sub(r"\s+", " ", sh(f"dumpsys activity processes {P} | grep -E 'curAdj=|isFrozen|frozen=|mCurProcState' | head -6"))[:300])
@case("slow")
def _(c):
    # Rouse lets go of the service when it's idle, and Android may freeze the browser until the notification is tapped.
    home(); tool("open", url=url(c, True)); tool("your_turn", message="Sign in"); sh("content call --uri content://%s.harness --method unbind" % P); time.sleep(90); procs()
    notification(); time.sleep(6); answer(); tries(c); give_back()
@case("slow-replay")
def _(c):
    home(); tool("open", url="https://example.com"); tool("read"); first_turn(); time.sleep(20); sh("am start -a android.settings.SETTINGS")
    sh("content call --uri content://%s.harness --method unbind" % P); time.sleep(100); procs()
    tool("open", url="https://play.google.com/console"); tool("read"); tool("open", url="https://accounts.google.com/"); tool("your_turn", message="Sign in"); time.sleep(1)
    notification(); time.sleep(6); answer(); tries(c, GOOGLE); give_back()
@case("bg-google")
def _(c): home(); tool("open", url="https://accounts.google.com/"); tool("read"); turn(c, GOOGLE)
@case("person-google")
def _(c): sh(f"am start -W -a android.intent.action.VIEW -d https://accounts.google.com/ -n {MAIN}"); time.sleep(9); tries(c, GOOGLE)
phone.choose(only, names)
print("\n| Case | Step | Keyboard | IME window visible |\n|---|---|---|---|")
for r in rows: print("|", " | ".join(map(str, r)), "|")
# The keyboard has to come up on the first tap, and the case has to finish. Later steps only look for what brings it back.
cases = {r[0] for r in rows}; good = {r[0] for r in rows if r[1] == "1 tap field" and r[2] == "KEYBOARD"} - {r[0] for r in rows if r[1] == "error"}
print(f"\n{len(good)} of {len(cases)} passed", flush=True)
sys.exit(0 if cases and good == cases else 1)
