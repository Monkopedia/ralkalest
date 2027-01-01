import os,sys; HERE=os.path.dirname(os.path.abspath(sys.argv[0])); exec(open(HERE+"/head.py").read())
# what Jason decided on January 1, 2027
def number():
    for x in nodes():
        m=re.search(r"(\d+) (?:open|tab)|(?:open|See) (\d+)",x["content-desc"])
        if re.search("tab_switcher|switcher_button|toolbar",x["resource-id"]) and m: return int(m[1] or m[2])
    t=[x["content-desc"] for x in nodes() if re.search(r"open tab|tabs",x["content-desc"])]; print("   ?",t); m=re.search(r"\d+"," ".join(t)); return m and int(m[0])
texts=lambda:[n["text"] for n in nodes() if n["text"]]
sh("settings","put","secure","accessibility_interactive_ui_timeout_ms","25000"); sh("settings","put","secure","accessibility_non_interactive_ui_timeout_ms","25000")
for n in ("One","Two"): open_(U+n)
base=len(lists().yours); a=do("open",url=U+"Alpha"); d=do("open",url=U+"Beta"); e=do("open",url=U+"Gamma"); w=do("open",url=U+"Wait"); time.sleep(2); do("turn",w,"Sign in")
check("number: a person's tab counts Yours",number()==base,(number(),base))
do("show",a); time.sleep(3); check("number: an AI tab counts Your AI",number()==3,number()); shot("n-ai")
do("show",w); time.sleep(3); check("number: a waiting tab counts Needs you",number()==1,number())
do("open",url=U+"Delta"); time.sleep(2); do("show",a); time.sleep(3); check("number follows a new AI tab",number()==4,number())
do("turn",d,"Look"); time.sleep(1); check("number follows a hand-over",number()==3,number()); do("end",d)
# the assistant button
switcher(); b("Yours"); tap("^New tab, tab|^New tab, Tab|^New tab$","content-desc"); time.sleep(2); print("on",[i for i in lists().yours if not i[0].endswith("h")]); check("assistant on an empty new tab: no question",do("assistant",url="Claude")=="false" and events()[-1]=="app")
switcher(); b("Yours"); tap("^Page One","content-desc"); time.sleep(2); check("number back to Yours",number()==base+1,number()); check("assistant on a page still asks",do("assistant",url="Claude")=="true"); time.sleep(1); shot("n-move"); sh("input","keyevent","4"); time.sleep(1)
# closing with undo
switcher(); b("Your AI"); before=names(lists().ai); tap("^Close Page Beta","content-desc"); time.sleep(1); shot("u-bar"); check("closing a card offers undo","Undo" in texts(),texts()); check("  meanwhile it isn't the AI's to use",do("whose",d)=="null" and d not in do("mine"))
tap("^Undo$","text"); time.sleep(2); check("  undo brings it back",names(lists().ai)==before and do("whose",d)=="AI",lists().raw); check("  and the page with it",js(d,"document.title")=="Page Beta",js(d,"document.title"))
c=find("^Page Beta","content-desc"); x=box(c); sh("input","swipe",str((x[0]+x[2])//2),str((x[1]+x[3])//2),str(x[0]-600 if x[0]>300 else x[2]+600),str((x[1]+x[3])//2),"200"); time.sleep(1.5); check("swiping a card away offers undo","Undo" in texts() and "Beta" not in names(lists().ai),texts()); time.sleep(28); check("  closed for good after a while",do("whose",d)=="null" and "closed "+d in events())
b("Needs you"); tap("^Close Page Wait","content-desc"); time.sleep(1); check("undo on Needs you too","Undo" in texts()); tap("^Undo$","text"); time.sleep(2); check("  still waiting, with its message",do("whose",w)=="WAITING" and do("message",w)=="Sign in")
tap("^Close Page Wait","content-desc"); time.sleep(.5); do("die",wait=1); time.sleep(3); app(); time.sleep(4); check("killed before undo ran out: back as it was, nothing lost",do("message",w)=="Sign in" and where("Wait")=="needs" and where("Alpha")=="ai" and where("Gamma")=="ai",lists().raw)
# one the AI is working in
clear(); switcher(); b("Your AI"); do("wake",a); do("works",a); tap("^Close Page Alpha","content-desc"); time.sleep(1); shot("c-ask"); check("closing a tab it works in asks","Close this tab?" in texts() and where("Alpha")=="ai",texts())
tap("^Keep it open$","text"); time.sleep(1); check("  keep: still there, card too",do("whose",a)=="AI" and "Alpha" in cards_(),cards_())
tap("^Close Page Alpha","content-desc"); time.sleep(1); sh("input","keyevent","4"); time.sleep(1); check("  Back: still there",do("whose",a)=="AI" and "Alpha" in cards_(),(cards_(),texts()))
c=find("^Page Alpha","content-desc"); x=box(c); sh("input","swipe",str((x[0]+x[2])//2),str((x[1]+x[3])//2),str(x[0]-600 if x[0]>300 else x[2]+600),str((x[1]+x[3])//2),"200"); time.sleep(1.5); check("  swiping asks too","Close this tab?" in texts(),texts()); tap("^Keep it open$","text"); time.sleep(1.5); shot("c-swiped"); check("    and the card comes back","Alpha" in cards_(),cards_())
tap("^Close Page Alpha","content-desc"); time.sleep(1); tap("^Close it$","text"); time.sleep(1); check("  close: closes, with undo","Undo" in texts() and where("Alpha")=="",texts()); tap("^Undo$","text"); time.sleep(2); check("  undone: the AI's again",do("whose",a)=="AI")
do("show",a); time.sleep(2); do("works",a); sh("input","keyevent","4"); time.sleep(2); check("Back on a page doesn't ask","Close this tab?" not in texts(),texts()); app(); do("rested",a); switcher(); b("Your AI"); tap("^Close Page Alpha","content-desc"); time.sleep(1); check("not working any more: no question","Close this tab?" not in texts()); time.sleep(28)
# empty shelves and Incognito's way in, on every shelf
for i,_ in lists().ai: do("close",re.match(r"\d+",i)[0])
time.sleep(1); check("empty Your AI","You’ll find your AI’s tabs here" in texts(),texts()); shot("e-ai")
for n in ("Yours","Needs you","Your AI"):
    b(n); tap("Manage open tabs","content-desc"); time.sleep(1); t=texts(); shot("m-"+n.replace(" ","")); print(n,t); tap("^New Incognito tab$","text"); time.sleep(4); k=len(lists().inc); switcher(); time.sleep(2); check(f"from {n}'s menu: Incognito opens and its shelf comes up, last",k==1 and list(bar_())[-1:]==["Incognito"],(k,bar_())); b("Incognito"); tap("^Close .*tab$","content-desc"); time.sleep(3); check("  closed: shelf gone","Incognito" not in bar_(),bar_())
b("Yours"); tap("^Page One","content-desc"); time.sleep(2); tap("menu_button|Customize|More options"); check("from the browser's menu","New Incognito tab" in texts(),texts()[:8]); sh("input","keyevent","4"); time.sleep(1)
switcher(); b("Yours"); tap("Manage open tabs","content-desc"); tap("Close all tabs","text"); time.sleep(1); tap("^Close all tabs and groups$","text"); time.sleep(4); shot("e-yours"); check("empty Yours has Chromium's words","You’ll find your tabs here" in texts(),texts())
sh("settings","delete","secure","accessibility_interactive_ui_timeout_ms"); sh("settings","delete","secure","accessibility_non_interactive_ui_timeout_ms")
done()
