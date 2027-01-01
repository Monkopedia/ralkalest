import os,sys; HERE=os.path.dirname(os.path.abspath(sys.argv[0])); exec(open(HERE+"/head.py").read())
for x in ("CAMERA","RECORD_AUDIO"): sh("pm","grant",P,"android.permission."+x)
# page dialogs, permissions and a file chooser in a tab of the AI's: behind a person's tab, and then in the window
M="http://127.0.0.1:8000/more.html?"
sh("pm","grant",P,"android.permission.CAMERA"); sh("pm","revoke",P,"android.permission.ACCESS_FINE_LOCATION"); sh("pm","revoke",P,"android.permission.ACCESS_COARSE_LOCATION"); sh("pm","revoke",P,"android.permission.RECORD_AUDIO")
open_(U+"One"); a=do("open",url=M+"Ask"); time.sleep(4); do("draw",a); time.sleep(1)
def texts(): return [n["text"] for n in nodes() if n["text"]]
def press(id,t=3): return js(a,f"said=null;setTimeout(()=>document.getElementById('{id}').click(),50);1",t)
def said(): return js(a,"said",4)
def foreground(): return [i[1] for i in lists().yours if not i[0].endswith("h")]
def quiet(what):
    t=texts(); ok=foreground()==["One"]; shot("d-"+what); return ok,t
def handle(ok):
    pages()
    import threading
    ws=websocket.create_connection("ws://127.0.0.1:19582/devtools/page/"+a,timeout=8,suppress_origin=True); out=[]
    try:
        ws.send(json.dumps({"id":1,"method":"Page.enable"})); ws.send(json.dumps({"id":2,"method":"Runtime.evaluate","params":{"expression":ok[0],"userGesture":True}}))
        t=time.time()
        while time.time()-t<7:
            r=json.loads(ws.recv())
            if r.get("method")=="Page.javascriptDialogOpening": out.append(r["params"]["type"]); ws.send(json.dumps({"id":3,"method":"Page.handleJavaScriptDialog","params":{"accept":True,"promptText":"Bo"}}))
            if r.get("id")==3: out.append("handled" if "result" in r else r); break
    except Exception as e: out.append(repr(e)[:60])
    ws.close(); return out
for k,want in (("al","alerted"),("co",True),("pr","Bo")):
    r=handle((f"setTimeout(()=>document.getElementById('{k}').click(),50)",)); time.sleep(1); check(f"{k} behind: DevTools answers it, nothing on screen",r[-1:]==["handled"] and said()==want and quiet(k)[0],(r,said()))
press("al"); time.sleep(2); ok,t=quiet("al-nobody"); print("alert that nobody answers, screen:",t[:8]); check("unanswered alert: person's tab stays in front",ok); print("  page then says",said())
for k in ("ge","no","mi"):
    press(k); time.sleep(3); ok,t=quiet(k); check(f"{k} behind: no prompt over the person's tab",ok and not any(re.search("(?i)allow|block|know your location",x) for x in t),t[:8]); print("  page says",said())
press("fi"); time.sleep(2); ok,t=quiet("fi"); foc=sh("dumpsys","activity","activities"); top=re.findall(r"topResumedActivity=.*?(\S+/\S+)",foc)[:1]; check("file chooser behind: doesn't come up",ok and P in str(top),top)
press("dl"); time.sleep(3); ok,t=quiet("dl"); print("download behind: screen",t[:8])
press("fs"); time.sleep(2); print("full screen behind:",said(),quiet("fs")[0])
press("po"); time.sleep(3); print("popup without a click:",said(),lists().raw)
r=T(a,"Runtime.evaluate",5,expression="document.getElementById('po').click()",userGesture=True); time.sleep(3); l=lists(); pop=idof("signin",l.ai); check("pop-up behind with a click: the AI's, on its shelf",pop and do("whose",pop)=="AI" and foreground()==["One"],l.raw)
# the same in the window, in the person's turn
do("turn",a,"Please allow it"); do("show",a); time.sleep(3)
print("on opening:",texts()[:12]); shot("d-open")
tp(a,"al"); t=texts(); shot("d2-al"); check("alert in front shows",any("Hi"==x for x in t),t); tap("^OK$"); check("  and is answered",said()=="alerted")
for k,y in (("ge","where|denied"),("no","notify"),("mi","mic")):
    tp(a,k); t=texts(); shot("d2-"+k); check(f"{k} in front asks",any(re.search("(?i)allow",x) for x in t),t[:8]); tap("(?i)^(allow this time|while using the app|allow while visiting|allow)$"); time.sleep(1); tap("(?i)^(allow this time|while using the app|only this time|allow)$") if find("(?i)^(while using the app|only this time)$","text",1) else 0; time.sleep(3); print("  page says",said())
js(a,"hit=[];addEventListener('click',e=>hit.push(e.target.id+e.isTrusted),true);fi.oncancel=()=>hit.push('cancelled');1"); print("before",js(a,"[navigator.userActivation.isActive,document.visibilityState,document.hasFocus()]")); tp(a,"fi"); time.sleep(1); print("clicked",js(a,"hit"));
if not js(a,"hit"):
    print("   second tap at:",js(a,"var q=fi.getBoundingClientRect();[q.x,q.y,q.width,q.height,scrollY,visualViewport.offsetTop,visualViewport.scale,innerHeight]"),[(n["resource-id"][-30:],n["text"][:30],box(n)) for n in nodes() if box(n)[1]<700][:25])
    js(a,"addEventListener('pointerdown',e=>hit.push('down '+e.target.id+e.clientX+','+e.clientY),true);1"); tp(a,"fi"); print("   second:",js(a,"hit"))
t=texts(); shot("d2-fi"); top=re.findall(r"topResumedActivity=.*?(\S+/\S+)",sh("dumpsys","activity","activities"))[:1]; check("file chooser in front opens",P+"/org" not in str(top) or any("Files" in x for x in t),(top,t[:6])); sh("input","keyevent","4"); time.sleep(3); print(lists().raw); check("  cancelled: still the waiting tab",do("whose",a)=="WAITING" and foreground()==["Ask"])
# a dialog that's open when the tab goes home
tp(a,"al"); switcher() or sh("input","keyevent","4"); time.sleep(2); print("alert open, leaving:",lists().raw,texts()[:5])
done()
