"""check.py <package> <out dir>: uses Chromium's own screens like a person would, through the accessibility tree.

For the trial that pairs our own build of Chromium's Java with F-Droid's native code. The app is installed and started,
with ci/pairing/site on port 8000 of both the device's 127.0.0.1 and its localhost. Exits with 1 if a check fails.
"""
import json, os, re, subprocess, sys, time, urllib.request, xml.etree.ElementTree as ET
P, OUT = sys.argv[1], sys.argv[2]
PORT = os.environ.get("DEVTOOLS_PORT", "9222"); MAIN = P + "/com.google.android.apps.chrome.Main"
os.makedirs(OUT, exist_ok=True); results = []
def adb(*a): return subprocess.run(["adb", *a], capture_output=True, timeout=90).stdout
def sh(*a): return adb("shell", *a).decode(errors="replace")
def shot(name):
    with open(f"{OUT}/{name}.png", "wb") as f: f.write(adb("exec-out", "screencap", "-p"))
def nodes():
    for _ in range(4):
        sh("rm", "-f", "/data/local/tmp/u.xml"); sh("uiautomator", "dump", "/data/local/tmp/u.xml")
        try: return [dict(n.attrib) for n in ET.fromstring(sh("cat", "/data/local/tmp/u.xml")).iter("node")]
        except ET.ParseError: time.sleep(1)
    return []
def find(pattern, key, tries=8):
    for _ in range(tries):
        for n in nodes():
            if re.search(pattern, n.get(key, "")): return n
        time.sleep(1)
def tap(pattern, key="text", long=False):
    n = find(pattern, key)
    if not n: return False
    x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n["bounds"])); at = [str((x1 + x2) // 2), str((y1 + y2) // 2)]
    sh("input", "swipe", *at, *at, "900") if long else sh("input", "tap", *at)
    time.sleep(3); return True
def texts(): return [n["text"] for n in nodes() if n["text"]]
def pages():
    with urllib.request.urlopen(f"http://127.0.0.1:{PORT}/json", timeout=20) as r: return sorted(p["title"] for p in json.load(r) if p["type"] == "page")
def cards(): return sorted({m.group(1) for n in nodes() for m in [re.match(r"(?:Selected )?(Page \w+)", n["content-desc"] or n["text"])] if m})
def open_url(name):
    host = "localhost" if name == "ai" else "127.0.0.1"
    # A new application id each time makes Chromium open a new tab.
    sh("am", "start", "-n", MAIN, "-a", "android.intent.action.VIEW", "-d", f"http://{host}:8000/{name}.html",
       "--es", "com.android.browser.application_id", f"t{time.time()}"); time.sleep(6)
def switcher(): return tap("tab_switcher_button|tab_switcher_mode_tab_switcher_button", "resource-id")
def crashes():
    bad = r"F DEBUG|FATAL|JNI DETECTED|UnsatisfiedLink|E AndroidRuntime|hashes do not"
    return [l for l in adb("logcat", "-d").decode(errors="replace").split("\n") if re.search(bad, l)]
def check(name, ok, info=""):
    results.append(bool(ok)); print("pass" if ok else "FAIL", name, info, sep=" ; ", flush=True)

ALL = ["Page ai", "Page one", "Page three", "Page two"]
for n in ("one", "ai", "two", "three"): open_url(n)
before = pages(); check("pages load", set(ALL) <= set(before), before)
switcher(); time.sleep(4); got = cards()
if got != ALL:  # a card can be just out of sight
    shot("grid-first"); sh("input", "swipe", "360", "500", "360", "1000", "300"); time.sleep(2); got = sorted({*got, *cards()})
shot("grid"); check("grid shows every tab", got == ALL, got)
tap("^Close Page two tab", "content-desc"); got = cards(); check("close a tab", got == [c for c in ALL if c != "Page two"], got)
check("undo is offered", tap("^(Undo|UNDO)$")); got = cards(); check("undo brings it back", got == ALL, got); shot("undo")
tap("^Close Page two tab", "content-desc"); time.sleep(15); now = pages()
check("closed for good, and no other tab", sorted(now + ["Page two"]) == before, now)
open_url("two"); switcher(); w, h = map(int, re.findall(r"(\d+)x(\d+)", sh("wm", "size"))[-1])
for _ in range(2): sh("input", "swipe", str(w // 2), str(h * 2 // 5), str(w // 2), str(h * 4 // 5), "300"); time.sleep(1)
tap("^Page one, Tab", "content-desc", long=True); shot("tab-menu")
check("group command", tap("^Add (tab )?to (new |a )?(tab )?group"), texts()[:12]); shot("group-dialog"); tap("^(Done|Create)$")
if find("tab_group_title|dialog_container_view", "resource-id", 1): sh("input", "keyevent", "4"); time.sleep(2)
shot("group"); check("a group shows", find("tab group", "content-desc", 2), [n["content-desc"] for n in nodes() if "group" in n["content-desc"]][:3])
if not find("menu_button", "resource-id", 1): switcher()
tap("menu_button", "resource-id"); check("new Incognito tab", tap("New Incognito tab")); shot("incognito")
open_url("two"); switcher(); check("Incognito tabs open in the grid", tap("Incognito tab", "content-desc")); shot("incognito-grid")
tap("menu_button", "resource-id"); closed = tap("Close.*Incognito") and tap("^Close all tabs"); shot("incognito-closed")
check("close all Incognito tabs", closed and not find("Incognito tabs?$", "content-desc", 1) and find("standard tabs?$", "content-desc", 2))
bad = crashes(); check("no crash or native error so far", not bad, bad[:5])
# A fresh start: with asserts on, Chromium itself fails if Back is pressed in the grid after closing Incognito.
sh("am", "force-stop", P); time.sleep(2); sh("am", "start", "-W", "-n", MAIN); time.sleep(12)
tap("^Got it$")  # Chromium announcing its bottom bar, over whatever is there
switcher(); tap("menu_button", "resource-id"); shot("menu"); ok = tap("^Settings$")
if not ok:  # not in every size of this menu. Only root may start it like this.
    sh("input", "keyevent", "4"); print(sh("am", "start", "-W", "-n", P + "/org.chromium.chrome.browser.settings.SettingsActivity").strip()); time.sleep(4); ok = True
t = texts(); check("settings open", ok and "Settings" in t, t[:8]); shot("settings")
tap("Privacy and security"); t = texts(); check("a settings page opens", "Privacy Guide" in t, t[:5]); shot("privacy")
bad = crashes(); check("no crash or native error", not bad, bad[:5]); check("still running", sh("pidof", P).strip())
print(sum(results), "of", len(results), "passed"); sys.exit(0 if all(results) else 1)
