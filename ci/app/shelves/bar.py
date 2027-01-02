"""Where the toolbar at the bottom is, above three buttons: after a start, a switch to dark and back, and a window made anew. Compares apps if OUT/../in has them."""
import os,sys,re,time,subprocess as S
D=os.environ["OUT"]; IN=os.environ["RUNNER_TEMP"]+"/in/"; bad=0; n=0; crashes=[]
def sh(c): return S.run(["adb","shell",c],capture_output=True,text=True,timeout=120).stdout
def shot(x): open(f"{D}/{x}.png","wb").write(S.run(["adb","exec-out","screencap","-p"],capture_output=True).stdout)
def nodes(): sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml"); return re.findall(r"<node [^>]*>",sh("cat /sdcard/u.xml"))
def box(x): return list(map(int,re.findall(r"-?\d+",re.search(r'bounds="([^"]+)"',x)[1])))
def at(rx,key="resource-id"):
    for x in nodes():
        if re.search(key+'="[^"]*'+rx,x): return box(x)
O="com.monkopedia.ralkalest"; P0=""
dens=int(re.findall(r"\d+",sh("wm density"))[-1])/160
def nav():
    """The top of Android's own bar."""
    t=sh("dumpsys window windows"); m=re.search(r"Window #\d+ Window\{\S+ u0 NavigationBar0\}.*?(?:m?[Ff]rame=)\[(\d+),(\d+)\]",t,re.S); return int(m[2]) if m else None
popup=[]
def colours():
    """Android's bar at its left edge, and the toolbar just above it."""
    b=S.run(["adb","exec-out","screencap"],capture_output=True).stdout; w,h=int.from_bytes(b[:4],"little"),int.from_bytes(b[4:8],"little"); k=nav(); p=len(b)-w*h*4
    at=lambda y: tuple(b[p+(y*w+12)*4:][:3]); return at(k+60),at(k-12)
def clear():
    if P0==O and any('text="Got it"' in x for x in nodes()): popup.append(1)
    for t in ("Got it","No thanks","Use without an account","CANCEL","OK"):
        q=next((box(x) for x in nodes() if f'text="{t}"' in x),None)
        if q: sh(f"input tap {(q[0]+q[2])//2} {(q[1]+q[3])//2}"); time.sleep(2)
def tree(P,name):
    t=sh(f"dumpsys activity {P}"); open(f"{D}/{name}.txt","w").write(t+"\n\n"+sh("dumpsys window windows"))
    for l in t.split("\n"):
        if re.search(r"chin|bottom_container|bottom_controls|bottom_bar|id/content |control_container",l): print("     ",l.strip()[:170])
def look(P,app,what,must):
    global bad,n
    clear(); q=at("tab_switcher_button"); k=nav(); d=round((k-(q[1]+q[3])/2)/dens) if q and k else None; n+=1; c=colours() if k else ((0,),(1,)); near=max(abs(x-y) for x,y in zip(*c))<4; ok=d is not None and d<48 and near
    bad+=must and not ok; print(("ok   " if ok else "FAIL " if must else "bad  ")+f"{app}, {what}: the button's middle is {d} dp above Android's bar, whose colour is {'the same' if near else 'not the same: %s and %s'%c}",flush=True)
    if not ok or app=="ours" and what in ("dark 2","light 2","made anew 1","restarted 1"): shot(f"{app}-{what}".replace(" ","-")); tree(P,f"{app}-{what}".replace(" ","-"))
    return ok
def go(P): sh(f"am start -W -n {P}/com.google.android.apps.chrome.Main"); time.sleep(5)
def run(P,app,must,rounds=4):
    global P0; P0=P
    sh(f"echo '_ {os.environ['FLAGS']}' > /data/local/tmp/chrome-command-line; am set-debug-app --persistent {P}; cmd uimode night no; settings put global always_finish_activities 0")
    sh(f"am start -W -n {P}/com.google.android.apps.chrome.Main -a android.intent.action.VIEW -d http://127.0.0.1:8000/p.html?One"); time.sleep(8); clear(); go(P); shot(app+"-start"); look(P,app,"started",must)
    for i in range(1,rounds+1):
        sh("cmd uimode night yes"); time.sleep(6); look(P,app,f"dark {i}",must); sh("cmd uimode night no"); time.sleep(6); look(P,app,f"light {i}",must)
    for i in range(1,rounds+1):
        sh("settings put global always_finish_activities 1; input keyevent HOME"); time.sleep(4); go(P); look(P,app,f"made anew {i}",must); sh("settings put global always_finish_activities 0")
    for i in range(1,rounds+1): sh(f"am force-stop {P}"); go(P); time.sleep(3); look(P,app,f"restarted {i}",must)
G="cmd overlay enable-exclusive --category com.android.internal.systemui.navbar."
def gestures(P,app):
    """Where the button is with gestures: switched to while the app is open, after a start, in the dark, back, and in a window made anew."""
    global P0; P0=P; r=[]
    sh(G+"threebutton"); time.sleep(6); go(P); sh("cmd uimode night yes"); time.sleep(6); sh("cmd uimode night no"); time.sleep(6)
    sh(G+"gestural"); time.sleep(8); go(P); clear(); r.append(at("tab_switcher_button")); shot(app+"-gestures-switched"); sh(f"am force-stop {P}"); go(P); time.sleep(3); clear(); r.append(at("tab_switcher_button")); shot(app+"-gestures")
    for m in ("yes","no"): sh("cmd uimode night "+m); time.sleep(6); clear(); r.append(at("tab_switcher_button")); shot(f"{app}-gestures-{m}")
    sh("settings put global always_finish_activities 1; input keyevent HOME"); time.sleep(4); go(P); clear(); r.append(at("tab_switcher_button")); sh("settings put global always_finish_activities 0")
    print("   with gestures,",app,r,flush=True); return r
def say(ok,what):
    global bad,n
    n+=1; bad+=not ok; print(("ok   " if ok else "FAIL ")+what,flush=True)
S.run(["adb","reverse","tcp:8000","tcp:18766"]); S.run(["adb","logcat","-c"])
buttons=sh("cmd overlay list | grep -i navbar"); print(buttons); print("nav",nav(),"density",dens,sh("settings get secure navigation_mode"))
if os.path.exists(IN+"unchanged.apk"):
    print(S.run(["adb","install","-r","-g",IN+"unchanged.apk"],capture_output=True,text=True).stdout.strip()[-60:]); F="org.chromium.chrome.fdroid"; run(F,"F-Droid",False,1); theirs=gestures(F,"F-Droid"); sh(G+"threebutton"); time.sleep(6); sh("pm uninstall org.chromium.chrome.fdroid")
if os.path.exists(IN+"today.apk"):
    sh("pm uninstall "+O); print(S.run(["adb","install","-g",IN+"today.apk"],capture_output=True,text=True).stdout.strip()[-60:]); run(O,"today",False,1); sh("pm uninstall "+O)
S.run(["adb","install","-r","-g",IN+"test.apk"],capture_output=True); sh("pm clear "+O); print("   pop-ups in today's app, which has the same name:",len(popup)); popup.clear(); run(O,"ours",True)
ours=gestures(O,"ours"); up=lambda r:[b and (b[1],b[3]) for b in r]; say(None not in ours and up(ours)==up(theirs),"with gestures ours is where F-Droid's is, each time")
sh(G+"threebutton"); time.sleep(8); go(O); look(O,"ours","buttons again",True)
say(not popup,"Chromium's pop-up about its toolbar never showed")
crashes=[l for l in S.run(["adb","logcat","-d"],capture_output=True,text=True).stdout.split("\n") if re.search("F DEBUG|FATAL",l)][:4]
print(f"{n-bad} of {n} ok; crashes: {crashes}")
