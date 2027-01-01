import os,sys; HERE=os.path.dirname(os.path.abspath(sys.argv[0])); exec(open(HERE+"/head.py").read())
# Android's own permissions are given: a page behind asks for what the site doesn't have yet
M="http://127.0.0.1:8000/more.html?"
for x in ("CAMERA","RECORD_AUDIO","ACCESS_COARSE_LOCATION","ACCESS_FINE_LOCATION"): sh("pm","grant",P,"android.permission."+x)
open_(U+"One"); pid=sh("pidof",P).split()
for draw in (False,True):
    M=("http://localhost:8000" if draw else "http://127.0.0.1:8000")+"/more.html?"
    for i,word in (("mi","mic"),("ge","where"),("no","notify")):
        a=do("open",url=M+"Ask"); time.sleep(3)
        if draw: do("draw",a)
        js(a,f"said=null;setTimeout(()=>document.getElementById('{i}').click(),50);1"); time.sleep(3); s=js(a,"said"); check(f"{i} behind, drawn {draw}: refused, the browser lives",s is not None and "error" not in str(s) and sh("pidof",P).split()[:1]==pid[:1],s)
        do("show",a); time.sleep(4); tp(a,i); ok=bool(find("(?i)^allow","text",2)); check("  asked properly in front",ok,[n["text"] for n in nodes() if n["text"]][:4]); sh("input","keyevent","4"); time.sleep(1); app(); do("close",a); time.sleep(1)
# closed while the refusal is on its way
a=do("open",url=M+"Ask"); time.sleep(3); js(a,"said=null;setTimeout(()=>document.getElementById('mi').click(),10);1"); do("close",a); time.sleep(3); check("closed meanwhile",sh("pidof",P).split()[:1]==pid[:1])
done()
