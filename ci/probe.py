"""What does CDP allow on the unmodified F-Droid build? Runs from adb's shell user."""
import base64, json, os, subprocess, sys, time, urllib.request
import websocket
OUT = sys.argv[1]
DEVTOOLS = os.environ.get("DEVTOOLS_PORT", "9222")
def sh(c, t=60):
    r = subprocess.run(["adb", "shell", c], capture_output=True, text=True, timeout=t); return (r.stdout + r.stderr).strip()
def http(p, m="GET"):
    try:
        return json.load(urllib.request.urlopen(urllib.request.Request(f"http://localhost:{DEVTOOLS}" + p, method=m), timeout=10))
    except Exception as e:
        return f"ERR {e} {getattr(e, 'read', lambda: b'')()[:200]}"
class WS:
    def __init__(s, u): s.w = websocket.create_connection(u, timeout=15, suppress_origin=True); s.n = 0
    def call(s, m, t=15, **p):
        s.n += 1; s.w.settimeout(t); t0 = time.time(); s.w.send(json.dumps(dict(id=s.n, method=m, params=p)))
        try:
            while True:
                r = json.loads(s.w.recv())
                if r.get("id") == s.n: r["ms"] = int((time.time() - t0) * 1000); return r
        except Exception as e: return {"error": f"{type(e).__name__} after {time.time()-t0:.0f}s"}
def show(k, v): print(f"## {k}: {json.dumps(v)[:400]}", flush=True)
PAGE = "data:text/html,<title>P</title><body style='font-size:40px'><button id=b onclick=\"this.textContent='clicked '+event.isTrusted\">press</button><br><input id=i>"
print("sockets", sh("cat /proc/net/unix | grep devtools"))
show("version", http("/json/version")); show("list", http("/json/list"))
v = http("/json/version"); b = WS(v["webSocketDebuggerUrl"])
show("PUT /json/new", http("/json/new?about:blank", "PUT"))
show("createTarget", b.call("Target.createTarget", url="about:blank"))
show("createTarget bg", b.call("Target.createTarget", url="about:blank", background=True))
lst = http("/json/list"); show("list", lst)
t = [x for x in lst if x["type"] == "page"][0]; print("using", t["url"])
p = WS(t["webSocketDebuggerUrl"])
def battery(name, focus):
    print(f"\n==== {name} focusEmulation={focus}", flush=True)
    print(sh("dumpsys power | grep -m1 mWakefulness=; dumpsys activity activities | grep -m1 -i topResumed"))
    show("focus", p.call("Emulation.setFocusEmulationEnabled", enabled=focus))
    show("nav", p.call("Page.navigate", url="https://example.com/")); time.sleep(4)
    show("title", p.call("Runtime.evaluate", expression="document.title+' '+document.readyState+' '+document.visibilityState"))
    p.call("Page.navigate", url=PAGE); time.sleep(2)
    r = p.call("Runtime.evaluate", returnByValue=True, expression="(()=>{let r=document.getElementById('b').getBoundingClientRect();return [r.x+r.width/2,r.y+r.height/2,innerWidth,innerHeight]})()")
    show("rect", r)
    try: x, y = r["result"]["result"]["value"][:2]
    except Exception: return
    for ty in ("mousePressed", "mouseReleased"):
        show(ty, p.call("Input.dispatchMouseEvent", t=6, type=ty, x=x, y=y, button="left", clickCount=1))
    show("after click", p.call("Runtime.evaluate", expression="document.getElementById('b').textContent"))
    p.call("Runtime.evaluate", expression="document.getElementById('i').focus()")
    show("insertText", p.call("Input.insertText", t=6, text="hello"))
    show("value", p.call("Runtime.evaluate", expression="document.getElementById('i').value"))
    s = p.call("Page.captureScreenshot", t=10, format="jpeg", quality=70)
    if "result" in s:
        d = base64.b64decode(s["result"]["data"]); open(f"{OUT}/{name}-{focus}.jpg", "wb").write(d); show("screenshot", {"bytes": len(d), "ms": s["ms"]})
    else: show("screenshot", s)
battery("foreground", False)
battery("foreground", True)
sh("input keyevent HOME"); time.sleep(3)
battery("home", False)
if "error" in p.call("Runtime.evaluate", expression="1"): p = WS(t["webSocketDebuggerUrl"])
battery("home", True)
sh("input keyevent KEYCODE_SLEEP"); time.sleep(5)
battery("screenoff", False)
if "error" in p.call("Runtime.evaluate", expression="1"): p = WS(t["webSocketDebuggerUrl"])
battery("screenoff", True)
