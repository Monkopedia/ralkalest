import os,sys
sys.argv=["d",os.environ["OUT"],"x"]; exec(open(HERE+"/base.py").read())
import websocket,base64
U="http://127.0.0.1:8000/p.html?"; _n=[int(time.time())%100000*10]
def do(c,id=None,url=None,wait=10):
    _n[0]+=1; n=str(_n[0]); a=["am","broadcast","-a","com.monkopedia.ralkalest.HARNESS","--es","do",c,"--es","n",n]
    if id is not None: a+=["--ei","id",str(id)]
    if url: a+=["--es","url","'"+url+"'"]
    sh(*a)
    for _ in range(wait*4):
        m=re.search(r"cr_RalkHarness *: #"+n+r" (.*)",S.run(["adb","logcat","-d","-s","cr_RalkHarness"],capture_output=True,text=True).stdout)
        if m: return m.group(1).strip()
        time.sleep(.25)
    return "NO ANSWER"
class L: pass
def lists():
    t=do("list"); r=L(); r.raw=t
    f=lambda k:[(x.split("=",1)[0],x.split("=",1)[1].split("?")[-1]) for m in re.findall(k+r"\[([^\]]*)\]",t) for x in m.split()]
    r.ai,r.needs,r.yours,r.inc,r.other=map(f,["ai","needs","yours","incognito","other"]); return r
def where(name):
    l=lists(); return " ".join(k for k in ("ai","needs","yours","inc") for x in getattr(l,k) if x[1]==name)
def events(): return re.findall(r"cr_RalkHarness *: ! (.*)",S.run(["adb","logcat","-d","-s","cr_RalkHarness"],capture_output=True,text=True).stdout)
def hub(): return bool(find("hub_pane_host|tab_list_recycler","resource-id",1))
sys.path.insert(0,HERE+"/../.."); import phone
meant=set(); _do=do; _sh=sh
def do(c,*a,**k):
    if c=="die": meant.update(_sh("pidof",P).split())
    return _do(c,*a,**k)
def sh(*a):
    if a[:2]==("am","force-stop"): meant.update(_sh("pidof",P).split())
    return _sh(*a)
def crashes():
    """Since the last fresh start: what Android has on record, Java or native, a process that ended by a crash's signal, and a browser that went without our doing."""
    time.sleep(3); t=S.run(["adb","logcat","-b","main,system,crash","-d"],capture_output=True,text=True,errors="replace").stdout; assert len(t)>1000,"no log"
    bad=list(phone.crashes(_sh,P).values()); ours=set(re.findall(r"Start proc (\d+):"+re.escape(P)+r"[:/]",t))|set(re.findall(r"Process "+re.escape(P)+r"(?::\S+)? \(pid (\d+)\) has died",t))
    bad+=[m[0] for m in re.finditer(r"Process (\d+) exited due to signal (\d+).*",t) if m[2]!="9" and m[1] in ours]
    bad+=[m[0] for m in re.finditer(r"Process "+re.escape(P)+r" \(pid (\d+)\) has died.*",t) if m[1] not in meant]
    return bad
def done(): check("no crash, and no end of the browser but ours",not (c:=crashes()),c); print(sum(map(bool,res)),"of",len(res),"ok; crashes:",c)
def names(l): return sorted(x[1] for x in l)
def idof(name,l): return next((re.match(r"\d+",i)[0] for i,u in l if u==name),None)
def T(id,m,t=10,**k):
    pages()
    ws=websocket.create_connection("ws://127.0.0.1:19582/devtools/page/"+str(id),timeout=t,suppress_origin=True)
    try:
        ws.send(json.dumps({"id":1,"method":m,"params":k}))
        while 1:
            r=json.loads(ws.recv())
            if r.get("id")==1: return r.get("result",r)
    except Exception as e: return {"error":repr(e)}
    finally: ws.close()
def js(id,e,t=10): r=T(id,"Runtime.evaluate",t,expression=e,returnByValue=True,awaitPromise=True); return r.get("result",{}).get("value",r)
def snap(id,name):
    r=T(id,"Page.captureScreenshot",15,format="png")
    if "data" not in r: return r
    b=base64.b64decode(r["data"]); open(f"{D}/{name}.png","wb").write(b); import struct; return struct.unpack(">II",b[16:24])
def forward():
    S.run(["timeout","60","bash","-c","until adb shell cat /proc/net/unix | grep -q chrome_devtools_remote; do sleep 1; done"]); S.run(["adb","forward","tcp:19582","localabstract:chrome_devtools_remote"],capture_output=True); time.sleep(3)
def app(): sh("am","start","-W","-n",P+"/com.google.android.apps.chrome.Main"); forward(); time.sleep(3)
S.run(["adb","reverse","tcp:8000","tcp:18766"],capture_output=True); S.run(["adb","forward","tcp:19582","localabstract:chrome_devtools_remote"],capture_output=True)
_pages=pages; _open=open_
def link(): S.run(["adb","reverse","tcp:8000","tcp:18766"],capture_output=True); S.run(["adb","forward","tcp:19582","localabstract:chrome_devtools_remote"],capture_output=True)
def pages():
    for _ in range(4):
        link()
        try: return _pages()
        except OSError: time.sleep(1)
def open_(u): link(); _open(u)
