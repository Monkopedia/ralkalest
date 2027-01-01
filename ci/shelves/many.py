import os,sys; HERE=os.path.dirname(os.path.abspath(sys.argv[0])); exec(open(HERE+"/head.py").read())
# Several tabs wait for the person at once: their cards, pictures and number on the shelves. Needs the AI's tools to take a tab's number.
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
V="http://127.0.0.1:8000/%s"
sh("cmd","uimode","night","no"); sh("settings","put","secure","accessibility_interactive_ui_timeout_ms","60000")
for x in ("RECORD_AUDIO","ACCESS_COARSE_LOCATION","ACCESS_FINE_LOCATION"): sh("pm","grant",P,"android.permission."+x)
S.run(["bash",HERE+"/start.sh","same"],capture_output=True)


def made(o): m=re.search(r"Tab (\d+)",o); return int(m[1]) if m else None
def grid():
    """The cards on the screen: title, and the middle of its picture."""
    im=pic("grid"); out={}
    for x in nodes():
        m=re.match(r"(?:Selected )?(.+), Tab",x["content-desc"])
        if m: q=box(x); out[m[1]]=im.getpixel(((q[0]+q[2])//2,(q[1]+q[3])//2+60))
    return out
near=lambda c,w: max(abs(p-v) for p,v in zip(c,w))<24
def n(s): v=bar_().get(s,"?"); return 0 if v=="no" else int(v) if v.isdigit() else -1
# Pages with a colour each, so that a card can't have another one's picture.
COLOUR={"Red":(200,0,0),"Green":(0,150,0),"Blue":(0,0,200)}
open_(U+"One"); t={}
for name,c in COLOUR.items():
    o=tool("open",url=V%"p.html?"+name); t[name]=made(o); time.sleep(1)
    dev=next(re.match(r"\d+",i)[0] for i,u in lists().ai if u.endswith("?"+name)); js(dev,"document.body.innerHTML='';document.documentElement.style.background='rgb(%d,%d,%d)';document.body.style.background='transparent';1"%c); tool("read",tab=t[name]); time.sleep(4)
check("setup: three tabs, each with its own number",None not in t.values() and len(set(t.values()))==3,t)
switcher(); b("Your AI"); time.sleep(3); g=grid(); pic("many-ai")
check("each card on Your AI has its own page's picture",all(any(k.endswith(x) and near(v,COLOUR[x]) for k,v in g.items()) for x in COLOUR),g); check("  none waits",n("Needs you")==0 and n("Your AI")==3,bar_())
for k,x in enumerate(("Red","Green"),1):
    o=tool("your_turn",tab=t[x],message="Look at "+x); time.sleep(2)
    check(f"{x} waits: Needs you counts {k}",n("Needs you")==k and n("Your AI")==3-k,bar_())
b("Needs you"); time.sleep(3); g=grid(); pic("many-needs")
check("both are on Needs you, each still with its picture",len(g)==2 and all(any(k.endswith(x) and near(v,COLOUR[x]) for k,v in g.items()) for x in ("Red","Green")),g); check("  no card is filled",not chosen_cards(),chosen_cards())
b("Your AI"); time.sleep(3); g=grid(); check("the third isn't",len(g)==1 and "Blue" in str(g),g)
# One is opened and handed back: the other stays as it is.
b("Needs you"); time.sleep(2); tap("^(Selected )?(Page )?Red, Tab","content-desc"); time.sleep(3); pic("many-red"); w=words(); check("opened from Needs you: its own message","Look at Red" in str(w) and "Look at Green" not in str(w),w[:12])
clear(); check("  handed back",tap("^(Hand back|Done|Give back.*)$")); time.sleep(3)
if not bar_(): switcher()
time.sleep(2); check("Needs you counts one again",n("Needs you")==1,bar_()); b("Needs you"); time.sleep(3); g=grid(); pic("many-one"); check("  the other is still there, with its picture",len(g)==1 and any(k.endswith("Green") and near(v,COLOUR["Green"]) for k,v in g.items()),g)
# Closing one that waits takes its number away.
tap("Close (Page )?Green tab","content-desc"); time.sleep(6); check("closed: nobody waits",n("Needs you")==0,(bar_(),words()[:8]))
done()
