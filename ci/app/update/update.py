"""update.py <package> <folder with the APKs> <out> <case>: puts one version of the app over another, as on a phone, and looks at what's left.

  control     proof-a-16 over itself: what any update does
  person      proof-a-16, then the rebuilt app
  waiting     the same, while a tab waits for the person; control-waiting is proof-a-16 over itself
  incognito   the same, with an Incognito tab open; control-incognito likewise
  higher      the rebuilt app with a higher version code, and then whether proof-a-16 still goes over it
  back        proof-a-16, the rebuilt app, proof-a-16 again, and the rebuilt app again
"""
import http.server, io, json, os, re, shlex, sqlite3, subprocess, sys, tarfile, threading, time, urllib.request
import xml.etree.ElementTree as ET
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "../.."))
import phone
P, APKS, OUT, CASE = sys.argv[1:]; SITE = "http://localhost:8000/"; rows = []; DATA = f"/data/data/{P}"; os.makedirs(OUT, exist_ok=True)
MAIN = f"am start -f 0x10200000 -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {P}/com.google.android.apps.chrome.Main"
TABS = 5


def adb(*a, t=90):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=t); return (r.stdout + r.stderr).decode(errors="replace").strip()
def sh(c, t=90): return re.sub("[⁨⁩]|&#829[67];", "", adb("shell", c, t=t))
def note(what, ok, detail=""):
    rows.append(ok); print("pass" if ok else "FAIL", ";", what, ";", str(detail).replace("\n", " | ")[:300], flush=True)
    if not ok: print(f"::error::{CASE}: {what}: " + str(detail).replace("\n", " | ")[:200], flush=True)
    return ok
def say(*a): print("    ", *a, flush=True)
def shot(name):
    with open(f"{OUT}/{name}.png", "wb") as f: subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, timeout=30)
def nodes():
    sh("uiautomator dump /sdcard/u.xml"); return re.findall(r"<node [^>]*>", sh("cat /sdcard/u.xml"))
def ui(text, tries=4):
    for _ in range(tries):
        for n in nodes():
            if re.search(r'(?:text|content-desc)="[^"]*' + re.escape(text), n):
                a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups()); return (a + c) // 2, (b + d) // 2
        time.sleep(1)
def tap(text, tries=4):
    p = ui(text, tries); say("tap", text, p)
    if p: sh(f"input tap {p[0]} {p[1]}"); time.sleep(2)
    return p
def top(): return sh("dumpsys activity activities | grep -m1 topResumedActivity")
def crashes(): return " | ".join(phone.crashes(sh, P).values())


class Site(http.server.BaseHTTPRequestHandler):
    """Signs in with a cookie that stays and one that's only for this session, and says what comes back."""
    def log_message(self, *a): pass
    def do_GET(self):
        path = self.path; c = self.headers.get("Cookie", ""); more = []; title = body = ""
        if path == "/signin":
            more = ["who=ada; Max-Age=31536000; HttpOnly; Path=/", "now=yes; Path=/"]; title = "Signed in page"
            body = "<h2>Signing in</h2><script>localStorage.who='ada';const r=indexedDB.open('d',1);r.onupgradeneeded=()=>r.result.createObjectStore('s').put('ada','who');r.onsuccess=()=>document.body.append(' all stored')</script>"
        elif path == "/account": title = "Account page"; body = f"<h2>{'Signed in as Ada' if 'who=ada' in c else 'Signed out'}</h2><p id=n>{'session kept' if 'now=yes' in c else 'session gone'}</p>"
        elif path.startswith("/tab/"): title = f"Tab {path[5:]}"; body = f"<h2>This is {title}</h2><div style='height:3000px'></div>"
        elif path == "/password": title = "Password page"; body = "<form method=post action=/welcome><input name=username id=u autocomplete=username><input type=password name=password id=p autocomplete=current-password><button id=b>Sign in</button></form>"
        elif path == "/form": title = "Form page"; body = "<h2>Form</h2><input aria-label=Name>"
        else: self.send_response(404); self.end_headers(); return
        self.send_response(200); self.send_header("Content-Type", "text/html")
        for m in more: self.send_header("Set-Cookie", m)
        self.end_headers(); self.wfile.write(f"<!doctype html><meta name=viewport content='width=device-width'><title>{title}</title>{body}".encode())
    def do_POST(self): self.rfile.read(int(self.headers.get("Content-Length", 0))); self.send_response(200); self.send_header("Content-Type", "text/html"); self.end_headers(); self.wfile.write(b"<title>Welcome page</title><h2>Welcome</h2>")


def devtools(path):
    adb("forward", "tcp:9222", "localabstract:chrome_devtools_remote")
    for _ in range(20):
        try: return urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:9222/json/" + path, method="PUT" if "new" in path else "GET"), timeout=20).read().decode()
        except OSError: time.sleep(1)
    raise SystemExit("FAIL ; no debug socket")
def pages(): return [t for t in json.loads(devtools("list")) if t["type"] == "page"]
def find(url): return next((t for t in pages() if t["url"] == url), None)
def cdp(page, method, **params):
    import websocket
    w = websocket.create_connection(page["webSocketDebuggerUrl"], timeout=40, suppress_origin=True); w.send(json.dumps({"id": 1, "method": method, "params": params}))
    while (r := json.loads(w.recv())).get("id") != 1: pass
    w.close(); return r.get("result", r)
def js(page, code): return cdp(page, "Runtime.evaluate", expression=code, awaitPromise=True, returnByValue=True).get("result", {}).get("value")
def view(path): sh(f"am start -a android.intent.action.VIEW -d '{SITE}{path}' --ez create_new_tab true -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(5)
def ai(tool, t=90, **args):
    out = sh(f"content call --uri content://{P}.harness --method {tool} --arg {shlex.quote(json.dumps(args))}", t=t); m = re.search(r"(?:result|harnessError)=(.*?)(?:, (?:ms|isError|harnessError)=|\}\])", out, re.S); return m[1] if m else out


def install(apk, may=True):
    out = adb("install", "-r", f"{APKS}/{apk}.apk", t=300).splitlines()[-1]; code = sh(f"dumpsys package {P} | grep -m1 versionCode").strip()
    ok = "Success" in out
    note(f"Android {'takes' if may else 'refuses'} {apk}", ok == may, f"{out[:200]} {code}")
    if ok: say(adb_settle())
    return ok
def adb_settle(): return subprocess.run(["bash", "ci/settle.sh", P], capture_output=True, text=True).stdout.strip()
def start(wait=14): sh("input keyevent HOME"); time.sleep(2); sh(MAIN); time.sleep(wait)


def write(path, change):
    """Changes a file of the app's while it's stopped, and leaves its owner and label as they are."""
    with open("/tmp/one", "wb") as f: f.write(subprocess.run(["adb", "exec-out", "cat", shlex.quote(path)], capture_output=True).stdout)
    with open("/tmp/one") as f: text = change(f.read())
    with open("/tmp/one", "w") as f: f.write(text)
    adb("push", "/tmp/one", "/data/local/tmp/one"); sh(f"cat /data/local/tmp/one > {shlex.quote(path)}")


def begin(apk, tabs=True):
    """A phone in use: the introduction answered, settings changed, signed in, tabs open."""
    install(apk); sh("logcat -b crash -c"); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS"); start()
    # Not what the questions begin with, where there's a choice.
    for text in ("Get started", "All my browsing", "Continue", "Just show it in Ralkalest", "Continue", "Do this later", "Start browsing"): tap(text)
    time.sleep(6); note("the introduction is done", "hromeTabbed" in top() or "chrome.Main" in top(), top()); sh("input keyevent HOME"); time.sleep(8); sh("am force-stop " + P)
    sh(f"cmd role add-role-holder android.app.role.BROWSER {P}")
    add = lambda *lines: lambda x: x.replace("</map>", "".join(lines) + "</map>")
    write(f"{DATA}/shared_prefs/ralkalest.xml", add('<string name="assistant">com.anthropic.claude</string>'))
    drop = lambda x: re.sub(r'\s*<(int|boolean) name="(ui_theme_setting|Chrome\.BottomBar\.GlicButtonEnabled)"[^>]*/>', "", x)
    write(f"{DATA}/shared_prefs/{P}_preferences.xml", lambda x: add('<int name="ui_theme_setting" value="2" />', '<boolean name="Chrome.BottomBar.GlicButtonEnabled" value="false" />')(drop(x)))
    def chromium(x):
        p = json.loads(x); p["enable_do_not_track"] = True
        p.setdefault("profile", {}).setdefault("content_settings", {}).setdefault("exceptions", {}).setdefault("media_stream_camera", {})["http://localhost:8000,*"] = {"last_modified": "13400000000000000", "setting": 2}
        return json.dumps(p)
    write(f"{DATA}/app_chrome/Default/Preferences", chromium)
    sh(f"am start -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(10)
    if not tabs: return
    view("signin"); view("account")
    for n in range(1, TABS + 1): view(f"tab/{n}")
    # One that has somewhere to go back to, and one in the middle in front.
    cdp(find(SITE + "tab/2"), "Page.navigate", url=SITE + "tab/2/more"); time.sleep(3)
    sh("am start -n " + P + "/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(5)
    if ui("Got it", 2): tap("Got it")  # Chromium's pop-up about its bottom toolbar, in today's app
    bookmark(); password()
    devtools("activate/" + find(SITE + "tab/3")["id"]); time.sleep(3); shot("begin")
    note("signed in, before", js(find(SITE + "account"), "document.body.innerText").startswith("Signed in as Ada"))


def bookmark():
    devtools("activate/" + find(SITE + "tab/4")["id"]); time.sleep(3); tap("Customize and control")
    if not tap("Bookmark", 1): say("the menu:", re.findall(r'(?:text|content-desc)="([^"]+)"', " ".join(nodes())))
    time.sleep(3); note("bookmarked, before", starred())


def starred():
    """Whether the menu's star says that the page of tab 4 is bookmarked."""
    devtools("activate/" + find(SITE + "tab/4")["id"]); time.sleep(4); tap("Customize and control"); x = re.findall(r'(?:text|content-desc)="([^"]+)"', " ".join(nodes())); sh("input keyevent BACK"); time.sleep(1)
    yes = any("edit bookmark" in t.lower() for t in x); yes or say("the menu:", x[:12]); return yes


def password():
    view("password"); tap_page = ui("Sign in"); js(find(SITE + "password"), "u.focus(),u.value='ada',u.dispatchEvent(new Event('input',{bubbles:true})),0")
    for box in ("u", "p"):
        at = js(find(SITE + "password"), f"(()=>{{const r={box}.getBoundingClientRect();return [r.x+r.width/2,r.y+r.height/2]}})()"); page = find(SITE + "password")
        js(page, f"{box}.value='';{box}.focus()"); cdp(page, "Input.insertText", text="ada" if box == "u" else "a secret of Ada")
    say("password form:", tap_page); cdp(find(SITE + "password"), "Runtime.evaluate", expression="b.click()", userGesture=True); time.sleep(5); tap("Save", 3); time.sleep(2); shot("password")
    say("passwords:", re.findall(r'text="([^"]+)"', " ".join(nodes()))[:12]); gone = find(SITE + "welcome"); gone and devtools("close/" + gone["id"])


def kept():
    """What the app has on disk."""
    raw = subprocess.run(["adb", "exec-out", f"cd {DATA} && tar c shared_prefs app_tabs app_chrome/Default 2>/dev/null"], capture_output=True, timeout=180).stdout; d = f"/tmp/data-{time.time()}"
    with tarfile.open(fileobj=io.BytesIO(raw)) as t: t.extractall(d, filter="data")
    def rows_of(name, query):
        for root in ("app_chrome/Default/Network", "app_chrome/Default"):
            if os.path.exists(f"{d}/{root}/{name}"):
                c = sqlite3.connect(f"{d}/{root}/{name}"); r = sorted(map(str, c.execute(query))); c.close(); return r
        return [f"no {name}"]
    shared = {}
    for f in sorted(os.listdir(f"{d}/shared_prefs")):
        if f.endswith(".xml"): shared[f.replace(P, "P")] = {e.get("name"): e.get("value") or e.text or sorted(x.text or "" for x in e) for e in ET.fromstring(re.sub(r"&#x?[0-9a-fA-F]+;", "?", open(f"{d}/shared_prefs/{f}", encoding="utf-8").read()).split("?>", 1)[-1])}
    leaves = {}
    def walk(at, x):
        if isinstance(x, dict) and x:
            for k, v in x.items(): walk(f"{at}.{k}" if at else k, v)
        else: leaves[at] = x
    with open(f"{d}/app_chrome/Default/Preferences") as f: walk("", json.load(f))
    marks = []
    for n in ("Bookmarks", "AccountBookmarks"):
        p = f"{d}/app_chrome/Default/{n}"
        if os.path.exists(p):
            with open(p) as f: marks += re.findall(r'"url": "([^"]+)"', f.read())
    return {"cookies": rows_of("Cookies", "select host_key, name, hex(encrypted_value), value, expires_utc from cookies where name='who'"), "passwords": rows_of("Login Data", "select origin_url, username_value, hex(password_value) from logins"),
            "history": [x for x in rows_of("History", "select url from urls") if "localhost" in x], "bookmarks": sorted(marks), "shared": shared, "chromium": leaves, "files": sorted(os.listdir(f"{d}/app_tabs")) if os.path.isdir(f"{d}/app_tabs") else []}


def urls(): return sorted(t["url"] + " " + t["title"] for t in pages() if "localhost" in t["url"])
def leave(): before = urls(); sh("input keyevent HOME"); time.sleep(20); return before, kept()


def compare(name, before, was, front="localhost:8000/tab/3", without=()):
    """Right after the start, and with what was there before the update."""
    shot(name); t = top(); note(f"{name}: opens in the browser, without the introduction", ("hromeTabbed" in t or "chrome.Main" in t) and not ui("Get started", 1), t); note(f"{name}: no crash", not crashes(), crashes())
    if front: note(f"{name}: the same tab in front", ui(front, 3), front)
    now = [x for x in urls() if not x.split()[0].endswith(without)] if without else urls(); note(f"{name}: all the tabs", now == before, f"{len(now)} of {len(before)}; lost {[x for x in before if x not in now]}, new {[x for x in now if x not in before]}")
    if two := find(SITE + "tab/2/more"):
        h = cdp(two, "Page.getNavigationHistory"); note(f"{name}: a tab still goes back", [e["url"] for e in h.get("entries", [])][-2:] == [SITE + "tab/2", SITE + "tab/2/more"], h.get("currentIndex"))
    view("account"); a = [t for t in pages() if t["url"] == SITE + "account"]; text = []
    for x in a: devtools("activate/" + x["id"]); time.sleep(4); text.append(js(x, "document.body.innerText"))  # one that isn't loaded doesn't answer
    note(f"{name}: still signed in", all(x and "Signed in as Ada" in x for x in text), text); say("the session's cookie:", text)
    store = js(a[0], "(async()=>{const d=await new Promise(r=>{const o=indexedDB.open('d',1);o.onsuccess=()=>r(o.result)});const v=await new Promise(r=>{const g=d.transaction('s').objectStore('s').get('who');g.onsuccess=()=>r(g.result)});return localStorage.who+' '+v})()")
    note(f"{name}: what the site stored", store == "ada ada", store)
    seen = js(a[0], "(async()=>[navigator.doNotTrack,(await navigator.permissions.query({name:'camera'})).state].join(' '))()"); note(f"{name}: Chromium's settings hold", seen == "1 denied", seen)
    note(f"{name}: still the default browser", P in sh("cmd role get-role-holders android.app.role.BROWSER")); note(f"{name}: may still notify", "POST_NOTIFICATIONS: granted=true" in sh(f"dumpsys package {P}"))
    note(f"{name}: still bookmarked", starred()); sh("input keyevent HOME"); time.sleep(15); now = kept()
    note(f"{name}: cookies on disk", was["cookies"] == now["cookies"] and was["cookies"] and not was["cookies"][0].startswith("no "), f"{len(was['cookies'])} before, {len(now['cookies'])} now")
    # Chromium only saves passwords with Google Play Services, which has them then. The container has none, so there's nothing to lose here.
    say("passwords, which need Google Play Services:", was["passwords"][:1], now["passwords"][:1])
    note(f"{name}: history on disk", set(was["history"]) <= set(now["history"]), f"{len(was['history'])} before, {len(now['history'])} now")
    a, b = was["shared"].get("ralkalest.xml", {}), now["shared"].get("ralkalest.xml", {}); own = ("use", "tell", "onboarded", "assistant"); note(f"{name}: our answers", all(a.get(k) == b.get(k) and a.get(k) for k in own), {k: (a.get(k), b.get(k)) for k in own})
    main = "P_preferences.xml"; k2 = ("ui_theme_setting", "Chrome.BottomBar.GlicButtonEnabled"); note(f"{name}: the theme and the button's switch", all(was["shared"][main].get(k) == now["shared"][main].get(k) is not None for k in k2), [now["shared"][main].get(k) for k in k2])
    for f in was["shared"]:
        gone = {k: v for k, v in was["shared"][f].items() if k not in now["shared"].get(f, {})}
        if gone: say("no longer in", f, str(gone)[:600])
        other = {k: (v, now["shared"][f][k]) for k, v in was["shared"][f].items() if k in now["shared"].get(f, {}) and now["shared"][f][k] != v}
        if other: say("other in", f, str(other)[:900])
    a, b = was["chromium"], now["chromium"]; say("Chromium's own, gone:", [k for k in a if k not in b][:40]); say("Chromium's own, other:", [k for k in a if k in b and a[k] != b[k]][:60]); say("tab files", was["files"], now["files"])
    return now


def answers(name):
    """The rebuilt app's own settings, as the person sees them."""
    sh(f"am start -n {P}/org.chromium.chrome.browser.settings.SettingsActivity"); time.sleep(5); shot(name + "-settings"); note(f"{name}: the assistant chosen", ui("Opens Test AI"), ""); tap("You and your AI"); time.sleep(3); shot(name + "-answers")
    x = " ".join(nodes()); note(f"{name}: the answers, in settings", "All my browsing" in x and "Just show it in Ralkalest" in x, re.findall(r'text="([^"]+)"', x)); sh("input keyevent BACK"); time.sleep(1); sh("input keyevent BACK"); time.sleep(1)


def over(name, apk, before, was, **more):
    install(apk); sh("logcat -b crash -c"); start(); return compare(name, before, was, **more)


threading.Thread(target=http.server.ThreadingHTTPServer(("127.0.0.1", 8000), Site).serve_forever, daemon=True).start(); adb("reverse", "tcp:8000", "tcp:8000"); print(adb("install", "-r", f"{APKS}/stub.apk")[-40:])
control = CASE.startswith("control"); new = "old" if control else "test"; what = CASE.replace("control-", "")
if what in ("control", "person"):
    begin("old"); before, was = leave(); over(CASE, new, before, was); control or answers(CASE)
elif what == "waiting":
    begin("oldh"); said = {}
    say("open:", ai("open", url=SITE + "form")[:200])
    threading.Thread(target=lambda: said.update(r=ai("your_turn", t=400, message="Please fill in your name.")), daemon=True).start(); time.sleep(8); shot("asked"); say("as asked:", re.findall(r'text="([^"]*name[^"]*)"', " ".join(nodes())))
    before, was = leave(); say("notifications before:", sh(f"dumpsys notification --noredact | grep -A25 'pkg={P}' | grep -E 'android.title|android.text=' | head -6"))
    note("the AI's tab is among them", any("/form" in x for x in before), before); install("oldh" if control else "test"); say("the AI hears:", said.get("r")); sh("logcat -b crash -c"); start()
    say("notifications after:", sh(f"dumpsys notification --noredact | grep -A25 'pkg={P}' | grep -E 'android.title|android.text=' | head -6")); note("the tab that waited, in front", ui("localhost:8000/form", 3))
    if control: say("the AI asks again:", ai("your_turn", message="Please fill in your name.")[:300] if False else ai("read")[:300])
    else:
        note("the AI has no tabs", "You have no tabs" in (r := ai("tabs")), r); note("and can't reach the one that waited", "there's no tab 1 on your shelves" in (r := ai("read", tab=1)), r)
        note("it can open it again", "Form page" in (r := ai("open", url=SITE + "form")), r); n = int(re.search(r"Tab (\d+)", r)[1]); note("and ask again", "rror" not in (r := ai("your_turn", tab=n, message="Please fill in your name.")), r); time.sleep(3); shot("asked-again"); ai("close", tab=n); time.sleep(2)
    # The AI opened the form once more, and that tab is the person's until they hand it back.
    compare(CASE, before if control else sorted(before + [x for x in before if "/form" in x]), was, front=None); control or answers(CASE)
elif what in ("newest", "restart"):
    # The tabs opened last, one of them with an address that's open already. "restart" only stops and starts the app.
    begin(new); view("tab/newest"); view("account"); print("    ", urls()); before, was = leave()
    if what == "restart": sh("am force-stop " + P); start()
    else: install(new if control else "old"); start()
    now = urls(); say("lost:", [x for x in set(before) if now.count(x) < before.count(x)], len(before), len(now)); note("the newest tab is there", find(SITE + "tab/newest")); note("every address is", set(now) == set(before))
    # Chromium drops the second tab with an address that's open already, at any start: "control-restart" shows it in today's app too.
    note("only the second copy may go", len(before) - len(now) <= 1)
elif what == "incognito":
    begin("old", tabs=False); view("tab/1"); tap("Customize and control"); tap("New Incognito tab"); time.sleep(4); shot("incognito"); say("here:", urls(), "tabs", len(pages())); sh("input keyevent HOME"); time.sleep(20); n = len(pages())
    install(new); sh("logcat -b crash -c"); start(); shot("incognito-after"); say("pages before", n, "after", len(pages()), [t["url"] for t in pages()]); note("the person's own tab", find(SITE + "tab/1")); note("no crash", not crashes(), crashes()); note("no introduction", not ui("Get started", 1))
elif what == "higher":
    begin("old"); before, was = leave(); over("higher", "higher", before, was); before, was = leave(); install("old", may=False); install("test", may=False); start(); compare("still there", before, was, front=None)
elif what == "back":
    begin("old"); before, was = leave(); over("to the new", "test", before, was)
    sh(f"am start -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(4)
    for p in ("tab/ai", "form"): r = ai("open", url=SITE + p); say("the AI opens", r[:120])
    n = int(re.search(r"Tab (\d+)", r)[1]); say("the AI asks:", ai("your_turn", tab=n, message="Please fill in your name.")[:200]); sh("input keyevent HOME"); time.sleep(20); sh("am force-stop " + P); start(); tabs = ai("tabs"); say("the AI's, after a restart:", tabs); theirs = [x for x in urls() if "/form" not in x and "tab/ai" not in x]
    sh("input keyevent HOME"); time.sleep(20); was = kept(); install("old"); sh("logcat -b crash -c"); start(); say("all tabs in the old app:", urls()); say("files:", kept()["files"]); shot("back-old")
    for t in pages():
        if "/form" in t["url"] or "tab/ai" in t["url"]: say("also there:", t["url"])
    now = compare("back to the old", theirs, was, front=None); before = sorted(set(urls())); install("test"); sh("logcat -b crash -c"); start(); compare("to the new again", before, now, front=None, without=("/form", "/tab/ai"))
    # Known: today's app doesn't keep the AI's tabs as the new one left them. They come back, but twice, and some are empty.
    again = ai("tabs"); note("the AI's tabs are back too", set(re.findall(r"localhost\S+", tabs)) <= set(re.findall(r"localhost\S+", again)), again); answers("to the new again")
note("no crash by the end", not (c := crashes()), c)
print(f"{sum(rows) if all(isinstance(x, bool) for x in rows) else sum(map(bool, rows))} of {len(rows)} passed"); sys.exit(not all(rows))
