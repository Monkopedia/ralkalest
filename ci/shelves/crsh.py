import os,sys; HERE=os.path.dirname(os.path.abspath(sys.argv[0])); exec(open(HERE+"/head.py").read())
# The crash check has to be able to fail: a page's process, then the browser itself, crash on purpose
check("nothing yet",not crashes())
for url,what in (("chrome://crash","a page's process"),(None,"the browser")):
    S.run(["adb","logcat","-b","all","-c"]); open_(U+"One"); i=idof("One",lists().yours)
    if not url: print("  ",sh("kill","-6",sh("pidof",P).strip()))
    try: url and T(i,"Page.navigate",5,url=url)
    except Exception as e: print("  ",repr(e)[:90])
    time.sleep(8); c=crashes(); print("  ",[x[:160].replace("\n"," | ") for x in c]); check(f"notices a crash of {what}",bool(c)); app()
print(sum(map(bool,res)),"of",len(res),"ok; crashes: []")
