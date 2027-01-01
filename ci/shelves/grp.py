import os,sys; HERE=os.path.dirname(os.path.abspath(sys.argv[0])); exec(open(HERE+"/head.py").read())
# tab groups
def groups(): return do("list")
for n in ("One","Two"): open_(U+n)
i={n:do("open",url=U+n) for n in ("Alpha","Beta")}; time.sleep(3); a,c=i["Alpha"],i["Beta"]
def group_cards(x,y):
    n1=find(f"^Page {x}, Tab|Page {x}","content-desc"); n2=find(f"^Page {y}, Tab|Page {y}","content-desc"); p=lambda n:[str((box(n)[0]+box(n)[2])//2),str((box(n)[1]+box(n)[3])//2+120)]
    sh("input","draganddrop",*p(n1),*p(n2),"2500"); time.sleep(3)
switcher(); b("Your AI"); group_cards("Alpha","Beta"); shot("g-ai"); d=[n["content-desc"] for n in nodes() if n["content-desc"]]; print(d); t=[n["text"] for n in nodes() if n["text"]]; print(t)
if tap("^(Done|Save)$","text"): time.sleep(1)
shot("g-ai2"); grouped=[x for x in [n["content-desc"] for n in nodes()] if re.search("(?i)group",x)]; print("grouped:",grouped)
tap("^Expand tab group","content-desc"); time.sleep(2); shot("g-ai3"); print([n["content-desc"] for n in nodes() if n["content-desc"]])
tap("^Page Alpha","content-desc"); time.sleep(3); shot("g-open"); print(lists().raw); check("tap inside a group on Your AI opens it in the window",where("Alpha")=="yours" and do("whose",a)=="AI")
switcher(); time.sleep(3); check("and it goes home",where("Alpha")=="ai" and state()[2].count("Alpha")==0,lists().raw); b("Your AI"); shot("g-home"); print([n["content-desc"] for n in nodes() if n["content-desc"]])
# the person's group, and one of its tabs moved to the AI
b("Yours"); group_cards("One","Two"); tap("^(Done|Save)$","text"); time.sleep(2); shot("g-yours"); print([n["content-desc"] for n in nodes() if n["content-desc"]])
one=idof("One",lists().yours); do("move",one); time.sleep(2); print(lists().raw); shot("g-yours2"); b("Your AI"); shot("g-ai4"); print([n["content-desc"] for n in nodes() if n["content-desc"]]); check("a tab from the person's group, moved",where("One")=="ai" and where("Two")=="yours",lists().raw)
time.sleep(4); kill(); time.sleep(4); print(lists().raw); check("and after a kill",where("One")=="ai" and where("Two")=="yours" and sum(state(),()).count("One")==1)
switcher(); b("Your AI"); shot("g-after")
done()
