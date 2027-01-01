"""What works while the browser isn't showing: links that open a new tab, and ways to get a picture. Drives CDP directly."""
import base64, json, os, subprocess, sys, time, urllib.request, websocket
P, OUT = sys.argv[1], sys.argv[2]
DEVTOOLS = os.environ.get("DEVTOOLS_PORT", "9222")
MAIN = f"{P}/org.chromium.chrome.browser.ChromeTabbedActivity"; SITE = "http://localhost:8000/"
t0 = time.time()
def say(*a): print(f"{time.time()-t0:6.1f}", *a, flush=True)
def sh(c): r = subprocess.run(["adb", "shell", c], capture_output=True, timeout=60); return (r.stdout + r.stderr).decode(errors="replace").strip()
subprocess.run(["adb", "forward", f"tcp:{DEVTOOLS}", "localabstract:chrome_devtools_remote"])
def get(p): return urllib.request.urlopen(f"http://localhost:{DEVTOOLS}" + p, timeout=10).read()
def pages(): return {t["id"]: t["url"] for t in json.loads(get("/json/list")) if t["type"] == "page"}
class S:
    def __init__(s, path): s.ws = websocket.create_connection(f"ws://localhost:{DEVTOOLS}" + path, suppress_origin=True, timeout=5); s.n = 0
    def __call__(s, m, t=12, **p):
        s.n += 1; s.ws.send(json.dumps({"id": s.n, "method": m, "params": p})); end = time.time() + t
        while time.time() < end:
            s.ws.settimeout(max(.1, end - time.time()))
            try: r = json.loads(s.ws.recv())
            except websocket.WebSocketTimeoutException: break
            if r.get("id") == s.n: return r.get("result") if "result" in r else {"error": r["error"]}
        return {"error": f"no answer in {t} s"}
    def js(s, e): return s("Runtime.evaluate", expression=e, returnByValue=True, userGesture=True).get("result", {}).get("value")
def tab(url):
    b = S("/devtools/browser" if False else "/" + json.loads(get("/json/version"))["webSocketDebuggerUrl"].split("/", 3)[3])
    i = b("Target.createTarget", url=url)["targetId"]; s = S("/devtools/page/" + i); s("Page.enable"); s("Emulation.setFocusEmulationEnabled", enabled=True); time.sleep(3); return i, s
def state(name):
    sh(f"input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; am start -n {MAIN}"); time.sleep(3)
    if name != "showing": sh("input keyevent HOME"); time.sleep(3)
    if name == "screen off": sh("input keyevent KEYCODE_SLEEP"); time.sleep(5)
    say("==", name, sh("dumpsys power | grep mWakefulness= | head -1"))
def picture(s, name, how, file, **p):
    m = "Page.printToPDF" if how == "pdf" else "Page.captureScreenshot"; a = time.time(); r = s(m, 15, **p); d = r.get("data")
    say("  ", name, how, json.dumps({k: v for k, v in p.items()})[:150], "->", f"{len(d)*3//4} bytes" if d else str(r)[:200], f"{(time.time()-a)*1000:.0f} ms")
    if d:
        f = f"{OUT}/{file}"; open(f, "wb").write(base64.b64decode(d))
        if how == "pdf": subprocess.run(["pdftoppm", "-r", "144", "-png", "-f", "1", "-l", "1", f, f[:-4]])
for name in ("showing", "home", "screen off"):
    state(name)
    for el in ("blank", "named", "js"):
        i, s = tab(SITE + "links.html"); before = pages()
        if name == "showing":
            q = json.loads(s.js(f"(()=>{{let r={el}.getBoundingClientRect();return JSON.stringify([r.x+r.width/4,r.y+r.height/2])}})()"))
            for ty in ("mousePressed", "mouseReleased"): s("Input.dispatchMouseEvent", type=ty, x=q[0], y=q[1], button="left", clickCount=1)
        else: s.js(f"{el}.click()")
        time.sleep(4); new = {k: v for k, v in pages().items() if k not in before}
        say("   link", el, "new tabs:", new, "| page itself:", s.js("location.href+' '+js.textContent"))
        for k in new:
            try: n = S("/devtools/page/" + k); say("      the new tab says:", n.js("document.title+' '+document.readyState+' '+document.visibilityState+' opener='+!!window.opener")); get("/json/close/" + k)
            except Exception as e: say("     ", repr(e))
        get("/json/close/" + i)
    for what, url in (("links", SITE + "links.html"), ("example", "https://example.com/"), ("play", "https://play.google.com/console/about/")):
        i, s = tab(url); f = f"{what}-{name.replace(' ', '-')}"
        dim = s.js("[innerWidth,innerHeight,devicePixelRatio,scrollY].join()"); say("  ", what, "viewport", dim); w, h = [float(v) for v in dim.split(",")[:2]]
        picture(s, f, "shot", f + "-shot.png", format="png")
        if name != "showing" and what == "links":
            picture(s, f, "shot", f + "-nosurface.png", format="png", fromSurface=False)
            picture(s, f, "shot", f + "-beyond.png", format="png", captureBeyondViewport=True)
        s("Emulation.setEmulatedMedia", media="screen")
        picture(s, f, "pdf", f + ".pdf", printBackground=True, paperWidth=w / 96, paperHeight=h / 96, marginTop=0, marginBottom=0, marginLeft=0, marginRight=0, pageRanges="1")
        s("Emulation.setEmulatedMedia", media="")
        say("   left as:", s.js("[innerWidth,innerHeight,devicePixelRatio,scrollY].join()"), s.js("document.getElementById('s')?.textContent")); get("/json/close/" + i)
