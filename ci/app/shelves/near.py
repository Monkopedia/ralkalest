import os,sys; HERE=os.path.dirname(os.path.abspath(sys.argv[0])); exec(open(HERE+"/head.py").read())
# The control service on the shelves, as Rouse Context calls it
import shlex,threading
trail=[]
def call(tool,**a):
    """In the tab that the last call was in, or the one it led to, as an AI would that only needs one."""
    if "tab" not in a and (trail or tool!="open"): a={"tab":trail[-1] if trail else 0,**a}
    r=direct(tool,**a)
    while tool=="open" and trail and "there's no tab" in r: trail.pop(); a.pop("tab"); a={**a,**({"tab":trail[-1]} if trail else {})}; r=direct(tool,**a)
    m=re.match(r"Tab (\d+):",r); new=[int(x) for x in re.findall(r"opened a new tab, tab (\d+):",r)]
    if tool=="open" and m: new=[int(m[1])]
    for x in new:
        if x not in trail: trail.append(x)
    return r
def direct(tool,**a):
    o=sh(f"content call --uri content://{P}.harness --method {tool} --arg {shlex.quote(json.dumps(a))}"); m=re.search(r"(?:result|harnessError)=(.*?)(?:, (?:ms|isError|harnessError)=|\}\])",o,re.S); return ("ERROR " if "isError=true" in o or "harnessError" in o else "")+(m.group(1) if m else o).replace("\n"," | ")
def says(name,want,tool,**a): r=call(tool,**a); check(name,re.search(want,r) is not None,r[:170]); return r
def ref(t): m=re.search(re.escape('"'+t+'"')+r"[^\n|]*\[ref=(\d+)\]",call("read")); return int(m.group(1)) if m else 0
def theirs(n): return [re.match(r"\d+",i)[0] for i,u in lists().yours if u==n and do("whose",re.match(r"\d+",i)[0])=="PERSON"]
def rebuilt():
    """The window goes, as when it's swiped away, and the process stays. Then the person opens the browser again."""
    was=sh("pidof",P).strip(); do("close-window"); time.sleep(4); app(); time.sleep(4); return was==sh("pidof",P).strip()
GONE=r"^ERROR.*there's no tab \d+ on your shelves"
says("nothing open yet",GONE,"read"); open_(U+"Person")
says("opens",r"^Tab \d+: Page Mine","open",url=U+"Mine"); m=idof("Mine",lists().ai); check("on the AI's shelf, the person's tab stays in front",m and do("whose",m)=="AI" and where("Person")=="yours",lists().raw)
says("reads","Page Mine","read"); says("clicks","^Clicked","click",ref=ref("k")); check("  it arrived",js(m,"clicks.length")==1); says("picture, behind the person's tab",r"^image/jpeg \d{4,}","screenshot")
sh("input","keyevent","HOME"); time.sleep(3); says("picture, from the home screen",r"^image/jpeg \d{4,}","screenshot"); check("still at home",P not in re.findall(r"topResumedActivity=(.*)",sh("dumpsys","activity","activities"))[0])
sh("input","keyevent","KEYCODE_SLEEP"); time.sleep(4); says("picture, screen off",r"^image/jpeg \d{4,}","screenshot"); says("opens, screen off",r"^Tab \d+: Page Mine","open",url=U+"Mine"); sh("input","keyevent","KEYCODE_WAKEUP"); sh("wm","dismiss-keyguard"); app()
says("follows a link",r"It opened a new tab, tab \d+: Page popup","click",ref=ref("blank")); check("  on the AI's shelf",where("popup")=="ai",lists().raw); do("close",idof("popup",lists().ai)); time.sleep(2); says("gone when it closes",GONE,"read"); trail.pop(); says("  the one before goes on",r"Tab \d+: Page Mine","read")
# the person's tab at the same address
def same(how,again):
    open_(U+"Same"); t=theirs("Same"); js(t[-1],"mark='theirs';1")
    says(f"{how}: Claude at the same address",r"^Tab \d+: Page Same","open",url=U+"Same"); mine=do("mine"); ok=again(); c=json.loads(mine)[0]; check("  setup",len(t)==1 and ok and do("mine")==mine,(t,mine,do("mine"),ok))
    call("read"); js(str(c),"document.title='Page Claude';1"); says("  reads its own",r"^Tab \d+: Page Claude","read"); says("  opens in its own",r"^Tab \d+: Page Other","open",url=U+"Other"); check("  theirs is where it was",theirs("Same")==t,lists().raw)
    says("  back",r"^Tab \d+: Page Same","open",url=U+"Same"); do("close",c); time.sleep(2); ok=again()
    says("  Claude's is closed: read leaves theirs alone",GONE,"read"); says("  screenshot too",GONE,"screenshot"); says("  click too","^ERROR","click",ref=3); says("  a turn too","^ERROR","your_turn",message="x")
    says("  open makes a new one",r"^Tab \d+: Page Other","open",url=U+"Other"); check("  theirs is where it was",theirs("Same")==t and where("Other")=="ai",lists().raw)
    for i in json.loads(do("mine")): do("close",i)
    for i,u in lists().yours: u=="Same" and T(re.match(r"\d+",i)[0],"Page.close")
    time.sleep(2)
same("same window",lambda: True); same("window rebuilt",rebuilt); same("app killed",lambda: kill() or True); same("force-stopped",lambda: kill(True) or True)
# a turn
says("opens",r"^Tab \d+: Page Sign","open",url=U+"Sign"); w=idof("Sign",lists().ai); got={}
def ask(): got["r"]=call("your_turn",message="Please sign in")
def turn(): th=threading.Thread(target=ask); th.start(); time.sleep(4); return th
th=turn(); check("your turn: on Needs you",where("Sign")=="needs" and do("message",w)=="Please sign in",lists().raw); says("  no other tool works","^ERROR.*the person's turn in tab","read"); th.join(); check("  still theirs","is the person's now" in got["r"],got["r"][:90])
switcher(); b("Needs you"); tap("^Page Sign","content-desc"); time.sleep(4); shot("n-turn-dialog"); check("  coming to it shows the message",bool(find("Please sign in","text")),[n["text"] for n in nodes() if n["text"]][:8]); tap("^OK$","text"); time.sleep(1); shot("n-turn-bar"); check("  and the bar",bool(find("^Hand back$","text")))
bar_top=box(find("tab_switcher_button|tab_switcher_mode_tab_switcher_button","resource-id")); hb=box(find("^Hand back$","text")); check("  above the browser's own bar",hb[3]<=bar_top[1],(hb,bar_top))
tap("^Hand back$","text"); time.sleep(4); shot("n-handed-back"); check("  handed back: on Your AI",where("Sign")=="ai" and do("whose",w)=="AI",lists().raw); says("  Claude goes on",r"Tab \d+: Page Sign","read")
th=turn(); th.join(); kill(); says("app killed in their turn: still theirs","^ERROR.*the person's turn in tab","read"); check("  on Needs you, with the message",where("Sign")=="needs" and do("message",w)=="Please sign in",lists().raw)
do("show",w); time.sleep(5); check("  the message comes up again",bool(find("Please sign in","text"))); tap("^OK$","text"); time.sleep(1); tap("^Hand back$","text"); time.sleep(4); says("  and after that Claude goes on",r"Tab \d+: Page Sign","read")
th=turn(); th.join(); do("close",w); time.sleep(3); says("they close it in their turn: it's over",GONE,"read")
# a tab the person gives it
open_(U+"Gift"); g=theirs("Gift")[0]; says("before that it can't read it",GONE,"read"); do("assistant",url="Claude"); time.sleep(2); tap("^Move it","text"); time.sleep(2); check("moved",do("whose",g)=="AI"); trail.append(int((re.findall(r"Tab (\d+):[^|]*\|[^|]*Page Gift",direct("tabs")) or [0])[0])); says("Claude reads it",r"Tab \d+: Page Gift","read"); check("  which is in front, and its clicks are real",call("click",ref=ref("k")).startswith("Clicked") and js(g,"clicks.join()")=="true",js(g,"clicks.join()"))
switcher(); time.sleep(2); b("Your AI"); call("read"); tap("^Close .*Gift|^Close Page Gift","content-desc") or tap("^Close","content-desc"); time.sleep(2); shot("n-close-question"); check("closing it while Claude works there asks",bool(find("Close this tab","text",2)),[n["text"] for n in nodes() if n["text"]][:8])
done()
