"""How often the page is black after a dark/light switch (8) and a window made anew (4): three buttons and gestures, toolbar on and off.

Chromium hands Android its pictures through SurfaceControl, with a fence that says when each is finished. The graphics
driver in this container can't make that fence, so Android may take a picture that isn't finished, and keeps showing it
black until the next one. So black pages with SurfaceControl on are only counted. With it off, as Chromium itself does on
emulators it knows by name, there must be none: one is a fault of the app, and fails.
OUT ending in black2 measures F-Droid's unchanged app, with its toolbar on, and only counts."""
import os,re,time,subprocess as S
D=os.environ["OUT"]; IN=os.environ["RUNNER_TEMP"]+"/in/"; OURS=not D.endswith("2"); P,APK=("com.monkopedia.ralkalest","test") if OURS else ("org.chromium.chrome.fdroid","unchanged"); X=f"/data/data/{P}/shared_prefs/{P}_preferences.xml"
def sh(c): return S.run(["adb","shell",c],capture_output=True,text=True,errors="replace",timeout=120).stdout
def black():
    b=S.run(["adb","exec-out","screencap"],capture_output=True).stdout; w,h=int.from_bytes(b[:4],"little"),int.from_bytes(b[4:8],"little"); p=len(b)-w*h*4
    return all(b[p+(y*w+60)*4:][:3]==b"\0\0\0" for y in (900,1300,1700))
def pic(n): S.run(["adb","exec-out","screencap","-p"],stdout=open(f"{D}/{n}.png","wb"))
def go(): sh(f"am start -W -n {P}/com.google.android.apps.chrome.Main"); time.sleep(5)
def rounds(nav,bar,sc):
    sh(f"am force-stop {P}; cmd uimode night no; settings put global always_finish_activities 0; cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.{nav}; echo '_ --disable-fre --no-first-run{'' if sc else ' --disable-features=AndroidSurfaceControl'}' > /data/local/tmp/chrome-command-line"); time.sleep(5)
    sh(f"""sed -i '/Chrome.BottomBar.Enabled/d; s#</map>#<boolean name="Chrome.BottomBar.Enabled" value="{'true' if bar else 'false'}" /></map>#' {X}"""); S.run(["adb","logcat","-c"]); go(); time.sleep(4)
    name=f"{nav}-toolbar-{'on' if bar else 'off'}-sc-{'on' if sc else 'off'}"; pic(name); used=f"{P}/ChromeChildSurface" in sh("dumpsys SurfaceFlinger"); shown=bool(re.search(r"ChromeImageButton\{\S+ V\S+ \S+ [^}]*bottom_bar_menu_image_button",sh("dumpsys activity top"))); r=""
    def one():
        b=black()
        if b: pic(name+"-black") if "X" not in r else 0; sh("input swipe 500 1500 500 1400 200"); time.sleep(2)
        return "X" if b else "."
    for i in range(8): sh("cmd uimode night "+("no" if i%2 else "yes")); time.sleep(6); r+=one()
    for i in range(4): sh("settings put global always_finish_activities 1; input keyevent HOME"); time.sleep(4); go(); sh("settings put global always_finish_activities 0"); r+=one()
    fences=S.run(["adb","logcat","-d"],capture_output=True,text=True,errors="replace").stdout.count("Failed to create android native fence"); why=[]
    if used!=sc: why.append(f"SurfaceControl in use is {used}")
    if shown!=bar: why.append(f"the toolbar's shown is {shown}")
    if OURS and not sc and "X" in r: why.append("black without SurfaceControl")
    print(f"{'FAIL' if why else 'ok'} {name}: dark {r[:8]} anew {r[8:]}, {r.count('X')} of 12 black, {fences} fences failed{'; '+', '.join(why) if why else ''}",flush=True); return not why
S.run(["adb","reverse","tcp:8000","tcp:18766"]); S.run(["adb","logcat","-c"]); S.run(["adb","install","-r","-g",IN+APK+".apk"],capture_output=True); sh("pm clear "+P); sh(f"echo '_ --disable-fre --no-first-run' > /data/local/tmp/chrome-command-line; am set-debug-app --persistent {P}; cmd uimode night no"); print("shell is",sh("id -un").strip())
sh(f"am start -W -n {P}/com.google.android.apps.chrome.Main -a android.intent.action.VIEW -d http://127.0.0.1:8000/p.html?One"); time.sleep(10)
crashes=[]; ok=[rounds(n,b,s) for s in (True,False) for n in ("threebutton","gestural") for b in ((True,False) if OURS else (True,))]
crashes=[l for l in S.run(["adb","logcat","-b","crash","-d"],capture_output=True,text=True).stdout.split("\n") if re.search("F DEBUG|FATAL",l)][:4]
print(f"{sum(ok)} of {len(ok)} ok; crashes: {crashes}")
