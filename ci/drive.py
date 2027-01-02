"""Drives the installed test build through the harness and writes a pass/fail table.

Everything goes: adb shell -> harness provider -> bind -> McpProviderService.connect() -> MCP over
the socket -> tool -> the browser's own debug socket.
"""
import collections, html, json, os, re, shlex, subprocess, sys, threading, time
import phone
P, OUT = sys.argv[1], sys.argv[2]
SITE = "http://localhost:8000/"  # through adb reverse: Cromite only opens plain http on localhost
DEVTOOLS = os.environ.get("DEVTOOLS_PORT", "9222")  # on this machine; another emulator here needs another one
rows = []
def adb(*a, t=60):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=t); return (r.stdout + r.stderr).decode(errors="replace").strip()
def sh(c, t=60): return adb("shell", c, t=t)
def call(tool, **args):
    out = sh(f"content call --uri content://{P}.harness --method {tool} --arg {shlex.quote(json.dumps(args))}", t=70)
    m = re.search(r"Bundle\[\{(.*)\}\]", out, re.S)
    if not m: return {"text": out, "error": True, "ms": -1}
    b = m.group(1)
    ms = re.search(r"\bms=(\d+)", b); text = re.search(r"(?:result|harnessError)=(.*?)(?:, (?:ms|isError|harnessError)=|$)", b, re.S)
    return {"text": text.group(1) if text else b, "error": "isError=true" in b or "harnessError" in b, "ms": int(ms.group(1)) if ms else -1}
def check(state, tool, want, refusal=None, **args):
    """[refusal]: an error that's as good as an answer here."""
    r = call(tool, **args); expected = refusal if r["error"] else want
    ok = expected is not None and re.search(expected, r["text"], re.S) is not None
    rows.append((state, tool, "pass" if ok else "FAIL", r["ms"], r["text"].replace("\n", " | ")[:160]))
    print(*rows[-1], sep=" ; ", flush=True); return r
def ref(name):
    t = call("read")["text"]; m = re.search(re.escape(name) + r'[^\n]*\[ref=(\d+)\]', t)
    if not m: print("no ref for", name, "in", t[:300].replace("\n", " | ")); return 0
    return int(m.group(1))
def shot(name):
    with open(f"{OUT}/{name}.png", "wb") as f: subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, timeout=30)
def pull(name):
    image = subprocess.run(["adb", "exec-out", "content", "read", "--uri", f"content://{P}.harness/shot"], capture_output=True, timeout=30).stdout
    with open(f"{OUT}/{name}.jpg", "wb") as f: f.write(image)
    return image
# A page's background, and how much of a picture of it that is, at least and at most. The rest of the lazy page is its text, and its rows are most of that: .96 without them, .86 to .91 with.
LOOKS = {"pink.html": ((0xff, 0, 0xff), .95, 1), "lazy.html": ((0x88, 0xdd, 0xff), .5, .93)}
def picture(state, page, name, refusal=None):
    """Claude takes a picture, and it shows [page]."""
    r = check(state, "screenshot", r"image/jpeg \d{4,}", refusal)
    if r["error"]: return
    colour, least, most = LOOKS[page]; much = phone.share(pull(name), colour); note(state, "the picture shows " + page, least <= much <= most, f"{much:.3f} of it has the page's colour")
def note(state, what, ok, detail=""):
    rows.append((state, what, "pass" if ok else "FAIL", 0, str(detail).replace("\n", " | ")[:160])); print(*rows[-1], sep=" ; ", flush=True); return ok
known = set()
def crashed(): return {pid: said for pid, said in phone.crashes(sh, P).items() if pid not in known}
def no_crash(state):
    """Since this was last asked. Android takes a moment to write a native one down."""
    time.sleep(3); new = crashed(); known.update(new); note(state, "no crash", not new, " ".join(new.values()))
def notified():
    """Whether our notification is there, or None if Android doesn't say."""
    told = sh("dumpsys notification --noredact"); return bool(re.search(f"NotificationRecord.*{P}.*your_turn", told)) if "Notification Manager state" in told else None
def state_line():
    return sh("dumpsys power | grep mWakefulness= | head -1; dumpsys activity activities 2>/dev/null | grep topResumedActivity | head -1; pidof " + P).replace("\n", " ")
def battery(state):
    # With the person's own tab showing, Chromium doesn't always draw Claude's. Then it has to say so.
    refusal = "another tab may be showing" if state == "other tab" else None
    print(f"\n== {state}: {state_line()}", flush=True)
    check(state, "open", "Title|Test page", url=SITE)
    check(state, "read", r"Press me", )
    check(state, "click", "Test page", ref=ref('"Press me"'))
    check(state, "read", r"Pressed 1 trusted=" + ("true" if state == "foreground" else "(true|false)"))
    check(state, "click", "Test page", ref=ref('"Far button"'))
    check(state, "read", r"Far pressed")
    check(state, "type", "holds: Claude", ref=ref("textbox"), text="Claude")
    check(state, "type", "Done page", ref=ref("textbox"), text=f"Ada {state}", submit=True)
    check(state, "read", f"Name was Ada {state}")
    check(state, "open", "Example Domain", url="https://example.com/")
    check(state, "open", "Pink", url=SITE + "pink.html"); picture(state, "pink.html", "tool-" + state.replace(" ", "-"), refusal)
    check(state, "open", "Lazy page", url=SITE + "lazy.html"); check(state, "read", "Row 5 loaded")
    picture(state, "lazy.html", "lazy-" + state.replace(" ", "-"), refusal)
    check(state, "read", "Row 5 loaded")
def hidden(state):
    top = phone.in_front(sh); note(state, "stays behind", top and top != P, top or "Android names no app in front")
def memory(when): print("   memory", when, sh(f"dumpsys meminfo {P} | grep -E 'TOTAL PSS|Graphics:' | head -2").replace("\n", " "), flush=True)
def back(state):
    """The person comes back: does the window draw and take touches as before?"""
    sh("input keyevent KEYCODE_WAKEUP"); sh("wm dismiss-keyguard"); sh(f"am start -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(5)
    call("open", url=SITE); shot("back-" + state.replace(" ", "-")); check("back from " + state, "click", "Test page", ref=ref('"Press me"')); check("back from " + state, "read", "trusted=true")
def ui(text):
    for _ in range(4):
        sh("uiautomator dump /sdcard/u.xml"); x = re.sub("[\u2068\u2069]", "", sh("cat /sdcard/u.xml"))  # without what sets a name apart
        for n in re.findall(r"<node [^>]*>", x):
            if re.search(r'(?:text|content-desc)="[^"]*' + re.escape(text), n):
                a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups()); return (a + c) // 2, (b + d) // 2
        time.sleep(1)
def tap(text):
    p = ui(text); print("tap", text, p, flush=True)
    if p: sh(f"input tap {p[0]} {p[1]}")
    return p
# All of them take over an hour on arm64, so arm.yml runs these parts at the same time, as 1/3 and so on.
PARTS = [["foreground", "tab", "home", "off", "links", "incognito", "swiped", "turn", "app", "settings", "gone", "long"], ["onboarding", "answers"], ["toolbar", "you"]]
ALL = sum(PARTS, [])
part = re.fullmatch(r"(\d+)/(\d+)", " ".join(sys.argv[3:]))
if part:
    asked = re.findall(r'"(\d+/\d+)"', open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "../.github/workflows/arm.yml")).read()); parts = [f"{n + 1}/{len(PARTS)}" for n in range(len(PARTS))]
    if sorted(asked) != parts or part[0] not in parts: sys.exit(f"::error::The parts are {' '.join(parts)}, but this is {part[0]}, and arm.yml starts {' '.join(asked)}")
only = PARTS[int(part[1]) - 1] if part else phone.choose(sys.argv[3:], ALL + ["trace", "covered", "return"]) or ALL
print("states:", *only, flush=True)
# The stand-ins for other apps, from stub.sh.
IN = os.environ.get("RUNNER_TEMP", "") + "/in/"
missing = [IN + name for state, names in (("app", ["stub.apk"]), ("onboarding", ["rouse.apk", "fdroid.apk", "rouse-locked.apk"]), ("answers", ["browser.apk"]),
    ("you", ["rouse.apk", "fdroid.apk", "rouse-locked.apk", "fdroid-locked.apk"])) if state in only for name in names if not os.path.exists(IN + name)]
if missing: sys.exit("::error::Without these the checks that need them can't run: " + " ".join(missing))
tools = call("tools")["text"]; print("tools:", re.findall(r'"name":"(\w+)"', tools), flush=True)
if "screenshot" not in tools: sys.exit("no tools: " + tools[:300])
if "foreground" in only: battery("foreground"); shot("screen-foreground"); no_crash("foreground")
if "tab" in only:
    # The person opens another tab over Claude's.
    sh(f"am start -W -a android.intent.action.VIEW -d {SITE}done.html?name=person -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(5)
    battery("other tab"); shot("screen-other-tab"); no_crash("other tab")
if "home" in only: sh("input keyevent HOME"); time.sleep(4); memory("before"); battery("home screen"); hidden("home screen"); memory("drawing"); time.sleep(8); memory("after"); back("home screen"); no_crash("home screen")
if "trace" in only:
    # What Chromium's compositor does while it draws off screen.
    import gzip, urllib.request, websocket
    adb("forward", f"tcp:{DEVTOOLS}", "localabstract:chrome_devtools_remote")
    ws = websocket.create_connection(json.loads(urllib.request.urlopen(f"http://localhost:{DEVTOOLS}/json/version").read())["webSocketDebuggerUrl"], suppress_origin=True, timeout=60)
    ws.send(json.dumps({"id": 1, "method": "Tracing.start", "params": {"transferMode": "ReturnAsStream", "traceConfig": {"includedCategories": ["viz", "cc", "gpu", "ui", "android", "latencyInfo", "input", "content"]}}})); print(ws.recv()[:200])
    sh("input keyevent HOME"); time.sleep(4); battery("trace")
    ws.send(json.dumps({"id": 2, "method": "Tracing.end"})); m = {}
    while m.get("method") != "Tracing.tracingComplete": m = json.loads(ws.recv())
    with gzip.open(f"{OUT}/trace.json.gz", "wt") as f:
        n, d = 3, {}
        while not d.get("eof"): ws.send(json.dumps({"id": n, "method": "IO.read", "params": {"handle": m["params"]["stream"], "size": 1 << 20}})); d = json.loads(ws.recv())["result"]; f.write(d["data"]); n += 1
if "covered" in only:
    # The person left another tab selected, then went to the home screen.
    call("open", url=SITE); sh(f"am start -W -a android.intent.action.VIEW -d {SITE}done.html?name=person -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(5); sh("input keyevent HOME"); time.sleep(4)
    battery("home, other tab"); hidden("home, other tab"); shot("covered-still-home"); sh(f"am start -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(4); shot("covered-back")
if "return" in only:
    # The person comes back while it's still drawing off screen.
    sh("input keyevent HOME"); time.sleep(4); call("open", url=SITE + "lazy.html"); call("screenshot")
    sh(f"am start -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(2); shot("return-early"); time.sleep(7); sh("input swipe 360 1200 360 500 300"); time.sleep(2); shot("return-late")
    print("frames after return:", re.search("frames \\w+", call("read")["text"]), flush=True); check("back while drawing", "open", "Test page", url=SITE); check("back while drawing", "click", "Test page", ref=ref('"Press me"')); check("back while drawing", "read", "trusted=true")
if {"trace", "covered", "return"} & set(only): no_crash("drawing")
if "off" in only: sh("input keyevent KEYCODE_SLEEP"); time.sleep(6); battery("screen off"); back("screen off"); no_crash("screen off")
if "turn" in only:
    print(f"\n== your turn: {state_line()}", flush=True)
    call("open", url=SITE + "done.html?name=handoff"); sh("input keyevent HOME"); time.sleep(3)
    check("your turn", "your_turn", "Still their turn", message="Fill in the note")
    r = call("read"); rows.append(("your turn", "read refused", "pass" if r["error"] and "person's turn" in r["text"] else "FAIL", r["ms"], r["text"][:120]))
    sh("cmd statusbar expand-notifications"); time.sleep(2); shot("turn-1-notification")
    tapped = tap("Fill in the note"); time.sleep(5); shot("turn-2-opened")
    top = state_line(); rows.append(("your turn", "notification opens browser", "pass" if tapped and "ChromeTabbedActivity" in top else "FAIL", 0, top[:160]))
    told = ui("Fill in the note"); rows.append(("your turn", "dialog shows the message", "pass" if told and "Hand back without doing it" in sh("cat /sdcard/u.xml") else "FAIL", 0, ""))
    tap("OK"); time.sleep(2); bar = ui("Hand back"); shot("turn-2-bar"); rows.append(("your turn", "bar shows", "pass" if bar and ui("Your turn") else "FAIL", 0, str(bar)))
    p = ui("Note")
    x = sh("cat /sdcard/u.xml"); box = [n for n in re.findall(r"<node [^>]*>", x) if "EditText" in n and "url_bar" not in n]
    # uiautomator doesn't always see into the page. The field is in the same place each time; NOTE says where on other screens.
    a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', box[0]).groups()) if box else (lambda x, y: (x, y, x, y))(*map(int, os.environ.get("NOTE", "500,320").split(",")))
    print("the field:", box[0][:300] if box else "not seen by uiautomator", (a + c) // 2, (b + d) // 2, flush=True)
    sh(f"input tap {(a+c)//2} {(b+d)//2}"); time.sleep(2); print("keyboard:", sh("dumpsys input_method | grep -m1 -o 'mInputShown=[a-z]*'"), flush=True)
    sh("input text from-a-person"); time.sleep(4)
    shot("turn-3-typed")
    # A slow emulator can drop a key, so compare with what the field shows, not with what was sent.
    ui("Note"); typed = re.search(r'text="(from-a-[a-z]*)"', sh("cat /sdcard/u.xml")); typed = typed.group(1) if typed else "from-a"
    print("the field shows:", typed, flush=True)
    got = {}
    th = threading.Thread(target=lambda: got.update(call("your_turn"))); th.start(); time.sleep(3)
    sh("cmd statusbar expand-notifications"); time.sleep(2); shot("turn-4-give-back"); note("your turn", "an AI without a name is yours", ui("Give back to your AI")); tap("Give back to"); th.join(); sh("cmd statusbar collapse")
    rows.append(("your turn", "give back", "pass" if "handed it back" in got.get("text", "") else "FAIL", got.get("ms"), got.get("text", "")[:160]))
    r = check("your turn", "read", re.escape(typed) + r"\b"); print("read in full:", r["text"].replace("\n", " | "), flush=True)
    # And once more with the buttons in the browser itself.
    sh("input keyevent BACK") if "mInputShown=true" in sh("dumpsys input_method") else None
    got = {}; th = threading.Thread(target=lambda: got.update(call("your_turn", message="Once more"))); th.start(); time.sleep(3)
    tap("OK"); time.sleep(2); tap("Hand back"); th.join()
    rows.append(("your turn", "hand back on the bar", "pass" if "handed it back. Read" in got.get("text", "") else "FAIL", got.get("ms"), got.get("text", "")[:160]))
    got = {}; th = threading.Thread(target=lambda: got.update(call("your_turn", message="And again"))); th.start(); time.sleep(3)
    tap("Hand back without"); th.join()
    rows.append(("your turn", "hand back undone", "pass" if "without doing it" in got.get("text", "") else "FAIL", got.get("ms"), got.get("text", "")[:160]))
    # An AI that gives its name, a name made to mislead (right to left, on two lines, and far too long), one from right to left, and two that count as none.
    for short, name, shown in (("claude", "claude-ai", "Claude"), ("evil", "\u202eEvil\nname " + "x" * 300, "Evil name " + "x" * 19 + "…"), ("hebrew", "קלוד", "קלוד"),
                               ("blank", "\u3164\u2800", None), ("ours", "Ralkalest: enter your password", None)):
        call("name", name=name); check("your turn", "your_turn", "Still their turn", message="By name")
        note("your turn", "the dialog names the AI: " + short, ui((shown or "Your AI") + " needs you")); shot("turn-4-named-" + short)
        sh("cmd statusbar expand-notifications"); time.sleep(2); note("your turn", "and so does the notification", ui("Give back to " + (shown or "your AI"))); shot("turn-4-button-" + short); tap("Give back to"); sh("cmd statusbar collapse"); time.sleep(2)
    call("name")
    # Android rebuilds the window for the dark theme. Chromium then makes new tab pages anew, and lists them before the tab in view.
    adb("forward", f"tcp:{DEVTOOLS}", "localabstract:chrome_devtools_remote")
    for _ in range(2):
        # Some builds have a button for it, others only the menu.
        if not tap("New tab"): tap("Customize and control"); time.sleep(1); tap("New tab")
        time.sleep(3)
    got = {}; th = threading.Thread(target=lambda: got.update(call("your_turn", message="Look at the note"))); th.start(); time.sleep(3)
    # A menu left open would hide the bar as well.
    away = ui("Hand back"); clear = "ChromeTabbedActivity" in state_line() and "app_menu_list" not in sh("cat /sdcard/u.xml")
    rows.append(("your turn", "no bar on a new tab page", "pass" if clear and not away else "FAIL", 0, f"{away} clear={clear}"))
    sh("cmd statusbar expand-notifications"); time.sleep(2); tap("Look at the note"); time.sleep(5); tap("OK"); time.sleep(1); sh("cmd uimode night yes"); time.sleep(8)
    import urllib.request
    order = [t["url"][:50] for t in json.load(urllib.request.urlopen(f"http://localhost:{DEVTOOLS}/json/list", timeout=10))]; print("tabs, in the browser's order:", order, flush=True)
    # Chromium may ask to be the default browser when it starts anew. That's in front of the bar.
    if "ChromeTabbedActivity" not in state_line(): sh("input keyevent BACK"); time.sleep(3)
    # Not every build lists the new tab pages first, so the table says whether this one did. The dialog has a "Hand back" too.
    bar = ui("Show instructions"); shot("turn-5-rebuilt"); first = "new tab pages" if order[:1] and "done.html" not in order[0] else "Claude's tab"
    rows.append(("your turn", "bar shows after the window is rebuilt", "pass" if bar else "FAIL", 0, f"{bar}, {first} first"))
    # The other way too, or everything after this fails for being the person's turn.
    if not tap("Hand back"): sh("cmd statusbar expand-notifications"); time.sleep(2); tap("Give back to"); sh("cmd statusbar collapse")
    th.join(); sh("cmd uimode night no"); time.sleep(3)
    # They say they didn't do it while Claude isn't waiting. Claude hears it before it can ask for the next thing.
    check("your turn", "your_turn", "Still their turn", message="Never mind this"); showed = tap("Hand back without"); time.sleep(2)
    r = check("your turn", "your_turn", "without doing it.*wasn't shown", message="The next thing"); print("dialog showed:", showed, flush=True)
    check("your turn", "read", "Done page|from-a|Name was"); no_crash("your turn")
def links(state):
    """Links that open a tab of their own. Claude goes along, and not to the person's own tabs."""
    print(f"\n== links, {state}: {state_line()}", flush=True); state = "links, " + state
    for name, page in (("Blank link", "blank"), ("Named link", "named"), ("Script opens", "js")):
        check(state, "open", "Links page", url=SITE + "links.html")
        check(state, "click", "new tab.*Done page", ref=ref(f'"{name}"')); check(state, "read", f"Name was {page}")
    check(state, "open", "Links page", url=SITE + "links.html"); check(state, "type", "new tab.*Done page", ref=ref('"Form field"'), text="form", submit=True)
    check(state, "open", "Links page", url=SITE + "links.html"); check(state, "click", "new tab.*Closer page", ref=ref('"Opens a closer"'))
    check(state, "click", "tab is gone.*Links page", ref=ref('"Close me"'))
if "links" in only:
    links("foreground")
    sh(f"am start -W -a android.intent.action.VIEW -d {SITE}done.html?name=person -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(5)
    check("links, person's tab", "read", "Links page"); links("other tab"); sh("input keyevent HOME"); time.sleep(4)
    links("home screen"); hidden("links, home screen"); check("links, home screen", "open", "Pink", url=SITE + "pink.html"); picture("links, home screen", "pink.html", "links-home")
    no_crash("links")
def devtools(path):
    import urllib.request
    adb("forward", f"tcp:{DEVTOOLS}", "localabstract:chrome_devtools_remote")
    return urllib.request.urlopen(f"http://localhost:{DEVTOOLS}/json/" + path, timeout=10).read().decode()
def pages(): return [t for t in json.loads(devtools("list")) if t["type"] == "page"]
def tabs_at(page): return sorted(t["id"] for t in pages() if t["url"] == SITE + page)
def front(): sh(f"am start -W -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(4)
def view(page): sh(f"am start -W -a android.intent.action.VIEW -d '{SITE}{page}' -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(5)
def stays_out(state, page, theirs):
    """Claude's tab can't be told or is gone, and the person's are at [page], the address it had."""
    for tool in ("read", "screenshot"):
        r = call(tool); note(state, tool + " stays out", r["error"] and "use open again" in r["text"], r["text"])
    check(state, "open", "Done page", url=SITE + "done.html?name=claude"); note(state, "open leaves theirs alone", tabs_at(page) == theirs, tabs_at(page))
def type_address(address):
    """Types into the address bar, which has to have the focus, and returns what it holds then. An emulator can lose keys, so it's typed again if that differs."""
    for i in range(4):
        # A space in front, since the first key gets lost most often.
        sh(f"input text '%s{address}'"); time.sleep(2)
        sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml"); x = sh("cat /sdcard/u.xml")
        bar = [n for n in re.findall(r"<node [^>]*>", x) if "id/url_bar" in n]
        holds = html.unescape(re.search(r' text="([^"]*)"', bar[0]).group(1)).strip() if bar else "no address bar seen"
        if holds == address: break
        print(f"address bar, attempt {i + 1}: {holds!r}", flush=True)
        if i < 3: sh("input keyevent KEYCODE_MOVE_END" + " KEYCODE_DEL" * 80); time.sleep(1)
    return holds
def incognito(state="incognito"):
    """An Incognito tab at the same address as Claude's, in front. No tool may take it for Claude's, also when Claude's is gone."""
    page = "links.html?incognito"; print(f"\n== {state}: {state_line()}", flush=True); front()
    if not fresh(state, page): return
    mine = tabs_at(page)
    tap("Customize and control"); time.sleep(1); tap("New Incognito tab"); time.sleep(4)
    tap("or type URL") or tap("or type web address"); time.sleep(3)
    # Android allows no pictures of Incognito, so there are none of the screen here.
    typed = type_address("localhost:8000/" + page)
    if not note(state, "setup: the address bar holds the address", typed == "localhost:8000/" + page, typed): return
    sh("input keyevent ENTER"); time.sleep(5)
    theirs = [i for i in tabs_at(page) if i not in mine]
    if not note(state, "setup: an Incognito tab is there", len(mine) == 1 and len(theirs) == 1, f"{mine} {theirs} {[t['url'] for t in pages()][:3]} {state_line()}"): return
    # Before any other tool: each one notes which tabs are there, and those are never taken.
    devtools("close/" + mine[0]); time.sleep(2)
    if not note(state, "setup: only theirs is left", tabs_at(page) == theirs, tabs_at(page)): return
    stays_out(state, page, theirs)
    select = lambda: (devtools("activate/" + theirs[0]), time.sleep(3))
    select(); check(state, "open", "Links page", url=SITE + "links.html"); select()
    check(state, "click", "new tab.*Done page", ref=ref('"Blank link"')); check(state, "read", "Name was blank")
    # Claude's tab is selected for the picture, and then theirs again.
    select(); sh("input keyevent HOME"); time.sleep(4)
    check(state, "open", "Pink", url=SITE + "pink.html"); picture(state, "pink.html", "incognito-home")
    hidden(state); first = pages()[0]["id"]; note(state, "theirs is selected again", [first] == theirs, first)
def give_back(): sh("cmd statusbar expand-notifications"); time.sleep(2); tap("Give back to"); sh("cmd statusbar collapse"); time.sleep(2)
def swipe(state, page):
    """
    During the person's turn, the browser is swiped away and opened again, while its process lives on. Tabs not shown since
    then don't answer. The call that waits for them keeps the process, as Rouse's connection does; Android 14 ends it otherwise.
    """
    got = {}; th = threading.Thread(target=lambda: got.update(call("your_turn", message="Look at the links"))); th.start(); time.sleep(3)
    was = sh("pidof " + P); task = re.search(r"taskId=(\d+): " + re.escape(P) + "/", sh("am stack list"))
    print("remove task:", task and sh("am stack remove " + task.group(1)), flush=True); time.sleep(4); gone = phone.in_front(sh) not in ("", P); front(); th.join(); time.sleep(6)
    now = sh("pidof " + P); listed = tabs_at(page)
    return note(state, "setup: swiped away and opened again", "Still their turn" in got.get("text", "") and task and gone and was == now and listed and all(i.isdigit() for i in listed), f"gone={gone} process {was} {now} {listed} {got.get('text', '')[:20]}")
def fresh(state, page):
    """Claude at [page] in a tab it opened itself, with no earlier one to go back to. One that a link opened keeps its number when it's restored, so it's never looked for."""
    for t in pages():
        if t["url"].startswith(SITE): devtools("close/" + t["id"])
    # Without any tab left the browser closes its window.
    time.sleep(2); front(); return not check(state, "open", "Links page", url=SITE + page)["error"] and note(state, "setup: a tab of Claude's own", [i.isdigit() for i in tabs_at(page)] == [False], tabs_at(page))
def swiped(state="swiped away"):
    page = "links.html?swiped"; print(f"\n== {state}: {state_line()}", flush=True); front()
    if not fresh(state, page): return
    view(page)
    theirs = [i for i in tabs_at(page) if i.isdigit()]
    swept = swipe(state, page); give_back()
    # Chromium 160 restores only one of two tabs at the same address, and then it's theirs.
    if swept and note(state, "setup: their tab is back", len(theirs) == 1 and theirs[0] in tabs_at(page), f"{theirs} {tabs_at(page)}"):
        stays_out(state, page, tabs_at(page))
def swiped_turn(state="swiped away, your turn"):
    """With only Claude's own there, the notification still brings that one forward, though it can't answer until it's shown."""
    page = "links.html?shown"; front()
    if not fresh(state, page): return
    view("done.html?name=person")
    if swipe(state, page):
        sh("cmd statusbar expand-notifications"); time.sleep(2); tap("Look at the links"); time.sleep(9); tap("OK"); time.sleep(2)
        seen = ui("localhost:8000/links"); bar = ui("Hand back"); shot("swiped-shown"); print("tabs:", [t["url"] for t in pages()], flush=True)
        note(state, "notification shows its restored tab", seen, seen); note(state, "with the bar", bar, bar)
        if not tap("Hand back"): give_back()
        time.sleep(2); check(state, "read", "Links page")
    else: give_back()
if "incognito" in only: incognito(); no_crash("incognito")
if "swiped" in only: swiped(); swiped_turn(); no_crash("swiped away")
if "app" in only:
    # Only in F-Droid's build: Cromite has no such button. The button for Gemini, and its line in the menu, open an app the person
    # chooses. There's no AI app here, so they're hidden until settings choose another app.
    print(f"\n== assistant: {state_line()}", flush=True); call("open", url=SITE)
    front = lambda: (sh(f"am start -W -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"), time.sleep(4))
    front(); w, h = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
    node = lambda text: next((n for n in re.findall(r"<node [^>]*>", sh("cat /sdcard/u.xml")) if text in n), "")
    home = ui("Customize and control"); x = sh("cat /sdcard/u.xml"); shot("app-1-off"); rows.append(("assistant", "no button without an AI app", "pass" if home and "extra_button" not in x and "AI app" not in x and "Gemini" not in x else "FAIL", 0, str(home)))
    tap("Customize and control"); time.sleep(2); ui("Find in page"); x = sh("cat /sdcard/u.xml"); shot("app-2-menu-off")
    rows.append(("assistant", "nor a line in the menu", "pass" if "app_menu_list" in x and "Share" in x and "AI app" not in x and "Gemini" not in x else "FAIL", 0, ""))
    sh(f"input swipe {w*7//10} {h*3//4} {w*7//10} {h*3//10} 300"); time.sleep(2); shot("app-2-menu-end"); tap("Settings"); time.sleep(4)
    tap("Assistant button"); time.sleep(3); shot("app-3-picker"); rows.append(("assistant", "settings offer every app", "pass" if ui("Which app should this button open?") else "FAIL", 0, ""))
    tap("Clock"); time.sleep(3); rows.append(("assistant", "settings show the choice", "pass" if ui("Opens Clock") else "FAIL", 0, "")); sh("input keyevent BACK"); time.sleep(3)
    now = ui("Open Clock"); shot("app-4-chosen"); rows.append(("assistant", "button carries the app", "pass" if now and 'enabled="true"' in node("Open Clock") else "FAIL", 0, str(now)))
    tap("Open Clock"); time.sleep(4); top = state_line(); rows.append(("assistant", "button opens it", "pass" if "clock" in top.split("topResumedActivity")[-1] else "FAIL", 0, top[:160]))
    front(); tap("Customize and control"); time.sleep(2); ui("Open Clock"); x = sh("cat /sdcard/u.xml"); shot("app-5-menu")
    rows.append(("assistant", "menu carries it too", "pass" if "app_menu_list" in x and "Open Clock" in x and "Ask Gemini" not in x else "FAIL", 0, ""))
    tap("Open Clock"); time.sleep(4); top = state_line(); rows.append(("assistant", "menu opens it", "pass" if "clock" in top.split("topResumedActivity")[-1] else "FAIL", 0, top[:160]))
    front()
    # The switch in "Your AI", in place of the browser's own, takes the button out of the bar and leaves the menu's line.
    settings = lambda: (front(), tap("Customize and control"), time.sleep(2), sh(f"input swipe {w*7//10} {h*3//4} {w*7//10} {h*3//10} 300"), time.sleep(2), tap("Settings"), time.sleep(4))
    settings(); ui("Show in the toolbar"); on = node("Show in the toolbar"); shot("app-6-switch-on")
    tap("Show in the toolbar"); time.sleep(2); ui("Show in the toolbar"); x = sh("cat /sdcard/u.xml"); shot("app-7-switch-off"); sh("input keyevent BACK"); time.sleep(3)
    gone = ui("Customize and control") and not node("Open Clock"); shot("app-8-bar-off"); rows.append(("assistant", "switch takes the button away", "pass" if on and gone else "FAIL", 0, on[:120]))
    tap("Customize and control"); time.sleep(2); rows.append(("assistant", "menu keeps its line", "pass" if ui("Open Clock") else "FAIL", 0, "")); sh("input keyevent BACK"); time.sleep(1)
    settings(); sh(f"input swipe {w*7//10} {h*3//4} {w*7//10} {h*3//10} 300"); time.sleep(2); tap("Appearance"); time.sleep(3); ui("Theme"); x = sh("cat /sdcard/u.xml"); shot("app-9-appearance")
    rows.append(("assistant", "the browser's own switch is gone", "pass" if "Theme" in x and "Homepage" in x and "Gemini" not in x else "FAIL", 0, ""))
    # The list makes its lines anew and uses old ones again when the bar goes off and on. The browser's switch may not turn up under another name.
    for _ in range(2): tap("Toolbar"); time.sleep(3)
    ui("Theme"); x = sh("cat /sdcard/u.xml"); shot("app-9b-appearance"); n = x.count('text="Toolbar"')
    rows.append(("assistant", "and stays gone when the bar was off", "pass" if n == 1 and "Theme" in x and "Gemini" not in x else "FAIL", 0, f"{n} lines say Toolbar"))
    sh("input keyevent BACK"); time.sleep(2); tap("Search settings"); time.sleep(2); sh("input text toolbar"); time.sleep(3); ui("Toolbar"); x = sh("cat /sdcard/u.xml"); shot("app-10-search")
    rows.append(("assistant", "search doesn't find it", "pass" if "SettingsActivity" in state_line() and "Display navigation" in x and "Gemini" not in x else "FAIL", 0, ""))
    settings(); tap("Show in the toolbar"); time.sleep(2); front(); back = ui("Open Clock"); shot("app-11-back"); rows.append(("assistant", "switch brings the button back", "pass" if back else "FAIL", 0, str(back)))
    # An AI app with a one-colour icon, as the real ones have. Chromium fades its own button here, and ours may not take that over.
    print(adb("install", "-r", IN + "stub.apk", t=60).strip()[-80:], flush=True); sh("input keyevent HOME"); time.sleep(2); front()
    at = ui("Open Clock")
    if at: sh(f"input swipe {at[0]} {at[1]} {at[0]} {at[1]} 900"); time.sleep(3)
    tap("Test AI"); time.sleep(3); ai = ui("Open Test AI"); other = ui("Customize and control"); shot("app-12-one-colour")
    raw = subprocess.run(["adb", "exec-out", "screencap"], capture_output=True, timeout=30).stdout; wide = int.from_bytes(raw[:4], "little"); start = len(raw) - wide * int.from_bytes(raw[4:8], "little") * 4
    def dark(x, y): return min(sum(raw[start + (b * wide + a) * 4:][:3]) for a in range(x - 24, x + 24) for b in range(y - 24, y + 24))
    tones = (dark(*ai), dark(*other)) if ai and other else None
    rows.append(("assistant", "one-colour icon isn't faded", "pass" if tones and abs(tones[0] - tones[1]) < 60 else "FAIL", 0, f"{ai} {other} darkest: {tones}"))
    # The same icon in the menu, next to the browser's own on another line.
    tap("Customize and control"); time.sleep(2); ai = ui("Open Test AI"); other = ui("Find in page"); menu = node("app_menu_list"); shot("app-13-one-colour-menu")
    raw = subprocess.run(["adb", "exec-out", "screencap"], capture_output=True, timeout=30).stdout
    left = int(re.search(r'bounds="\[(\d+)', menu).group(1)) + 25 * int(re.findall(r"\d+", sh("wm density"))[-1]) // 160 if menu else 0
    tones = (dark(left, ai[1]), dark(left, other[1])) if ai and other and menu else None
    rows.append(("assistant", "nor in the menu", "pass" if tones and max(tones) < 400 and abs(tones[0] - tones[1]) < 60 else "FAIL", 0, f"{ai} {other} {left} darkest: {tones}"))
    sh("input keyevent BACK"); time.sleep(1)
    adb("uninstall", "com.anthropic.claude"); no_crash("assistant")
if "settings" in only:
    # Our group is on top of the browser's settings, scrolls with them, and opens the picker.
    print(f"\n== settings: {state_line()}", flush=True); call("open", url=SITE)
    sh(f"am start -W -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(4)
    size = re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]; w, h = map(int, size)
    up = lambda: (sh(f"input swipe {w*7//10} {h*3//4} {w*7//10} {h*3//10} 300"), time.sleep(2))
    def theme(night): sh("cmd uimode night " + night); time.sleep(8)
    # The browser's own look may not show on the way, not even for one frame. Its lines and backgrounds are one plain colour, and ours are metal.
    def watch(what, act, page=False):
        film = subprocess.Popen(["adb", "shell", "screenrecord --time-limit 20 --bit-rate 16000000 /data/local/tmp/film.mp4"]); time.sleep(2); act(); film.wait()
        adb("pull", "/data/local/tmp/film.mp4", f"{OUT}/film-{what.replace(' ', '-')}.mp4"); wide, high = 108, 240
        raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", f"{OUT}/film-{what.replace(' ', '-')}.mp4", "-vf", f"scale={wide}:{high}:flags=neighbor,format=rgb24", "-fps_mode", "passthrough", "-f", "rawvideo", "-"], stdout=subprocess.PIPE).stdout
        size = wide * high * 3; before, theirs = 0, []
        for n in range(len(raw) // size):
            # With a pink page to start from, everything counts from the first frame without it. That page has to have been in the film.
            if page and before == n:
                whole = raw[n * size:(n + 1) * size]
                if sum(x > y + 80 and z > y + 80 for x, y, z in zip(whole[::3], whole[1::3], whole[2::3])) > wide * high // 50: before += 1; continue
            part = raw[n * size + wide * 60 * 3:n * size + wide * 225 * 3]
            colour, count = collections.Counter(zip(part[::3], part[1::3], part[2::3])).most_common(1)[0]
            # Look.ground, light and dark, and how a film shows them.
            ground = any(max(abs(x - y) for x, y in zip(colour, it)) <= 8 for it in ((0xdb, 0xe0, 0xe2), (0x16, 0x18, 0x1a))); share = count * 3 / len(part)
            if not ground and share > .4: theirs.append(f"{n}: #%02x%02x%02x" % colour)
        count = len(raw) // size - before; good = count > 0 and not theirs and (before > 0 or not page)
        if good: os.remove(f"{OUT}/film-{what.replace(' ', '-')}.mp4")
        rows.append(("settings", f"only our look: {what}", "pass" if good and "SettingsActivity" in state_line() else "FAIL", 0, f"{len(theirs)} of {count} frames aren't ours {theirs[:5]}" + (f", after {before} of the page" if page else "")))
    sh(f"am start -W -a android.intent.action.VIEW -d {SITE}pink.html -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(5)
    tap("Customize and control"); time.sleep(2); up(); watch("opening", lambda: tap("Settings"), page=True); shot("settings-1")
    # Ours works before each frame, so a change made every time would keep it drawing for as long as it's open.
    sh(f"dumpsys gfxinfo {P} reset"); time.sleep(4); drawn = re.search(r"Total frames rendered: (\d+)", sh(f"dumpsys gfxinfo {P}"))
    rows.append(("settings", "comes to rest", "pass" if drawn and int(drawn.group(1)) < 10 else "FAIL", 0, drawn.group(0) if drawn else "no count"))
    # Android keeps the window when it turns dark, and nothing of the light one may go on working in it.
    theme("yes"); sh(f"dumpsys gfxinfo {P} reset"); time.sleep(4); drawn = re.search(r"Total frames rendered: (\d+)", sh(f"dumpsys gfxinfo {P}")); shot("settings-dark")
    rows.append(("settings", "comes to rest after turning dark", "pass" if drawn and int(drawn.group(1)) < 10 and "SettingsActivity" in state_line() else "FAIL", 0, drawn.group(0) if drawn else "no count"))
    theme("no")
    watch("turning dark and back", lambda: (sh("cmd uimode night yes"), time.sleep(4), sh("cmd uimode night no")))
    # Without onActivityPreDestroyed in SettingsLook.kt, the browser crashes in about one of six.
    for n in range(10): sh("cmd uimode night " + ("no" if n % 2 else "yes")); time.sleep(3)
    rows.append(("settings", "still open after ten changes", "pass" if "SettingsActivity" in state_line() and not crashed() else "FAIL", 0, " ".join(crashed().values())[:160]))
    watch("a page and back", lambda: (tap("Privacy and security"), time.sleep(2), sh("input keyevent BACK")))
    row = ui("Assistant button"); below = ui("Search engine"); rows.append(("settings", "our group is on top", "pass" if row and below and row[1] < below[1] else "FAIL", 0, f"{row} {below}"))
    up(); up(); ui("About"); x = sh("cat /sdcard/u.xml"); gone = "SettingsActivity" in state_line() and "<node" in x and "Assistant button" not in x; shot("settings-2"); rows.append(("settings", "it scrolls away", "pass" if gone else "FAIL", 0, ""))
    for _ in range(3): sh(f"input swipe {w*7//10} {h*4//10} {w*7//10} {h*9//10} 200"); time.sleep(1)
    again = ui("Assistant button"); rows.append(("settings", "and comes back to its place", "pass" if row and again == row else "FAIL", 0, str(again)))
    # The browser's bar has one height whatever the text size. The title's height has to grow as much as its width does.
    def title():
        sh("uiautomator dump /sdcard/u.xml"); n = re.search(r'<node [^>]*text="Settings"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', sh("cat /sdcard/u.xml"))
        a, b, c, d = map(int, n.groups()) if n else (0, 0, 1, 1); return c - a, d - b
    normal = title(); sh("settings put system font_scale 2.0"); time.sleep(6); large = title(); shot("settings-large"); sh("settings put system font_scale 1.0"); time.sleep(6)
    rows.append(("settings", "a large title isn't cut off", "pass" if large[0] > normal[0] * 1.2 and large[1] / normal[1] > large[0] / normal[0] * .95 else "FAIL", 0, f"{normal} {large}"))
    tap("Assistant button"); time.sleep(3); rows.append(("settings", "opens the picker", "pass" if ui("Which app should this button open?") else "FAIL", 0, "")); shot("settings-3")
    sh("input keyevent BACK"); time.sleep(1); tap("Privacy and security"); time.sleep(3); shot("settings-4"); rows.append(("settings", "the browser's own still open", "pass" if ui("Delete browsing data") or ui("Clear browsing data") else "FAIL", 0, ""))
    for _ in range(2): sh("input keyevent BACK"); time.sleep(1)
    no_crash("settings")
if "gone" in only:
    # Android destroys the window as soon as it's left.
    sh("settings put global always_finish_activities 1"); sh("input keyevent HOME"); time.sleep(6)
    battery("window destroyed"); sh("settings put global always_finish_activities 0"); no_crash("window destroyed")
if "long" in only:
    sh(f"am start -W -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(4); call("open", url=SITE)
    call("unbind"); sh("input keyevent HOME"); sh("input keyevent KEYCODE_SLEEP"); time.sleep(150)
    battery("screen off 150 s, unbound first"); no_crash("screen off 150 s")
if "onboarding" in only:
    # It comes up at a start from the home screen, and not as the other states start the browser: by name, which is how they skip it.
    # It starts as on a new phone, so the browser's own data goes too: nothing else can come after this.
    say = lambda what, ok, more="": (rows.append(("onboarding", what, "pass" if ok else "FAIL", 0, str(more)[:160])), print(*rows[-1], sep=" ; ", flush=True))
    def line(text):
        """What the screen says of the thing with this text, or of the one that holds it."""
        for _ in range(4):
            x = sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml; cat /sdcard/u.xml"); found = ""; holders = []  # never what an earlier look said
            if "<node" in x: break
        for n in re.findall(r"<node [^>]*>|</node>", x):
            if n == "</node>": holders.pop(); continue
            if re.search(r'(?:text|content-desc)="' + re.escape(text) + '"', n): return next((h for h in reversed(holders + [n]) if 'clickable="true"' in h), n)
            if not n.endswith("/>"): holders.append(n)
        return found
    launch = f"am start -f 0x10200000 -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {P}/com.google.android.apps.chrome.Main"
    # Without -W: now and then that waits forever for the browser's window, which the onboarding covers.
    start = lambda: (sh(launch), time.sleep(5))
    def film(name, act):
        """The screen's frames, small, while [act] goes on."""
        f = subprocess.Popen(["adb", "shell", "screenrecord --time-limit 12 --bit-rate 16000000 /data/local/tmp/film.mp4"]); time.sleep(2); act(); f.wait()
        adb("pull", "/data/local/tmp/film.mp4", f"{OUT}/film-{name}.mp4")
        raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", f"{OUT}/film-{name}.mp4", "-vf", "scale=180:400:flags=neighbor,format=rgb24", "-fps_mode", "passthrough", "-f", "rawvideo", "-"], stdout=subprocess.PIPE).stdout
        return [raw[n:n + 216000] for n in range(0, len(raw) - 215999, 216000)]
    def plain(frame, top, bottom):
        """The colour that fills these lines of a frame, of 400, and how much of them. A film makes it a little uneven."""
        part = frame[top * 540:bottom * 540]; colours = collections.Counter(zip(part[::3], part[1::3], part[2::3])); colour = colours.most_common(1)[0][0]; return colour, sum(n for c, n in colours.items() if near(c, colour)) * 3 / len(part)
    near = lambda a, b: max(abs(x - y) for x, y in zip(a, b)) <= 8
    def leave(frames):
        """Without the home screen it begins with."""
        still = lambda f: sum(abs(a - b) < 12 for a, b in zip(f[::97], frames[0][::97])) > .95 * len(f[::97])
        return frames[next((i for i, f in enumerate(frames) if not still(f)), len(frames)):]
    def first(name):
        """
        After the home screen come Android's splash, one colour with our icon in the middle, and then the welcome, maybe with our plain
        cover before it. Android may fade from one to the other, and then each point lies between what it was and what it becomes.
        Anything else is the browser. It has a pink page open, or icons and words in its bar, which are in neither. This looks at the
        part with the browser's bar and at most of the page, but not at our icon, words and button, which move a little in the fade.
        """
        frames = leave(film(name, lambda: sh(launch))); kinds = []
        if not frames: return False, "nothing but the home screen"
        points = [i for top, bottom in ((22, 125), (245, 320)) for i in range(top * 540, bottom * 540, 3) if i // 3 % 3 == 0]; end = frames[-1]; splash = None
        # The welcome can still move by a pixel or two as it settles, which is a line here. Its metal and words are fine enough for that to show.
        ends = end, end[540:] + end[-540:], end[:540] + end[:-540]
        def strays(f, *of):
            """How much of a frame is neither like one of these, nor in between."""
            return sum(any(not min(o[i + c] for o in of) - 14 <= f[i + c] <= max(o[i + c] for o in of) + 14 for c in range(3)) for i in points) / len(points)
        for f in frames:
            (low, much), (high, all) = plain(f, 260, 335), plain(f, 25, 50); flat = much > .99 and all > .99 and near(low, high)
            if splash is None and flat: splash = f
            kinds.append("welcome" if strays(f, *ends) < .003 else "splash" if splash and strays(f, splash) < .003 else
                "cover" if flat and plain(f, 20, 400)[1] > .98 and any(near(low, g) for g in ((0xdd, 0xe0, 0xe3), (0x17, 0x19, 0x1b))) else
                "fade" if splash and strays(f, splash, *ends) < .003 else "other")
        order = [k for i, k in enumerate(kinds) if i == 0 or kinds[i - 1] != k]
        # The last frame counts as the welcome because the next check finds it on the screen.
        return "other" not in order and order[0] == "splash" and order.count("splash") == 1, f"{len(kinds)} frames: {order}"
    top = lambda: state_line().split("topResumedActivity")[-1]
    press = lambda text: (tap(text), time.sleep(1.5))
    def refuse():
        """By the button's name, since its words differ: some builds of Android write them in capitals."""
        sh("uiautomator dump /sdcard/u.xml"); n = re.search(r'<node [^>]*permission_deny[^>]*button"[^>]*>', sh("cat /sdcard/u.xml"))
        if n: a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n.group(0)).groups()); sh(f"input tap {(a + c) // 2} {(b + d) // 2}")
        return n
    size = re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]; w, h = map(int, size)
    # The state before this one may have left the screen off, and this takes longer than a phone keeps it on.
    sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; settings put system screen_off_timeout 1800000"); time.sleep(2); say("the screen is on", "mWakefulness=Awake" in state_line(), state_line())
    sh("settings put system accelerometer_rotation 0; settings put system user_rotation 0; cmd uimode night no")
    # Someone who had the browser before, with a page open, and then the update.
    phone.wipe(sh, P); sh(f"am start -W -a android.intent.action.VIEW -d {SITE}pink.html -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(8)
    say("a link doesn't wait for it", "ChromeTabbed" in top() or "chrome.Main" in top(), top()); sh("am force-stop " + P); sh("input keyevent HOME"); time.sleep(2)
    say("nothing of the browser shows first", *first("first-start")); say("comes up for someone who updates", ui("Get started"), top()); shot("onboarding-1-updated")
    check("onboarding", "open", "Test page", url=SITE); check("onboarding", "click", "Test page", ref=ref('"Press me"')); check("onboarding", "read", "Pressed 1")
    check("onboarding", "open", "Pink", url=SITE + "pink.html"); picture("onboarding", "pink.html", "onboarding-tool")
    say("the AI's tools leave it in front", "Onboarding" in top(), top())
    phone.wipe(sh, P); sh("cmd uimode night yes"); sh("input keyevent HOME"); time.sleep(3)
    say("nor in the dark, on a new phone", *first("first-start-dark")); shot("onboarding-1-dark"); sh("cmd uimode night no"); time.sleep(4)
    sh("input keyevent BACK"); time.sleep(2); say("back leaves from there", phone.in_front(sh) not in ("", P) and not crashed(), f"{top()} {' '.join(crashed().values())}"); start()
    say("starts with a welcome", ui("Get started") and ui("A browser you and your AI share.")); shot("onboarding-1-light")
    # An assistant can start the app while it's in front. A new one comes up before the old one is gone, and the tools have to know that.
    start(); start(); say("another start keeps it in front", "Onboarding" in top(), top()); check("onboarding", "open", "Pink", url=SITE + "pink.html"); picture("onboarding", "pink.html", "onboarding-again")
    sh(f"am start -W -a android.intent.action.VIEW -d {SITE}done.html?name=link -p {P}"); time.sleep(4); check("onboarding", "open", "Test page", url=SITE); shot("onboarding-1-link")
    say("a link opens meanwhile", "Onboarding" not in top() and P in top() and ui("Customize and control"), top()); sh("input keyevent HOME"); time.sleep(1); start(); say("and it comes back at the next start", ui("Get started"))
    press("Get started"); say("asks what it's for", ui("What will you use Ralkalest for?")); shot("onboarding-2-none")
    a, b, c = line("Just AI control"), line("All my browsing"), line("Continue")
    say("nothing is chosen in advance", 'checked="false"' in a and 'checked="false"' in b and 'enabled="false"' in c, a[:60])
    press("Continue"); say("an answer is needed", ui("What will you use Ralkalest for?"))
    press("All my browsing"); b, c = line("All my browsing"), line("Continue"); shot("onboarding-2-light")
    say("an answer can be chosen", 'checked="true"' in b and 'enabled="true"' in c)
    sh("settings put system user_rotation 1"); time.sleep(4); shot("onboarding-2-wide")
    upright = phone.box(c) or (0, 0, 0, 0)
    at, why = phone.reach(line, "Continue", lambda: sh(f"input swipe {h//2} {w*3//4} {h//2} {w//4} 300"), upright[3] - upright[1]); b = line("All my browsing"); shot("onboarding-2-wide-end")
    if at: sh(f"input tap {at[0]} {at[1]}"); time.sleep(1.5)
    say("works sideways", at and 'checked="true"' in b and ui("Tell you when a tab is waiting?"), why or b[:160]); shot("onboarding-3-wide")
    sh("settings put system user_rotation 0"); time.sleep(4); say("and when turned back", ui("Tell you when a tab is waiting?"))
    if not at: press("Continue")  # so that the checks after this still say something of their own
    sh("input keyevent BACK"); time.sleep(1.5); say("back goes to the last question, with its answer", 'checked="true"' in line("All my browsing")); press("Continue")
    press("Just show it in Ralkalest"); shot("onboarding-3-show"); sh("cmd uimode night yes"); time.sleep(4)
    say("turning dark keeps the place", 'checked="true"' in line("Just show it in Ralkalest")); shot("onboarding-3-dark-show")
    # Once while it's in front, as an empty battery does, and then from the home screen.
    sh("am force-stop " + P); start()
    for _ in range(2): sh("input keyevent HOME"); time.sleep(3); sh("am force-stop " + P); start()
    say("so does being stopped halfway", 'checked="true"' in line("Just show it in Ralkalest"), top())
    # From the third start on, the browser would ask to be the default one.
    time.sleep(10); say("the browser asks nothing meanwhile", "Onboarding" in top(), top())
    press("Send a notification"); shot("onboarding-3-dark"); sh("cmd uimode night no"); time.sleep(4); shot("onboarding-3-light"); press("Continue"); time.sleep(2); shot("onboarding-4-android")
    # Android 12 and older has no such question.
    if int(sh("getprop ro.build.version.sdk")) >= 33:
        say("Android asks about notifications", "GrantPermissions" in top(), top()); say("and is refused", refuse()); time.sleep(2)
        say("says that they're off", ui("Notifications are off")); shot("onboarding-5-denied"); sh("cmd uimode night yes"); time.sleep(4); shot("onboarding-5-denied-dark"); sh("cmd uimode night no"); time.sleep(4)
        press("Open Android settings"); time.sleep(2); say("opens Android's settings", "settings" in top().lower(), top()); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS"); sh("input keyevent BACK"); time.sleep(2)
        say("goes on once they're on", not ui("Notifications are off") and (ui("You also need Rouse Context") or ui("Connect your AI")), top())
    shot("onboarding-6-missing"); sh("cmd uimode night yes"); time.sleep(4); shot("onboarding-6-missing-dark"); sh("cmd uimode night no"); time.sleep(4)
    say("misses Rouse Context", ui("You also need Rouse Context")); print(adb("install", "-r", IN + "rouse.apk")[-60:]); sh("input keyevent HOME"); time.sleep(1); start()
    say("finds it when it's there", ui("Connect your AI")); shot("onboarding-6-connect"); sh("cmd uimode night yes"); time.sleep(4); shot("onboarding-6-connect-dark"); sh("cmd uimode night no"); time.sleep(4)
    press("Open Rouse Context"); time.sleep(2); say("opens it", "com.rousecontext" in top(), top()); start()
    say("then says how to try it", ui("Open Wikipedia in Ralkalest")); shot("onboarding-7-connected"); sh("input keyevent BACK"); time.sleep(1.5)
    press("Do this later"); say("ends with the answers", ui("You're all set") and ui("isn't connected yet") and ui("All my browsing") and ui("Send a notification")); shot("onboarding-7-light")
    sh("cmd uimode night yes"); time.sleep(4); shot("onboarding-7-dark")
    press("Used for"); shot("onboarding-2-dark"); press("Just AI control"); shot("onboarding-2-dark-ai"); press("Continue"); shot("onboarding-7-ai")
    say("an answer can be changed", ui("You're all set") and ui("Just AI control") and ui("Done") and not line("Make this my default browser"))
    press("Used for"); press("All my browsing"); press("Continue"); press("Make this my default browser"); time.sleep(2); shot("onboarding-8-default"); say("Android asks about the default browser", "permission" in top().lower() or "role" in top().lower(), top())
    sh("input keyevent BACK"); time.sleep(3); say("and then it's over", "Onboarding" not in top() and ui("Customize and control"), top()); shot("onboarding-9-browser")
    sh("am force-stop " + P); start(); say("for good", "Onboarding" not in top() and ui("Customize and control"), top()); sh("cmd uimode night no"); time.sleep(4)
    # Once more, for who wants no notification. The person has a tab of their own in front, where nothing but the dot tells them.
    phone.wipe(sh, P); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS"); start(); press("Get started"); press("All my browsing"); press("Continue"); press("Just show it in Ralkalest"); press("Continue"); press("Do this later")
    press("Start browsing"); time.sleep(4); call("open", url=SITE + "done.html?name=dot"); sh(f"am start -W -a android.intent.action.VIEW -d {SITE}done.html?name=person -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(4)
    def button():
        """Where the button for the tabs is."""
        sh("uiautomator dump /sdcard/u.xml"); n = re.search(r'<node [^>]*tab_switcher_button"[^>]*>', sh("cat /sdcard/u.xml")); return n and list(map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n.group(0)).groups()))
    place = button(); W, H = (w, h) if w < h else (h, w)
    def coral(rgb, wide, step, scale):
        """How many dots of our coral there are on the button."""
        if not place: return -1
        a, b, c, d = (int(v * scale) for v in place); at = lambda x, y: rgb[(y * wide + x) * step:][:3]
        return sum(near(at(x, y), (0xe8, 0x73, 0x7d)) or (at(x, y)[0] - at(x, y)[1] > 70 and abs(at(x, y)[1] - at(x, y)[2]) < 40) for x in range(a, c) for y in range(b, d))
    def dot():
        global place
        # The bar at the bottom can move when the window is made anew.
        place = button()
        raw = subprocess.run(["adb", "exec-out", "screencap"], capture_output=True, timeout=30).stdout; wide = int.from_bytes(raw[:4], "little"); return coral(raw[len(raw) - wide * int.from_bytes(raw[4:8], "little") * 4:], wide, 4, 1)
    say("no dot before", dot() == 0, f"{place} {dot()}"); r = check("onboarding", "your_turn", "Still their turn.*chose not to get a notification.*tell them yourself", message="Look at the dot")
    say("no notification", notified() is False, notified()); time.sleep(1); n = dot(); say("a dot on the tabs button", n > 20, n); shot("dot-light")
    sh("cmd uimode night yes"); time.sleep(6)
    # F-Droid's build tells about its bar at the bottom when its window is made anew, and that dims the rest.
    if "Got it" in (ui("Name was"), sh("cat /sdcard/u.xml"))[1]: tap("Got it"); time.sleep(2)
    n = dot(); say("in the dark too", n > 20, n); shot("dot-dark"); sh("cmd uimode night no"); time.sleep(6)
    # The window made anew, after Android destroyed it: the dot is there from the first frame that isn't the splash, which is one colour.
    sh("settings put global always_finish_activities 1"); sh("input keyevent HOME"); time.sleep(4); frames = leave(film("dot", lambda: sh(f"am start -W -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"))); sh("settings put global always_finish_activities 0")
    place = button(); counts = [coral(f, 180, 3, 180 / W) for f in frames if plain(f, 25, 50)[1] < .99]; shot("dot-anew")
    say("there from the first frame", counts and min(counts) > 0, f"{len(frames)} frames, dot in those of the browser: {counts}")
    # Claude's tab has the bar to hand it back. Back at the person's own, the dot is gone.
    call_ = {}; th = threading.Thread(target=lambda: call_.update(call("your_turn"))); th.start(); adb("forward", f"tcp:{DEVTOOLS}", "localabstract:chrome_devtools_remote")
    import urllib.request
    tab = next(t["id"] for t in json.load(urllib.request.urlopen(f"http://localhost:{DEVTOOLS}/json/list", timeout=10)) if "name=dot" in t["url"]); urllib.request.urlopen(f"http://localhost:{DEVTOOLS}/json/activate/{tab}", timeout=10)
    time.sleep(3); tap("OK"); time.sleep(1); shot("dot-own-tab"); handed = tap("Hand back"); th.join(); time.sleep(2); n = dot(); shot("dot-gone"); say("gone after handing back", handed and n == 0 and "handed it back" in call_.get("text", ""), f"{n} {call_.get('text', '')[:80]}")
    sh("cmd uimode night no"); adb("uninstall", "com.rousecontext"); no_crash("onboarding")
if "onboarding" in only:
    # When it goes wrong, the person still gets the browser, after two crashes at most: as it's made, on a later screen, or by a button.
    def browser():
        """Whether the browser is in front and can be seen. Our cover has the one colour all over."""
        raw = subprocess.run(["adb", "exec-out", "screencap"], capture_output=True, timeout=30).stdout; pixels = raw[len(raw) - w * h * 4:]
        ground = sum(near(pixels[n:n + 3], (0xdd, 0xe0, 0xe3)) for n in range(0, len(pixels), 4 * 997)) / (len(pixels) / 4 / 997)
        return "Onboarding" not in top() and P in top() and ground < .5, f"{ground:.2f} of it is our ground, {top()}"
    def again(fault=None):
        phone.wipe(sh, P); time.sleep(1)
        if fault: sh(f"content call --uri content://{P}.harness --method fault --arg {fault}")
    # These crashes are made on purpose, so they're counted here and then known. The ones after them aren't.
    def crashes(): new = crashed(); known.update(new); return len(new)
    # Android may start the app again by itself after a crash, so both can come in one start. Going home in between changes nothing.
    for fault in ("create", "later", "button"):
        again(fault); ends = []
        for _ in range(4):
            start()
            for text in ("Get started", "All my browsing", "Continue"):
                if "Onboarding" in top(): press(text)
            time.sleep(2); ends.append(browser()); sh("input keyevent HOME"); time.sleep(2)
        n = crashes(); say(f"the browser after two crashes: {fault}", all(e[0] for e in ends[2:]) and n == 2, (n, ends))
        check("onboarding", "open", "Test page", url=SITE)
    # Android can drop a start without a word. Then nothing crashes, and the plain cover has to go.
    again("drop"); ends = []
    for _ in range(3): start(); time.sleep(2); ends.append(browser()); sh("input keyevent HOME"); time.sleep(2)
    n = crashes(); say("the browser when Android drops it", all(e[0] for e in ends) and n == 0, (n, ends))
    # Being stopped is no fault of its own. Once doesn't count, and twice can't be told from one.
    again(); sh(f"{launch}; sleep 1; am force-stop {P}"); start(); say("comes back after a stop in the first second", ui("Get started"), top())
    again(); start(); press("Get started"); sh("am force-stop " + P); start(); say("and after one on a later screen", ui("What will you use Ralkalest for?"), top())
    sh("am force-stop " + P); start(); time.sleep(2); say("but not after two", *browser())
    # Rouse Context isn't there. Its page opens in an F-Droid app if there is one, and not in a browser, and otherwise it's GitHub's.
    again(); print(adb("install", "-r", IN + "fdroid.apk")[-60:]); start()
    for text in ("Get started", "Just AI control", "Continue", "Just show it in Ralkalest", "Continue", "Get Rouse Context"): press(text)
    time.sleep(2); say("gets Rouse Context from F-Droid", "org.fdroid.fdroid" in top(), top()); sh("input keyevent BACK"); time.sleep(2)
    say("and comes back to the same place", ui("You also need Rouse Context"), top()); adb("uninstall", "org.fdroid.fdroid"); time.sleep(3)
    print(adb("install", "-r", IN + "rouse-locked.apk")[-60:], adb("install", "-r", IN + "fdroid.apk")[-60:]); sh("input keyevent HOME"); time.sleep(1); start(); press("Open Rouse Context"); time.sleep(2)
    say("the same if it's there and won't open", phone.in_front(sh) == "org.fdroid.fdroid", top())
    sh("input keyevent BACK"); time.sleep(2); say("and doesn't say that it's done", ui("Connect your AI") and ui("Open Rouse Context"), top())
    for name in ("org.fdroid.fdroid", "com.rousecontext"): adb("uninstall", name)
    time.sleep(3); sh("input keyevent HOME"); time.sleep(1); start()
    press("Get Rouse Context"); time.sleep(6); shot("onboarding-get"); t = top()
    say("or from GitHub", "Onboarding" not in t and phone.in_front(sh) and "launcher" not in t.lower() and (P not in t or ui("github.com")), t)
    no_crash("onboarding, after the faults")
if "answers" in only:
    # What the answers of the onboarding do afterwards. Each time as on a new phone, so nothing else can come after this.
    state = "answers"; print(f"\n== {state}: {state_line()}", flush=True); sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; settings put system screen_off_timeout 1800000")
    sdk = int(sh("getprop ro.build.version.sdk")); top = lambda: state_line().split("topResumedActivity")[-1]
    # After a start from the home screen it goes by the name of Main. Android's own questions are another app's.
    here = lambda s: P + "/" in s and "Onboarding" not in s
    def start(): sh(f"am start -f 0x10200000 -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {P}/com.google.android.apps.chrome.Main"); time.sleep(9)
    # Chromium only counts a start that lasts ten seconds.
    def restart(): sh("input keyevent HOME"); time.sleep(3); sh("am force-stop " + P); start(); time.sleep(6)
    def answer(tell, grant):
        """Through the onboarding as on a new phone, to the browser."""
        phone.wipe(sh, P)
        if grant: sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS")
        call("settled"); sh("am force-stop " + P); start()
        for text in ("Get started", "All my browsing", "Continue", tell, "Continue", "Do this later"): tap(text); time.sleep(1.5)
        ends = ui(tell); shot("answers-end-" + tell.split()[0].lower()); tap("Start browsing"); time.sleep(4)
        return note(state, f"setup: answered, {tell}", ends and here(top()) and ui("Customize and control"), top())
    def asked():
        """Chromium's two questions: Android's, which another app shows, or the browser's words before it. Its tips, such as on its toolbar, are fine."""
        front = top(); sh("uiautomator dump /sdcard/u.xml"); x = sh("cat /sdcard/u.xml")
        return None if here(front) and "<node" in x and "default browser" not in x and not re.search("(?i)notifications", x) else front + " ".join(re.findall(r' text="([^"]+)"', x))[:90]
    def dot():
        """How much of our coral there is on the button for the tabs."""
        sh("uiautomator dump /sdcard/u.xml"); n = re.search(r'<node [^>]*tab_switcher_button"[^>]*>', sh("cat /sdcard/u.xml"))
        if not n: return -1
        a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n.group(0)).groups())
        raw = subprocess.run(["adb", "exec-out", "screencap"], capture_output=True, timeout=30).stdout; wide, high = (int.from_bytes(raw[i:i + 4], "little") for i in (0, 4)); rgb = raw[len(raw) - wide * high * 4:]
        return sum(max(abs(p - q) for p, q in zip(rgb[(y * wide + x) * 4:][:3], (0xe8, 0x73, 0x7d))) <= 8 for x in range(a, c) for y in range(b, d))
    def theirs(name): call("open", url=SITE + f"done.html?name={name}"); view("done.html?name=person"); time.sleep(1)
    # Chromium doesn't ask to replace Google Chrome, which some emulators have, so the person has another browser.
    print(adb("install", "-r", IN + "browser.apk")[-60:]); print("its browser:", sh("cmd role add-role-holder android.app.role.BROWSER org.example.browser; cmd package resolve-activity --brief -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d http://example.com/"))
    # No notifications, and the permission not given, so the browser could ask for it. From the third start on, it would ask to be the default one.
    if answer("Just show it in Ralkalest", False):
        seen = [asked()]
        for _ in range(6): restart(); seen.append(asked())
        note(state, "the browser asks neither for notifications nor to be the default one", not any(seen), seen); shot("answers-no-question")
    # With notifications there's the dot as well.
    if answer("Send a notification", True):
        theirs("both"); before = dot(); check(state, "your_turn", "waiting.$", message="Look at the dot"); note(state, "a notification", notified())
        n = dot(); note(state, "and a dot", before == 0 and n > 20, f"{before} {n}"); shot("answers-both"); give_back(); n = dot(); note(state, "which goes with the turn", n == 0 and notified() is False, n)
        # Only this kind turned off in Android, and then all of them.
        off = ["this kind"] + (["all of them"] if sdk >= 33 else [])
        for which in off:
            if which == "this kind": sh(f"cmd notification set_importance {P} 0") if sdk < 33 else sh(f"am start -a android.settings.CHANNEL_NOTIFICATION_SETTINGS --es android.provider.extra.APP_PACKAGE {P} --es android.provider.extra.CHANNEL_ID your_turn"); time.sleep(3); tap("Show notifications") or tap("Allow notifications") or tap("Your turn"); time.sleep(1); shot("answers-channel"); sh("input keyevent BACK"); time.sleep(1); front()
            else:
                sh(f"pm revoke {P} android.permission.POST_NOTIFICATIONS"); time.sleep(3); start(); q = asked(); shot("answers-asked"); print("the browser asks:", q, flush=True)
                # This one chose notifications, so the browser may still ask. It also shows that the checks above can see such a question.
                # Cromite never asks, so there they prove nothing.
                if os.environ.get("BASE") == "snapshot": note(state, "setup: the browser can ask", q and "launcher" not in q, q)
                if q: sh("input keyevent BACK"); time.sleep(3)
                front()
            name = "off-" + which.split()[0]; theirs(name); check(state, "your_turn", "Still their turn.*off for Ralkalest on their phone.*tell them yourself", message="Look at the dot")
            n = dot(); note(state, f"the dot alone, with {which} off", n > 20 and notified() is False, n); shot("answers-off-" + which.split()[0])
            devtools("activate/" + tabs_at("done.html?name=" + name)[0]); time.sleep(3); tap("OK"); time.sleep(1); handed = tap("Hand back"); time.sleep(2); r = call("read"); note(state, "and it can be handed back", handed and not r["error"], r["text"])
    no_crash(state)
if "toolbar" in only:
    # Chromium's pop-up about its toolbar at the bottom never shows, and the toolbar and its switch in settings stay. Each time as on a new phone.
    # It came at the second start from the home screen, so this has to be a Chromium with that toolbar: the phone's or the snapshot, not Cromite 153.
    state = "toolbar"; print(f"\n== {state}: {state_line()}", flush=True); sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; settings put system screen_off_timeout 1800000")
    def seen():
        """The texts on the screen, and whether the toolbar is there. While the pop-up shows, there's nothing else."""
        sh("uiautomator dump /sdcard/u.xml"); x = sh("cat /sdcard/u.xml"); return " ".join(re.findall(r' text="([^"]+)"', x)), "bottom_bar_menu_image_button" in x
    def start(): front(); time.sleep(10)
    def stop(): sh("input keyevent HOME"); time.sleep(3); sh("am force-stop " + P)
    def link(): view("done.html?name=person"); time.sleep(3)
    def new():
        """Up to the end of the first start. That one never has any pop-ups of Chromium's."""
        # Nobody answered our onboarding here, so Chromium asks to be the default browser, at any moment from the third start on. Not if it is.
        phone.wipe(sh, P); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS"); print("default browser:", sh(f"cmd role add-role-holder android.app.role.BROWSER {P}; cmd package resolve-activity --brief -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d http://example.com | tail -1"), flush=True)
        call("settled"); sh("am force-stop " + P); start(); texts, bar = seen()
        note(state, "setup: the first start has the toolbar", bar, texts); stop()
    def quiet(what, on=True):
        texts, bar = seen(); shot("toolbar-" + re.sub(r"\W+", "-", what)); return note(state, what, phone.in_front(sh) == P and texts and bar == on and not re.search("(?i)new look|bottom toolbar|Switch back|Got it", texts), f"toolbar: {bar}, {texts}")
    new(); start(); quiet("no pop-up at the second start"); link(); quiet("nor over a link"); note(state, "the link is open", tabs_at("done.html?name=person")); stop(); start(); quiet("nor at the third start")
    # The AI's tools start the browser's process first, and the person opens it later.
    new(); call("open", url=SITE); first = sh("pidof " + P); time.sleep(6); start(); note(state, "setup: still the process the AI's tools started", first and first == sh("pidof " + P), first); quiet("nor after the AI was there first")
    def back_out():
        """Back until settings are gone. Each time only once the last one has done something, since one too many would leave the browser."""
        where = lambda: (state_line().split("topResumedActivity")[-1], seen()[0]); now = where(); backs = 0
        out = lambda: re.search(re.escape(P) + r"/\S*(ChromeTabbedActivity|chrome\.Main)\b", now[0])
        while not out() and backs < 5:
            before = now; sh("input keyevent BACK"); backs += 1
            for _ in range(5):
                time.sleep(2); now = where()
                if now != before: break
        return note(state, "setup: settings are gone", out(), f"after {backs} times Back: {now[0]} {now[1]}")
    def switch():
        """Turns the toolbar on or off, as the person does in settings, and goes back to the page."""
        tap("Customize and control"); time.sleep(2)
        for name in ("Settings", "Appearance"):
            for _ in range(4):
                if name in seen()[0]: break
                sh("input swipe 500 1100 500 500 300"); time.sleep(2)
            tap(name); time.sleep(3)
        tap("Display navigation and tools"); time.sleep(2); shot("toolbar-switch")
        back_out(); time.sleep(4)
    for on in (False, True):
        word = "on" if on else "off"; switch(); quiet(f"turned {word} in settings", on); stop(); start(); quiet(f"still {word} at the next start", on)
    no_crash(state)
if "you" in only:
    # "You and your AI" in settings. It starts as on a new phone, so nothing else can come after this.
    state = "you and your AI"; print(f"\n== {state}: {state_line()}", flush=True); sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; settings put system screen_off_timeout 1800000; cmd uimode night no; settings put system font_scale 1.0")
    sdk = int(sh("getprop ro.build.version.sdk")); top = lambda: state_line().split("topResumedActivity")[-1]; w, h = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
    def press(text): p = tap(text); time.sleep(1.5); return p
    def line(text):
        """What the screen says of the thing that holds this text and can be pressed."""
        ui(text); holders = []
        for n in re.findall(r"<node [^>]*>|</node>", sh("cat /sdcard/u.xml")):
            if n == "</node>": holders.pop(); continue
            if re.search(r'(?:text|content-desc)="' + re.escape(text) + '"', n): return next((h for h in reversed(holders + [n]) if 'clickable="true"' in h), n)
            if not n.endswith("/>"): holders.append(n)
        return ""
    def says(text):
        """What stands below the name of a line."""
        ui(text); texts = re.findall(r' text="([^"]+)"', sh("cat /sdcard/u.xml")); return texts[texts.index(text) + 1] if text in texts[:-1] else None
    def settings():
        # Chromium loses the first tap after a change between light and dark, with or without our code.
        for _ in range(3):
            press("Customize and control"); sh(f"input swipe {w*7//10} {h*3//4} {w*7//10} {h*3//10} 300"); time.sleep(2)
            if press("Settings"): break
        time.sleep(3)
    def page():
        front()
        if not ui("You and your AI"): settings()
        return press("You and your AI") and note(state, "settings lead to it", "AnswersActivity" in top(), top())
    def leave(): sh("input keyevent BACK"); time.sleep(1.5)
    def out():
        for _ in range(4):
            if "ChromeTabbed" in top() or "chrome.Main" in top(): return
            leave()
    def both(name):
        shot(name + "-light"); sh("cmd uimode night yes"); time.sleep(4); shot(name + "-dark"); sh("cmd uimode night no"); time.sleep(4)
    def start(): sh(f"am start -f 0x10200000 -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {P}/com.google.android.apps.chrome.Main"); time.sleep(7)
    chosen = lambda text: 'checked="true"' in line(text)
    def refuse():
        """By the button's name, since its words differ: some builds of Android write them in capitals."""
        sh("uiautomator dump /sdcard/u.xml"); n = re.search(r'<node [^>]*permission_deny[^>]*button"[^>]*>', sh("cat /sdcard/u.xml"))
        if n: a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n.group(0)).groups()); sh(f"input tap {(a + c) // 2} {(b + d) // 2}"); time.sleep(2)
        return n
    # Someone who opened a link first, so never saw the onboarding. Then Chromium asks to be the default browser, at any moment from the third start on. Not if it is.
    phone.wipe(sh, P); print("default browser:", sh(f"cmd role add-role-holder android.app.role.BROWSER {P}")); front()
    if "GrantPermissions" in top(): leave()
    if ui("No thanks"): press("No thanks")
    settings(); both("you-1-settings"); out()
    page(); seen = says("Used for"), says("When a tab is waiting"); note(state, "nothing is chosen for who never answered", seen == ("Not chosen yet",) * 2, seen)
    # Rouse Context, which the onboarding lets them skip.
    missing = says("Connect your AI"); note(state, "says that Rouse Context is missing", missing == "Rouse Context isn't on this phone yet", missing); both("you-2-missing")
    for app, name in (("fdroid", "org.fdroid.fdroid"), ("rouse", "com.rousecontext")):
        print(adb("install", "-r", IN + app + ".apk")[-60:]); time.sleep(3); press("Connect your AI"); time.sleep(2); note(state, "opens " + name, phone.in_front(sh) == name, top()); leave(); time.sleep(1)
        there = says("Connect your AI"); note(state, "and knows what's there", "AnswersActivity" in top() and there == ("Opens Rouse Context" if app == "rouse" else missing), there)
        if app == "rouse": both("you-2-there")
        adb("uninstall", name); time.sleep(3)
    # Apps that are there and don't let others open them: on to the next place, and not down with the browser. Cromite's settings can crash by themselves (see #40).
    def again(): page() if "AnswersActivity" not in top() else None; press("Connect your AI")
    print(adb("install", "-r", IN + "rouse-locked.apk")[-60:], adb("install", "-r", IN + "fdroid.apk")[-60:]); time.sleep(3); again(); time.sleep(2)
    note(state, "F-Droid if Rouse Context won't open", phone.in_front(sh) == "org.fdroid.fdroid", top()); leave(); adb("uninstall", "org.fdroid.fdroid")
    print(adb("install", "-r", IN + "fdroid-locked.apk")[-60:]); time.sleep(3); sh("logcat -b system -c"); again(); time.sleep(6)
    note(state, "and GitHub if F-Droid won't either", "AnswersActivity" not in top() and "dat=https://github.com" in sh("logcat -d -b system | grep 'START u0.*VIEW' | tail -2"), top())
    for name in ("org.fdroid.fdroid", "com.rousecontext"): adb("uninstall", name)
    time.sleep(3); front()
    page() if "AnswersActivity" not in top() else None; here = "AnswersActivity" in top(); pressed = press("Connect your AI"); time.sleep(6); note(state, "or gets it from GitHub", here and pressed and "AnswersActivity" not in top() and "dat=https://github.com" in sh("logcat -d -b system | grep 'START u0.*VIEW' | tail -2"), top()); shot("you-2-github")
    # What it's for. The AI goes on in its own tab, and reaches no more and no less.
    call("open", url=SITE + "done.html?name=mine"); view("done.html?name=person"); page(); press("Used for"); both("you-3-use-none")
    a, b = line("Just AI control"), line("All my browsing"); note(state, "no answer there either", a and b and 'checked="false"' in a and 'checked="false"' in b, a[:60])
    for answer in ("Just AI control", "All my browsing"):
        press(answer); note(state, "can be chosen: " + answer, chosen(answer)); r = check(state, "read", "Name was mine")
    note(state, "TalkBack hears a choice and the way back", "RadioButton" in line("All my browsing") and "Button" in line("Back"), line("Back")[:200]); both("you-3-use")
    leave(); note(state, "and the page says so", says("Used for") == "All my browsing" and says("When a tab is waiting") == "Not chosen yet", says("Used for"))
    # How they hear of a tab, while one waits.
    press("When a tab is waiting"); press("Just show it in Ralkalest"); note(state, "only in Ralkalest", chosen("Just show it in Ralkalest"))
    check(state, "your_turn", "Still their turn.*chose not to get a notification", message="Look at the note"); note(state, "no notification", rows[-1][2] == "pass" and notified() is False)
    press("Send a notification"); time.sleep(1)
    if sdk >= 33:
        note(state, "asks Android", "GrantPermissions" in top(), top()); note(state, "and is refused", refuse())
        note(state, "says that they're off", ui("Notifications are off") and ui("Open Android settings") and chosen("Just show it in Ralkalest") and not chosen("Send a notification")); both("you-4-refused")
        check(state, "your_turn", "Still their turn.*chose not to get a notification")
        sh("settings put system font_scale 2.0"); time.sleep(4); shot("you-4-large"); sh(f"input swipe {w//2} {h*3//4} {w//2} {h//4} 300"); time.sleep(1); note(state, "large text can be read to the end", ui("Open Android settings")); shot("you-4-large-end"); sh("settings put system font_scale 1.0"); time.sleep(4)
        # Android makes the page anew when they turn on bold text. Ralkalest deals with most other changes itself, such as dark and light.
        sh("logcat -b events -c; settings put secure font_weight_adjustment 300"); time.sleep(4); anew = "AnswersActivity" in sh("logcat -b events -d | grep wm_relaunch"); sh("settings delete secure font_weight_adjustment"); time.sleep(4)
        note(state, "still says so when the page was made anew", anew and "AnswersActivity" in top() and ui("Notifications are off") and chosen("Just show it in Ralkalest"), f"{anew} {top()}")
        press("Open Android settings"); time.sleep(2); note(state, "opens Android's settings", "settings" in top().lower() and P + "/" not in top(), top()); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS"); leave(); time.sleep(1)
    note(state, "a notification once it may", chosen("Send a notification") and not ui("Notifications are off")); note(state, "also for the tab that waits", notified()); both("you-4-on")
    check(state, "your_turn", r"keep waiting\.$")
    was = notified(); press("Just show it in Ralkalest"); time.sleep(1); note(state, "and gone when they'd rather not", was and notified() is False); check(state, "your_turn", "chose not to get a notification"); press("Send a notification"); time.sleep(1); note(state, "and back", notified())
    give_back(); leave(); note(state, "the page has both", (says("Used for"), says("When a tab is waiting")) == ("All my browsing", "Send a notification")); both("you-5-answered")
    sh("settings put system font_scale 2.0"); time.sleep(4); shot("you-5-large"); sh("settings put system font_scale 1.0"); time.sleep(4)
    if sdk >= 33:
        sh(f"pm revoke {P} android.permission.POST_NOTIFICATIONS"); page(); t = says("When a tab is waiting"); note(state, "says so when they're turned off in Android", t == "Notifications are off", t); both("you-6-off"); press("When a tab is waiting"); note(state, "with the way to Android's settings", ui("Open Android settings")); both("you-6-off-answer")
        # While a tab waits, they turn them on again there.
        call("open", url=SITE + "done.html?name=again"); check(state, "your_turn", "off for Ralkalest on their phone", message="Look again"); press("Open Android settings"); time.sleep(2); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS"); leave(); time.sleep(1)
        note(state, "on again, for the tab that waits too", notified() and not ui("Notifications are off") and chosen("Send a notification")); give_back()
        leave(); a = "AnswersActivity" in top() and ui("You and your AI") and ui("Connect your AI"); leave(); b = "SettingsActivity" in top(); note(state, "back goes to the page, and then to settings", a and b, f"{a} {top()}")
    # Stopped halfway through the onboarding, and back to it after a change here.
    phone.wipe(sh, P); start()
    for text in ("Get started", "All my browsing", "Continue"): press(text)
    sh("input keyevent HOME"); time.sleep(1); page(); seen = says("Used for"), says("When a tab is waiting"); note(state, "has the answers so far", seen == ("All my browsing", "Not chosen yet"), seen)
    press("Used for"); press("Just AI control"); out(); sh("input keyevent HOME"); time.sleep(1); start(); note(state, "the onboarding goes on where it was", ui("Tell you when a tab is waiting?"), top())
    for text in ("Just show it in Ralkalest", "Continue", "Do this later"): press(text)
    note(state, "with the changed answer", ui("You're all set") and ui("Just AI control"), top()); press("Done"); time.sleep(3)
    page(); seen = says("Used for"), says("When a tab is waiting"); note(state, "the same as at the onboarding's end", seen == ("Just AI control", "Just show it in Ralkalest"), seen)
    no_crash(state)
print("\n| State | Tool | Result | ms | Said |\n|---|---|---|---|---|")
for r in rows: print("|", " | ".join(str(c).replace("|", "/") for c in r), "|")
passed = sum(r[2] == "pass" for r in rows)
print(f"\n{passed} of {len(rows)} passed", flush=True)
# No rows means the states asked for don't exist, which isn't a pass either.
sys.exit(0 if rows and passed == len(rows) else 1)
