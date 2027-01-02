import os,sys; HERE=os.path.dirname(os.path.abspath(sys.argv[0])); exec(open(HERE+"/head.py").read())
# one tab in every state, then ended in every way
open_(U+"One"); w=do("open",url=U+"Work"); n=do("open",url=U+"Wait"); l=do("open",url=U+"Look"); time.sleep(3); do("turn",n,"Please sign in"); time.sleep(8)
kill(); base=state(); print(base) # without the empty New Tab page, which Chromium never restores
for stop in (True,False):
    k="force-stop" if stop else "killed"
    kill(stop); s=state(); check(k+" with one waiting: all where they were",s==base,s); check("  still waiting, with its message",do("whose",n)=="WAITING" and do("message",n)=="Please sign in"); check("  the person's is the person's",do("whose",idof("One",lists().yours))=="PERSON")
    do("show",n); time.sleep(2); check("  shown in the window",where("Wait")=="yours"); time.sleep(6); kill(stop); s=state(); print("  ",lists().raw); check(k+" during the person's turn, looking at it: still the AI's, waiting",do("whose",n)=="WAITING" and sum(s,()).count("Wait")==1,s)
    switcher(); time.sleep(2); check("  goes to Needs you when left",where("Wait")=="needs",where("Wait")); b("Yours"); tap("^Page One","content-desc"); time.sleep(5)
    do("show",l); time.sleep(1); kill(stop); s=state(); check(k+" 1 s after a working tab came into the window: once, and the AI's",sum(s,()).count("Look")==1 and do("whose",idof("Look",lists().yours+lists().ai))=="AI",s)
    switcher(); time.sleep(1); b("Yours"); tap("^Page One","content-desc"); time.sleep(1); kill(stop); s=state(); check(k+" 1 s after it went home: once, on Your AI",s==base,s)
    do("show",n); time.sleep(2); do("back",n); time.sleep(1); kill(stop); s=state(); check(k+" right after hand-back: on Your AI, once",where("Wait")=="ai" and do("whose",n)=="AI",s)
    do("turn",n,"Please sign in"); time.sleep(1); kill(stop); s=state(); check(k+" right after the turn began: in Needs you, once",s==base,s)
    o=idof("One",lists().yours); do("show",l); time.sleep(6); kill(stop); b0=None
    switcher(); b("Yours"); tap("^Page One","content-desc"); time.sleep(4)
# moved tab
open_(U+"Mine"); m=idof("Mine",lists().yours); do("move",m); time.sleep(1); kill(); check("killed right after moving a tab to the AI: the AI's",do("whose",m)=="AI" and sum(state(),()).count("Mine")==1,state()); switcher(); time.sleep(2); check("  and goes home when left",where("Mine")=="ai",where("Mine"))
kill(); check("killed on the tab screen",sum(state(),()).count("Mine")==1 and where("Mine")=="ai",state())
done()
