"""Drives the installed test build through the harness and writes a pass/fail table.

Everything goes: adb shell -> harness provider -> bind -> McpProviderService.connect() -> MCP over
the socket -> tool -> the browser's own debug socket.
"""
import collections, json, os, re, shlex, subprocess, sys, threading, time
P, OUT = sys.argv[1], sys.argv[2]
SITE = "http://localhost:8000/"  # through adb reverse: Cromite only opens plain http on localhost
PORT = os.environ.get("CDP_PORT", "9222")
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
    with open(f"{OUT}/{name}.jpg", "wb") as f: subprocess.run(["adb", "exec-out", "content", "read", "--uri", f"content://{P}.harness/shot"], stdout=f, timeout=30)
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
    r = check(state, "screenshot", r"image/jpeg \d{4,}", refusal)
    if not r["error"]: pull("tool-" + state.replace(" ", "-"))
    check(state, "open", "Lazy page", url=SITE + "lazy.html"); check(state, "read", "Row 5 loaded")
    r = check(state, "screenshot", r"image/jpeg \d{4,}", refusal); 
    if not r["error"]: pull("lazy-" + state.replace(" ", "-"))
    check(state, "read", "Row 5 loaded")
def hidden(state):
    s = state_line(); ok = P not in s.split("topResumedActivity")[-1].split("}")[0]; rows.append((state, "stays behind", "pass" if ok else "FAIL", 0, s[:150])); print(*rows[-1], sep=" ; ", flush=True)
def memory(when): print("   memory", when, sh(f"dumpsys meminfo {P} | grep -E 'TOTAL PSS|Graphics:' | head -2").replace("\n", " "), flush=True)
def back(state):
    """The person comes back: does the window draw and take touches as before?"""
    sh("input keyevent KEYCODE_WAKEUP"); sh("wm dismiss-keyguard"); sh(f"am start -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(5)
    call("open", url=SITE); shot("back-" + state.replace(" ", "-")); check("back from " + state, "click", "Test page", ref=ref('"Press me"')); check("back from " + state, "read", "trusted=true")
def notice(says, button):
    """Opens the notifications and finds [button] on ours, which [says] this. Android folds a notification when others are above it, and then its buttons are gone.
    Some Androids write the button in capitals, and have it as it was only in its description."""
    sh("cmd statusbar expand-notifications"); time.sleep(2)
    for _ in range(5):
        sh("uiautomator dump /sdcard/u.xml"); spots = {}
        for n in re.findall(r"<node [^>]*>", sh("cat /sdcard/u.xml")):
            a, b, c, d = map(int, re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', n).groups()); at = (a + c) // 2, (b + d) // 2
            for what, rx in (("button", r'(?:text|content-desc)="[^"]*' + re.escape(button)), ("ours", r'text="[^"]*' + re.escape(says)), ("fold", r'(?=.*content-desc="Expand").*resource-id="android:id/expand_button')):
                if re.search(rx, n): spots.setdefault(what, []).append(at)
        if "button" in spots: print("notification:", button, spots["button"][0], flush=True); return spots["button"][0]
        if "ours" in spots and "fold" in spots:
            x, y = min(spots["fold"], key=lambda at: abs(at[1] - spots["ours"][0][1])); print("unfolding at", x, y, flush=True); sh(f"input tap {x} {y}")
        elif "ours" not in spots: sh("input swipe 360 1000 360 600 300")
        time.sleep(1.5)
def wait_and_give_back(says):
    """Claude waits, and the person gives the tab back on the notification. The button is found first, since looking takes longer than Claude waits."""
    at = notice(says, "Give back to Claude"); got = {}; th = threading.Thread(target=lambda: got.update(call("your_turn"))); th.start(); time.sleep(2)
    if at: sh(f"input tap {at[0]} {at[1]}")
    th.join(); sh("cmd statusbar collapse"); return got
def handed_back(state):
    """Every state starts with the tab handed back. If an earlier one left it with the person, that's a failure of its own, and this one goes on."""
    held = lambda: (lambda r: re.search(r"it's the person's turn \((.*)\)\. Call", r["text"]) if r["error"] else None)(call("read"))
    turn = held()
    if not turn: return
    sh("input keyevent KEYCODE_WAKEUP"); sh("wm dismiss-keyguard"); how = "on the notification"
    at = notice(turn.group(1)[:30], "Give back to Claude"); at and sh(f"input tap {at[0]} {at[1]}"); time.sleep(1); sh("cmd statusbar collapse"); time.sleep(2)
    if held():
        how = "by stopping the app"; sh(f"am force-stop {P}"); sh(f"am start -W -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(10)
    rows.append((state, "starts with the tab handed back", "FAIL", 0, f"still their turn ({turn.group(1)}), ended {how}" if not held() else f"still their turn ({turn.group(1)}), and nothing ended it")); print(*rows[-1], sep=" ; ", flush=True)
def ui(text):
    for _ in range(4):
        sh("uiautomator dump /sdcard/u.xml"); x = sh("cat /sdcard/u.xml")
        for n in re.findall(r"<node [^>]*>", x):
            if re.search(r'(?:text|content-desc)="[^"]*' + re.escape(text), n):
                a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups()); return (a + c) // 2, (b + d) // 2
        time.sleep(1)
def tap(text):
    p = ui(text); print("tap", text, p, flush=True)
    if p: sh(f"input tap {p[0]} {p[1]}")
    return p
only = sys.argv[3:] or ["foreground", "tab", "home", "off", "links", "incognito", "swiped", "turn", "app", "settings", "gone", "long"]
tools = call("tools")["text"]; print("tools:", re.findall(r'"name":"(\w+)"', tools), flush=True)
if "screenshot" not in tools: sys.exit("no tools: " + tools[:300])
if "foreground" in only: handed_back("foreground"); battery("foreground"); shot("screen-foreground")
if "tab" in only:
    handed_back("other tab")
    # The person opens another tab over Claude's.
    sh(f"am start -W -a android.intent.action.VIEW -d {SITE}done.html?name=person -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(5)
    battery("other tab"); shot("screen-other-tab")
if "home" in only: handed_back("home screen"); sh("input keyevent HOME"); time.sleep(4); memory("before"); battery("home screen"); hidden("home screen"); memory("drawing"); time.sleep(8); memory("after"); back("home screen")
if "trace" in only:
    # What Chromium's compositor does while it draws off screen.
    import gzip, urllib.request, websocket
    adb("forward", f"tcp:{PORT}", "localabstract:chrome_devtools_remote")
    ws = websocket.create_connection(json.loads(urllib.request.urlopen(f"http://localhost:{PORT}/json/version").read())["webSocketDebuggerUrl"], suppress_origin=True, timeout=60)
    ws.send(json.dumps({"id": 1, "method": "Tracing.start", "params": {"transferMode": "ReturnAsStream", "traceConfig": {"includedCategories": ["viz", "cc", "gpu", "ui", "android", "latencyInfo", "input", "content"]}}})); print(ws.recv()[:200])
    sh("input keyevent HOME"); time.sleep(4); battery("trace")
    ws.send(json.dumps({"id": 2, "method": "Tracing.end"})); m = {}
    while m.get("method") != "Tracing.tracingComplete": m = json.loads(ws.recv())
    with gzip.open(f"{OUT}/trace.json.gz", "wt") as f:
        n, d = 3, {}
        while not d.get("eof"): ws.send(json.dumps({"id": n, "method": "IO.read", "params": {"handle": m["params"]["stream"], "size": 1 << 20}})); d = json.loads(ws.recv())["result"]; f.write(d["data"]); n += 1
if "covered" in only:
    handed_back("home, other tab")
    # The person left another tab selected, then went to the home screen.
    call("open", url=SITE); sh(f"am start -W -a android.intent.action.VIEW -d {SITE}done.html?name=person -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(5); sh("input keyevent HOME"); time.sleep(4)
    battery("home, other tab"); hidden("home, other tab"); shot("covered-still-home"); sh(f"am start -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(4); shot("covered-back")
if "return" in only:
    handed_back("back while drawing")
    # The person comes back while it's still drawing off screen.
    sh("input keyevent HOME"); time.sleep(4); call("open", url=SITE + "lazy.html"); call("screenshot")
    sh(f"am start -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(2); shot("return-early"); time.sleep(7); sh("input swipe 360 1200 360 500 300"); time.sleep(2); shot("return-late")
    print("frames after return:", re.search("frames \\w+", call("read")["text"]), flush=True); check("back while drawing", "open", "Test page", url=SITE); check("back while drawing", "click", "Test page", ref=ref('"Press me"')); check("back while drawing", "read", "trusted=true")
if "off" in only: handed_back("screen off"); sh("input keyevent KEYCODE_SLEEP"); time.sleep(6); battery("screen off"); back("screen off")
if "turn" in only:
    handed_back("your turn"); print(f"\n== your turn: {state_line()}", flush=True)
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
    got = wait_and_give_back("Fill in the note"); shot("turn-4-given-back")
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
    # Android rebuilds the window for the dark theme. Chromium then makes new tab pages anew, and lists them before the tab in view.
    adb("forward", f"tcp:{PORT}", "localabstract:chrome_devtools_remote")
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
    adb("forward", f"tcp:{PORT}", "localabstract:chrome_devtools_remote"); order = [t["url"][:50] for t in json.load(urllib.request.urlopen(f"http://localhost:{PORT}/json/list", timeout=10))]; print("tabs, in the browser's order:", order, flush=True)
    # Chromium may ask to be the default browser when it starts anew. That's in front of the bar.
    if "ChromeTabbedActivity" not in state_line(): sh("input keyevent BACK"); time.sleep(3)
    # Or tell about its bottom toolbar, in front of the bar as well.
    if ui("Got it"): tap("Got it"); time.sleep(2)
    # Not every build lists the new tab pages first, so the table says whether this one did. The dialog has a "Hand back" too.
    bar = ui("Show instructions"); shot("turn-5-rebuilt"); first = "new tab pages" if order[:1] and "done.html" not in order[0] else "Claude's tab"
    rows.append(("your turn", "bar shows after the window is rebuilt", "pass" if bar else "FAIL", 0, f"{bar}, {first} first"))
    # The other way too, or everything after this fails for being the person's turn.
    if not tap("Hand back"):
        at = notice("Look at the note", "Give back to Claude"); at and sh(f"input tap {at[0]} {at[1]}"); sh("cmd statusbar collapse")
    th.join(); sh("cmd uimode night no"); time.sleep(3)
    # They say they didn't do it while Claude isn't waiting. Claude hears it before it can ask for the next thing.
    check("your turn", "your_turn", "Still their turn", message="Never mind this"); showed = tap("Hand back without"); time.sleep(2)
    r = check("your turn", "your_turn", "without doing it.*wasn't shown", message="The next thing"); print("dialog showed:", showed, flush=True)
    check("your turn", "read", "Done page|from-a|Name was")
if "handback" in only:
    handed_back("hand back")
    # Ten times over, since it once failed now and then.
    call("open", url=SITE + "done.html?name=handoff"); sh("input keyevent HOME"); time.sleep(3)
    for n in range(1, 11):
        call("your_turn", message=f"Round {n} of ten"); got = wait_and_give_back(f"Round {n} of ten"); rows.append(("hand back", f"on the notification, {n}", "pass" if "handed it back" in got.get("text", "") else "FAIL", got.get("ms"), got.get("text", "")[:160])); print(*rows[-1], sep=" ; ", flush=True)
if "stuck" in only:
    # A turn nobody ends. What comes after it has to end it, and say so.
    call("open", url=SITE); call("your_turn", message="Left behind")
def links(state):
    """Links that open a tab of their own. Claude goes along, and not to the person's own tabs."""
    print(f"\n== links, {state}: {state_line()}", flush=True); state = "links, " + state; handed_back(state)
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
    links("home screen"); hidden("links, home screen"); r = check("links, home screen", "screenshot", r"image/jpeg \d{4,}")
    if not r["error"]: pull("links-home")
def devtools(path):
    import urllib.request
    adb("forward", f"tcp:{PORT}", "localabstract:chrome_devtools_remote")
    return urllib.request.urlopen(f"http://localhost:{PORT}/json/" + path, timeout=10).read().decode()
def pages(): return [t for t in json.loads(devtools("list")) if t["type"] == "page"]
def tabs_at(page): return sorted(t["id"] for t in pages() if t["url"] == SITE + page)
def note(state, what, ok, detail=""):
    rows.append((state, what, "pass" if ok else "FAIL", 0, str(detail).replace("\n", " | ")[:160])); print(*rows[-1], sep=" ; ", flush=True); return ok
def front(): sh(f"am start -W -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(4)
def view(page): sh(f"am start -W -a android.intent.action.VIEW -d '{SITE}{page}' -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(5)
def stays_out(state, page, theirs):
    """Claude's tab can't be told or is gone, and the person's are at [page], the address it had."""
    for tool in ("read", "screenshot"):
        r = call(tool); note(state, tool + " stays out", r["error"] and "use open again" in r["text"], r["text"])
    check(state, "open", "Done page", url=SITE + "done.html?name=claude"); note(state, "open leaves theirs alone", tabs_at(page) == theirs, tabs_at(page))
def incognito(state="incognito"):
    """An Incognito tab at the same address as Claude's, in front. No tool may take it for Claude's, also when Claude's is gone."""
    page = "links.html?incognito"; handed_back(state); print(f"\n== {state}: {state_line()}", flush=True); front()
    if not fresh(state, page): return
    mine = tabs_at(page)
    tap("Customize and control"); time.sleep(1); tap("New Incognito tab"); time.sleep(4)
    tap("or type URL") or tap("or type web address"); time.sleep(3)
    # A space in front, since the first key can get lost. Android allows no pictures of Incognito, so there are none of the screen here.
    sh(f"input text '%slocalhost:8000/{page}'"); time.sleep(1); sh("input keyevent ENTER"); time.sleep(5)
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
    check(state, "open", "Pink", url=SITE + "pink.html"); r = check(state, "screenshot", r"image/jpeg \d{4,}")
    if not r["error"]: pull("incognito-home")
    hidden(state); first = pages()[0]["id"]; note(state, "theirs is selected again", [first] == theirs, first)
def give_back():
    at = notice("Look at the links", "Give back to Claude"); at and sh(f"input tap {at[0]} {at[1]}"); time.sleep(1); sh("cmd statusbar collapse"); time.sleep(2)
def swipe(state, page):
    """
    During the person's turn, the browser is swiped away and opened again, while its process lives on. Tabs not shown since
    then don't answer. The call that waits for them keeps the process, as Rouse's connection does; Android 14 ends it otherwise.
    """
    got = {}; th = threading.Thread(target=lambda: got.update(call("your_turn", message="Look at the links"))); th.start(); time.sleep(3)
    was = sh("pidof " + P); task = re.search(r"taskId=(\d+): " + re.escape(P) + "/", sh("am stack list"))
    print("remove task:", task and sh("am stack remove " + task.group(1)), flush=True); time.sleep(4); gone = P not in state_line().split("}")[0]; front(); th.join(); time.sleep(6)
    now = sh("pidof " + P); listed = tabs_at(page)
    return note(state, "setup: swiped away and opened again", "Still their turn" in got.get("text", "") and task and gone and was == now and listed and all(i.isdigit() for i in listed), f"gone={gone} process {was} {now} {listed} {got.get('text', '')[:20]}")
def fresh(state, page):
    """Claude at [page] in a tab it opened itself, with no earlier one to go back to. One that a link opened keeps its number when it's restored, so it's never looked for."""
    for t in pages():
        if t["url"].startswith(SITE): devtools("close/" + t["id"])
    # Without any tab left the browser closes its window.
    time.sleep(2); front(); return not check(state, "open", "Links page", url=SITE + page)["error"] and note(state, "setup: a tab of Claude's own", [i.isdigit() for i in tabs_at(page)] == [False], tabs_at(page))
def swiped(state="swiped away"):
    page = "links.html?swiped"; handed_back(state); print(f"\n== {state}: {state_line()}", flush=True); front()
    if not fresh(state, page): return
    view(page)
    theirs = [i for i in tabs_at(page) if i.isdigit()]
    swept = swipe(state, page); give_back()
    # Chromium 160 restores only one of two tabs at the same address, and then it's theirs.
    if swept and note(state, "setup: their tab is back", len(theirs) == 1 and theirs[0] in tabs_at(page), f"{theirs} {tabs_at(page)}"):
        stays_out(state, page, tabs_at(page))
def swiped_turn(state="swiped away, your turn"):
    """With only Claude's own there, the notification still brings that one forward, though it can't answer until it's shown."""
    page = "links.html?shown"; handed_back(state); front()
    if not fresh(state, page): return
    view("done.html?name=person")
    if swipe(state, page):
        sh("cmd statusbar expand-notifications"); time.sleep(2); tap("Look at the links"); time.sleep(9); tap("OK"); time.sleep(2)
        seen = ui("localhost:8000/links"); bar = ui("Hand back"); shot("swiped-shown"); print("tabs:", [t["url"] for t in pages()], flush=True)
        note(state, "notification shows its restored tab", seen, seen); note(state, "with the bar", bar, bar)
        if not tap("Hand back"): give_back()
        time.sleep(2); check(state, "read", "Links page")
    else: give_back()
if "incognito" in only: incognito()
if "swiped" in only: swiped(); swiped_turn()
if "app" in only:
    # Only in F-Droid's build: Cromite has no such button. The button for Gemini, and its line in the menu, open an app the person
    # chooses. There's no AI app here, so they're hidden until settings choose another app.
    handed_back("assistant"); print(f"\n== assistant: {state_line()}", flush=True); call("open", url=SITE)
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
    print(adb("install", "-r", os.environ["RUNNER_TEMP"] + "/in/stub.apk", t=60).strip()[-80:], flush=True); sh("input keyevent HOME"); time.sleep(2); front()
    at = ui("Open Clock")
    if at: sh(f"input swipe {at[0]} {at[1]} {at[0]} {at[1]} 900"); time.sleep(3)
    tap("Test AI"); time.sleep(3); ai = ui("Open Test AI"); other = ui("Customize and control"); shot("app-12-one-colour")
    raw = subprocess.run(["adb", "exec-out", "screencap"], capture_output=True, timeout=30).stdout; wide = int.from_bytes(raw[:4], "little"); start = len(raw) - wide * int.from_bytes(raw[4:8], "little") * 4
    def dark(x, y): return min(sum(raw[start + (b * wide + a) * 4:][:3]) for a in range(x - 24, x + 24) for b in range(y - 24, y + 24))
    tones = (dark(*ai), dark(*other)) if ai and other else None
    rows.append(("assistant", "one-colour icon isn't faded", "pass" if tones and abs(tones[0] - tones[1]) < 60 else "FAIL", 0, f"{ai} {other} darkest: {tones}"))
    # The same icon in the menu, next to the browser's own on a line that isn't faded at the menu's end.
    tap("Customize and control"); time.sleep(2); ai = ui("Open Test AI"); other = ui("Bookmarks"); menu = node("app_menu_list"); shot("app-13-one-colour-menu")
    raw = subprocess.run(["adb", "exec-out", "screencap"], capture_output=True, timeout=30).stdout
    left = int(re.search(r'bounds="\[(\d+)', menu).group(1)) + 25 * int(re.findall(r"\d+", sh("wm density"))[-1]) // 160 if menu else 0
    tones = (dark(left, ai[1]), dark(left, other[1])) if ai and other and menu else None
    rows.append(("assistant", "nor in the menu", "pass" if tones and max(tones) < 400 and abs(tones[0] - tones[1]) < 60 else "FAIL", 0, f"{ai} {other} {left} darkest: {tones}"))
    sh("input keyevent BACK"); time.sleep(1)
    adb("uninstall", "com.anthropic.claude")
if "settings" in only:
    # Our group is on top of the browser's settings, scrolls with them, and opens the picker.
    handed_back("settings"); print(f"\n== settings: {state_line()}", flush=True); call("open", url=SITE)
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
    sh("logcat -b crash -c")
    for n in range(10): sh("cmd uimode night " + ("no" if n % 2 else "yes")); time.sleep(3)
    rows.append(("settings", "still open after ten changes", "pass" if "SettingsActivity" in state_line() and "FATAL" not in sh("logcat -b crash -d") else "FAIL", 0, ""))
    watch("a page and back", lambda: (tap("Privacy and security"), time.sleep(2), sh("input keyevent BACK")))
    row = ui("Assistant button"); below = ui("Search engine"); rows.append(("settings", "our group is on top", "pass" if row and below and row[1] < below[1] else "FAIL", 0, f"{row} {below}"))
    up(); up(); gone = "Assistant button" not in (ui("About"), sh("cat /sdcard/u.xml"))[1]; shot("settings-2"); rows.append(("settings", "it scrolls away", "pass" if gone else "FAIL", 0, ""))
    for _ in range(3): sh(f"input swipe {w*7//10} {h*4//10} {w*7//10} {h*9//10} 200"); time.sleep(1)
    again = ui("Assistant button"); rows.append(("settings", "and comes back to its place", "pass" if row and again == row else "FAIL", 0, str(again)))
    tap("Assistant button"); time.sleep(3); rows.append(("settings", "opens the picker", "pass" if ui("Which app should this button open?") else "FAIL", 0, "")); shot("settings-3")
    sh("input keyevent BACK"); time.sleep(1); tap("Privacy and security"); time.sleep(3); shot("settings-4"); rows.append(("settings", "the browser's own still open", "pass" if ui("Delete browsing data") or ui("Clear browsing data") else "FAIL", 0, ""))
    for _ in range(2): sh("input keyevent BACK"); time.sleep(1)
if "gone" in only:
    handed_back("window destroyed")
    # Android destroys the window as soon as it's left.
    sh("settings put global always_finish_activities 1"); sh("input keyevent HOME"); time.sleep(6)
    battery("window destroyed"); sh("settings put global always_finish_activities 0")
if "long" in only:
    handed_back("screen off 150 s")
    sh(f"am start -W -n {P}/org.chromium.chrome.browser.ChromeTabbedActivity"); time.sleep(4); call("open", url=SITE)
    call("unbind"); sh("input keyevent HOME"); sh("input keyevent KEYCODE_SLEEP"); time.sleep(150)
    battery("screen off 150 s, unbound first")
print("\n| State | Tool | Result | ms | Said |\n|---|---|---|---|---|")
for r in rows: print("|", " | ".join(str(c).replace("|", "/") for c in r), "|")
passed = sum(r[2] == "pass" for r in rows)
print(f"\n{passed} of {len(rows)} passed", flush=True)
# No rows means the states asked for don't exist, which isn't a pass either.
sys.exit(0 if rows and passed == len(rows) else 1)
