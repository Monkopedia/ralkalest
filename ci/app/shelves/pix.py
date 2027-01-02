import os,sys; HERE=os.path.dirname(os.path.abspath(sys.argv[0])); exec(open(HERE+"/head.py").read())
# Every shelf with websites in it, light and dark
import shlex
V="http://127.0.0.1:8000/%s.html"
def begins(mode):
    sh("cmd","uimode","night","yes" if mode=="dark" else "no"); S.run(["bash",HERE+"/start.sh","same"],capture_output=True)
for x in ("window_animation_scale","transition_animation_scale","animator_duration_scale"): sh("settings","put","global",x,"0")
sh("settings","put","secure","accessibility_interactive_ui_timeout_ms","60000")
for mode in ("light","dark"):
    if mode=="dark": check("light: no crash",not (c:=crashes()),c)
    begins(mode); s=lambda n: (time.sleep(2),shot(f"{n}-{mode}"))
    switcher(); b("Needs you"); s("10-needs-you-empty"); b("Your AI"); s("11-your-ai-empty"); b("Yours"); tap("^New tab","content-desc")
    for p in ("trains","soup","news","weather"): open_(V%p)
    w=do("open",url=V%"hotel"); a=[do("open",url=V%p) for p in ("weather","trains","pink")]; time.sleep(4)
    for i in (*a,w): do("show",i); time.sleep(4); switcher(); time.sleep(2)
    do("turn",w,"Please sign in"); b("Yours"); s("1-yours"); b("Needs you"); s("2-needs-you"); b("Your AI"); s("3-your-ai")
    tap("menu_button|More options|Customize"); s("4-menu-on-your-ai"); sh("input","keyevent","4"); time.sleep(1)
    do("works",a[0]); tap("^Close .*Weather","content-desc"); s("5-close-question"); sh("input","keyevent","4"); time.sleep(2); do("rested",a[0])
    tap("^Close .*Train","content-desc"); s("6-undo"); time.sleep(4)
    b("Yours"); tap("^Local news","content-desc"); time.sleep(3); do("assistant",url="Claude"); s("7-move-question"); sh("input","keyevent","4"); time.sleep(1)
    tap("menu_button|Customize|More options"); tap("New Incognito tab","text"); time.sleep(3); open_(V%"soup"); switcher(); time.sleep(2); b("Incognito"); s("8-incognito"); print(mode,bar_(),chosen()); b("Yours"); s("9-yours-with-incognito")
done()
