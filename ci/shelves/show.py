import os,sys; HERE=os.path.dirname(os.path.abspath(sys.argv[0])); exec(open(HERE+"/head.py").read())
M="http://127.0.0.1:8000/more.html?"
def top(): return re.findall(r"topResumedActivity=.*?(\S+/\S+)",sh("dumpsys","activity","activities"))[0]
def texts(): return [n["text"] for n in nodes() if n["text"]]
for x in ("CAMERA","RECORD_AUDIO"): sh("pm","grant",P,"android.permission."+x)
sh("mkdir","-p","/sdcard/Download"); S.run(["adb","shell","echo hi > /sdcard/Download/ralk.txt"])
hub=lambda: bool(bar_())
open_(U+"One"); a=do("open",url=M+"File"); time.sleep(3); do("turn",a,"Pick a file")
for shelf in ("Yours","Needs you","Your AI"):
    switcher(); time.sleep(1); b(shelf); was=hub(); do("show",a); time.sleep(3)
    check(f"show from {shelf}: tab screen gone, tab in front",was and not hub() and where("File")=="yours" and any("File" in x for x in texts()),texts()[:3])
    switcher(); time.sleep(2); check("  goes back to Needs you when left",where("File")=="needs")
b("Yours"); tap("^Page One","content-desc"); time.sleep(2); do("show",a); time.sleep(3)
js(a,"hit=0;onpointerdown=()=>hit++;1"); opened=0
for k in range(6):
    tp(a,"mi" if k%2 else "fi"); o="Chooser" in top(); opened+=o; print("  try",k,"fi" if k%2==0 else "mi","other screen",o,"taps",js(a,"hit"),texts()[:3])
    if o: sh("input","keyevent","4"); time.sleep(2)
    else: tap("(?i)^allow this time$","text") if find("(?i)^allow this time$","text",1) else 0
check("file chooser 3 of 3, also after the microphone",opened==3,opened)
print(S.run(["adb","install","-r",os.environ["RUNNER_TEMP"]+"/in/picker.apk"],capture_output=True,text=True).stdout); 
# Android's own picker for media has a higher priority than an installed app may have, and then the chooser leaves ours out.
q=lambda: re.findall(r"^\s*(?:\S+ )?([\w.]+/[\w.$]+)\s*$",sh("cmd","package","query-activities","--brief","-a","android.intent.action.GET_CONTENT","-c","android.intent.category.OPENABLE","-t","'*/*'"),re.M); print("  pick files:",q())
for c in q():
    if not c.startswith("test.picker"): print("  ",sh("pm","disable","'"+c+"'").strip())
print("  left:",q()); tp(a,"fi"); picked=tap("^Test picker$","text"); shot("s-chooser"); time.sleep(4)
r=js(a,"(async()=>{var f=document.querySelector('#fi').files;return f.length+' '+(f[0]?f[0].name+' '+await f[0].text():'')})()")
check("picked: the page has the file, and can read it",picked and r=="1 ralk.txt picked by hand",(picked,r,js(a,"said"),top())); check("  still waiting, in front",do("whose",a)=="WAITING" and where("File")=="yours")
done()
