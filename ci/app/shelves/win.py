import os,sys; HERE=os.path.dirname(os.path.abspath(sys.argv[0])); exec(open(HERE+"/head.py").read())
# the window's own ways of handling tabs must leave the AI's alone
for n in ("One","Two","Three"): open_(U+n)
a=do("open",url=U+"Alpha"); w=do("open",url=U+"Wait"); time.sleep(2); do("turn",w,"Sign in"); ai0=state()[:2]
n=find("tab_switcher_button|tab_switcher_mode","resource-id"); t=[x for x in nodes() if re.search(r"open tabs|tabs open|\d+ tabs",x["content-desc"])]; print("tabs button says",[x["content-desc"] for x in t]); shot("w-button"); check("number on the button: the window's 4",any(re.search(r"\b4\b",x["content-desc"]) for x in t))
# swiping along the address bar
bar=find("url_bar|toolbar$","resource-id"); y=(box(bar)[1]+box(bar)[3])//2; seen=[]
for d in range(8):
    x=("200","900") if d<4 else ("900","200"); sh("input","swipe",x[0],str(y),x[1],str(y),"250"); time.sleep(1.5); seen+=[i[1] for i in lists().yours if not i[0].endswith("h")]
check("swiping only reaches the person's",set(seen)<={"One","Two","Three","chrome-native://newtab/"} and len(set(seen))>=3,seen); check("  the AI's lists as before",state()[:2]==ai0)
# closing the tab in front: the next one is the person's
do("show",a); time.sleep(2); do("close",a); time.sleep(2); l=lists(); check("closing an AI tab in front: a person's tab is next","Alpha" not in str(l.raw) and "closed "+a in events(),l.raw)
sa=state(); kill(); check("closed stays closed after a kill","Alpha" not in str(state()),state()); do("wake",w)
a=do("open",url=U+"Alpha"); time.sleep(3); ai0=state()[:2]
# a pop-up in the AI's tab during the person's turn, and back
do("show",w); time.sleep(2); tp(w,"b"); l=lists(); print(l.raw); p=idof("popup",l.yours); check("link the person opens in their turn is theirs, the waiting tab stays behind it",do("whose",p)=="PERSON" and where("Wait")=="yours"); check("only follow() makes it the AI's, and not in the person's turn",do("follow",p,w)=="false"); clear(); sh("input","keyevent","4"); time.sleep(3); print(lists().raw); check("Back closes it and leads to the waiting tab",[i[1] for i in lists().yours if not i[0].endswith("h")]==["Wait"])
switcher(); time.sleep(2); check("then home",where("Wait")=="needs")
# a card's close button on each of the AI's shelves
b("Your AI"); tap("^Close Page Alpha","content-desc"); time.sleep(6); shot("w-ai-empty"); print([n["text"] for n in nodes() if n["text"]][:12]); check("closing a card on Your AI",where("Alpha")=="" and do("whose",a)=="null")
do("open",url=U+"Alpha"); time.sleep(2); check("empty shelf fills again",cards_()==["Alpha"],cards_()); tap("Manage open tabs","content-desc"); time.sleep(1); m=[n["text"] for n in nodes() if n["text"]]; print(m); check("the AI shelf's menu has New Incognito tab and nothing about the person's list",any("New Incognito tab"==x for x in m) and not any(re.search("Close|Select|group",x) for x in m),m); sh("input","keyevent","4"); time.sleep(1); ai0=state()[:2]
b("Yours"); tap("Manage open tabs","content-desc"); print([n["text"] for n in nodes() if n["text"]][:15]); tap("Close all tabs","text"); time.sleep(1); print([(n["text"],n["class"]) for n in nodes() if n["text"]]); tap("^Close all tabs and groups$","text"); time.sleep(4); shot("w-closed"); check("Close all: only the person's",state()[2]==() and state()[:2]==ai0,lists().raw)
shot("w-yours-empty"); print(bar_(),chosen())
# the window goes: closed from inside, with a tab of the AI's in front
do("show",w); time.sleep(2); do("close-window"); time.sleep(4); check("window closed during the turn: in Needs you",where("Wait")=="needs",lists().raw); app(); time.sleep(3); check("new window",where("Wait")=="needs" and where("Alpha")=="ai",lists().raw)
# screen turned
do("show",w); time.sleep(2); sh("settings","put","system","accelerometer_rotation","0"); sh("settings","put","system","user_rotation","1"); time.sleep(4); check("turned on its side: stays",where("Wait")=="yours" and do("whose",w)=="WAITING"); switcher(); time.sleep(2); b("Needs you"); shot("w-side"); check("  shelf works on its side","Wait" in cards_(),cards_()); sh("settings","put","system","user_rotation","0"); time.sleep(3); shot("w-upright")
# archiving
for n in ("Dup","Dup"): do("open",url=U+n); open_(U+n)
do("archive"); time.sleep(3); ai0=state()[:2]; kill(); time.sleep(8); kill(); time.sleep(5); l=lists(); print(l.raw); check("archiving takes the person's duplicate only",state()[:2]==ai0 and names(l.yours).count("Dup")<2,state())
done()
