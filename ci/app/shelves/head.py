exec(open(HERE+"/lib2.py").read())
S.run(["bash",HERE+"/start.sh","same"],capture_output=True)
b=lambda n: tap("^"+n+",","content-desc")
def cards_(): return sorted({m.group(1) for n in nodes() for m in [re.match(r"Page (\w+), Tab|Selected.*Page (\w+)",n["content-desc"])] if m and m.group(1)})
def bar_(): return {n["content-desc"].split(",")[0]:n["content-desc"].split(", ")[1].split()[0] for n in nodes() if re.match(r"(Yours|Needs you|Your AI|Incognito), (no|\d+) tab",n["content-desc"])}
def chosen(): return [n["content-desc"].split(",")[0] for n in nodes() if n["selected"]=="true" and re.match(r"(Yours|Needs you|Your AI|Incognito),",n["content-desc"])]
def state(): l=lists(); return tuple(tuple(names(getattr(l,k))) for k in ("ai","needs","yours"))
def kill(stop=False):
    if stop: sh("am","force-stop",P)
    else: do("die",wait=1)
    time.sleep(3); app(); time.sleep(4)
def tp(tab,id):
    r=js(tab,f"said=null;var q=document.getElementById('{id}').getBoundingClientRect();JSON.stringify([q.x+q.width/2,q.y+q.height/2,devicePixelRatio,visualViewport.scale])"); x,y,d,z=json.loads(r)
    bot=max([box(n)[3] for n in nodes() if re.search("toolbar$|control_container|url_bar",n["resource-id"]) and box(n)[1]<400] or [331]); sh("input","tap",str(int(x*d*z)),str(int(y*d*z+bot))); time.sleep(3)

def clear():
    """What lies over everything: the message of a turn. Chromium's pop-up about its bottom toolbar never shows, so that's a failure."""
    t=[n["text"] for n in nodes()]
    if "Your AI needs you" in t: tap("^OK$","text")
    if any("as your default browser" in x for x in t): tap("^CANCEL$","text")
    if "Got it" in t: check("no pop-up about the bottom toolbar",False); tap("^Got it$","text")
_sw=switcher; _tp=tp; _check=check
def switcher():
    clear(); r=_sw()
    # After a start the message can come up just then, and takes the tap.
    if any("needs you" in n["text"] and n["text"]!="Needs you" for n in nodes()) and find("^OK$","text",1): clear(); r=_sw()
    return r
def tp(tab,id):
    clear(); time.sleep(1)
    # Chromium's own hints point at its buttons. uiautomator doesn't list them, and the first tap anywhere only closes them.
    if "PopupWindow:" in sh("dumpsys","window","windows"): print("a bubble"); sh("input","tap","360","700"); time.sleep(1)
    return _tp(tab,id)
def check(name,ok,info=''):
    _check(name,ok,info)
    if not ok: shot(f"FAIL-{len(res)}"); print("   on screen:",[n["text"] or n["content-desc"] for n in nodes() if n["text"] or n["content-desc"]][:14])
