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

_sw=switcher
def switcher():
    # The message of a turn, which a restart brings back, lies over everything
    if find("^OK$","text",1): tap("^OK$","text")
    return _sw()
