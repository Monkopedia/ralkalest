import os,sys; HERE=os.path.dirname(os.path.abspath(sys.argv[0])); exec(open(HERE+"/head.py").read())
# What Jason approved on January 1, 2027: cards, pictures, the bar on Incognito, "Undo", "Inactive items", and questions nobody saw
import io; from PIL import Image
def pic(n):
    raw=S.run(["adb","exec-out","screencap","-p"],capture_output=True).stdout; open(f"{D}/{n}.png","wb").write(raw); return Image.open(io.BytesIO(raw)).convert("RGB")
def tool(name,**a):
    """Through the service, as the AI calls it."""
    import shlex; o=sh("content call --uri content://"+P+".harness --method "+name+" --arg "+shlex.quote(json.dumps(a))); print("  tool",name,o.strip()[:200]); return o
def words(): return [n["text"] for n in nodes() if n["text"]]
def card(t): return find(f"^(Selected.*)?{t}.*, Tab","content-desc",3)
def chosen_cards():
    """The filled ones: teal metal around the page's name."""
    im=pic("cards"); out=[]
    for n in nodes():
        if re.search(", Tab$",n["content-desc"]):
            q=box(n); w=q[2]-q[0]; c=[im.getpixel((q[0]+w*k//20,q[1]+12)) for k in range(5,16)]
            if sum(g-r for r,g,b in c)/len(c)>50: out.append(n["content-desc"])
    return out
def undo(): return "Undo" in words()
V="http://127.0.0.1:8000/%s.html"
sh("cmd","uimode","night","no"); sh("settings","put","secure","accessibility_interactive_ui_timeout_ms","60000")
for x in ("RECORD_AUDIO","ACCESS_COARSE_LOCATION","ACCESS_FINE_LOCATION"): sh("pm","grant",P,"android.permission."+x)
S.run(["bash",HERE+"/start.sh","same"],capture_output=True)

print("-- 2: a picture for a tab nobody looked at")
open_(U+"One"); tool("open",url=V%"pink"); k=next(re.match(r"\d+",i)[0] for i,u in lists().ai if "pink" in u); time.sleep(8)
n=do("open",url=U+"Wait"); time.sleep(2); do("turn",n,"Sign in"); time.sleep(1)
switcher(); b("Your AI"); time.sleep(3); im=pic("2-picture"); c=[x for x in nodes() if re.search(", Tab",x["content-desc"])]; print("  cards",[x["content-desc"] for x in c]); q=box(c[0]) if c else [0,0,9,9]
mid=im.getpixel(((q[0]+q[2])//2,(q[1]+q[3])//2+60)); PINK=(255,0,255); pink=max(abs(p-w) for p,w in zip(mid,PINK))
check("2: the card has the page's picture",pink<24,(mid,PINK)); check("  and it never came to the front","pink" in str(lists().ai),lists().raw)

print("-- 1: no card is filled on the AI's shelves")
check("1: none on Your AI",not chosen_cards(),chosen_cards()); b("Needs you"); time.sleep(2); pic("1-needs"); check("1: none on Needs you",card("Page Wait") is not None and not chosen_cards(),chosen_cards())
b("Yours"); time.sleep(2); pic("1-yours"); check("1: the current tab's on Yours",len(chosen_cards())==1,chosen_cards())

print("-- 4: Undo goes when the shelf is left")
for i,(at,to,page) in enumerate((("Yours","Your AI","Two"),("Your AI","Needs you","Gone"),("Needs you","Yours","Left"))):
    if at=="Yours": tap("^(Selected.*)?Page One","content-desc"); open_(U+page); open_(U+"One"); switcher()
    else:
        x=do("open",url=U+page); time.sleep(2)
        if at=="Needs you": do("turn",x,"Sign in")
    b(at); time.sleep(1); tap(f"^Close .*Page {page}","content-desc"); there=undo(); b(to); time.sleep(1); gone=not undo(); pic(f"4-{i}"); b(at); time.sleep(1)
    check(f"4: {at}: offers Undo, and not once on {to}",there and gone,(there,gone)); check("  the tab stays closed",where(page)=="" and not card("Page "+page) and not undo(),where(page))
x=do("open",url=U+"Kept"); time.sleep(2); b("Your AI"); time.sleep(1); tap("^Close .*Page Kept","content-desc"); tap("^Undo$","text"); time.sleep(2); check("4: Undo still works on the shelf itself",where("Kept")=="ai",where("Kept"))

print("-- 3: the bar on the Incognito shelf")
def bar_light(n):
    im=pic(n); bs=[box(x) for x in nodes() if re.match(r"(Yours|Needs you|Your AI|Incognito), (no|\d+) tab",x["content-desc"])]; W=im.size[0]; y=min(x[1] for x in bs)+4; return sum(sum(im.getpixel((x,y)))/3 for x in range(10,W-10,40))/len(range(10,W-10,40))
b("Yours"); time.sleep(1); light=bar_light("3-yours"); tap("menu_button|Customize|More options"); tap("New Incognito tab","text"); time.sleep(3); open_(U+"Hidden"); switcher(); time.sleep(2); b("Incognito"); time.sleep(1); dark=bar_light("3-incognito")
check("3: dark on Incognito, in the light theme",light>150 and dark<90,(round(light),round(dark))); b("Yours"); time.sleep(1); again=bar_light("3-back"); check("  light again on Yours",abs(again-light)<12,round(again))

print("-- 8: questions nobody saw")
def ask(id,i="mi",t=3): js(id,f"said=null;setTimeout(()=>document.getElementById('{i}').click(),50);1"); time.sleep(t); return js(id,"said")
def state_(id,n="microphone"): return js(id,f"navigator.permissions.query({{name:'{n}'}}).then(r=>r.state)")
def asked(id,i="mi"): clear(); js(id,"said=null"); tp(id,i); return bool(find("(?i)^(allow|while visiting|allow while)","text",5))
def no():
    if find("(?i)^(allow|while visiting|allow while)","text",1): sh("input","keyevent","4"); time.sleep(2)
def behind(id): switcher(); time.sleep(3); do("draw",id)
for i,n,host,name in [(i,n,h%(n[:3]),name) for i,n in (("ge","geolocation"),("mi","microphone")) for h,name in (("http://%s-a.localhost:8000","never seen"),("http://%s-b.localhost:8000","seen twice before"),("http://%s-c.localhost:8000","seen only"))]:
    print("  ",n,name); app()
    a=do("open",url=host+"/more.html?Ask"); time.sleep(3); seen=0
    if name!="never seen":
        do("show",a); time.sleep(3)
        for _ in range(2 if "twice" in name else 3): seen+=asked(a,i); no()
        check(f"8: {n}, {name}: asked each time",seen==(2 if "twice" in name else 3),seen)
    if name=="seen only": check(n+": three questions let go in front still block, as in Chromium",state_(a,n)=="denied" and not asked(a,i),state_(a,n)); do("close",a); continue
    if name!="never seen": behind(a)
    else: do("draw",a)
    said=[]
    for _ in range(6): do("draw",a); said.append(ask(a,i))
    check(f"8: {n}, {name}: six unseen are each refused",all(re.search("NotAllowed|denied",str(x)) for x in said),said); check("  and the site isn't blocked, nor allowed",state_(a,n)=="prompt",state_(a,n))
    do("show",a); time.sleep(3); check("  the person is asked, in front",asked(a,i),words()[:6]); pic("8-"+n+"-"+name.replace(" ","-")); no(); 
    if name!="never seen": more=asked(a,i); no(); check("  the earlier times still count: blocked after two more",more and state_(a,n)=="denied",(more,state_(a,n)))
    do("close",a); time.sleep(1)
a=do("open",url="http://b.localhost:8000/more.html?Ask"); time.sleep(3); said=[]
for _ in range(5): do("draw",a); said.append(ask(a,"no"))
check("8: notifications: five unseen don't block",state_(a,"notifications")=="prompt",(said,state_(a,"notifications"))); do("close",a)

print("-- 7: Inactive items only on Yours")
sh("am","start","-n",P+"/com.google.android.apps.chrome.Main"); do("archive"); [open_(U+"Same") for _ in range(3)]; open_(U+"Last"); time.sleep(6); kill(); time.sleep(8); kill(); time.sleep(8); switcher(); time.sleep(2)
inactive=lambda: any(re.search("(?i)inactive",w) for w in words()+[n["content-desc"] for n in nodes()])
print("  ",words()[:8]); pic("7-first")
def leave():
    if "Archive duplicate tabs" in words(): sh("input","keyevent","4"); time.sleep(2); print("   left its settings")
leave(); b("Yours"); time.sleep(2); leave(); pic("7-yours"); check("7: on Yours",bool(bar_()) and inactive(),words()[:12])
for s in ("Needs you","Your AI"): b(s); time.sleep(2); pic("7-"+s.replace(" ","-")); check(f"7: not on {s}, which has tabs",int(bar_().get(s,0))>0 and not inactive(),(bar_(),words()[:10]))
done()
