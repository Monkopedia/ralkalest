import os,sys; HERE=os.path.dirname(os.path.abspath(sys.argv[0])); exec(open(HERE+"/head.py").read())
# The light on the metal, moved as the phone's tilt would move it, on every shelf. This Android has no sensor, so not the sensor.
import io; from PIL import Image, ImageChops, ImageStat
def pic(n=None):
    raw=S.run(["adb","exec-out","screencap","-p"],capture_output=True).stdout
    if n: open(f"{D}/{n}.png","wb").write(raw)
    return Image.open(io.BytesIO(raw)).convert("RGB")
def differ(a,b,at): return sum(ImageStat.Stat(ImageChops.difference(a.crop(at),b.crop(at))).mean)/3
open_(U+"One"); a=do("open",url=U+"Alpha"); w=do("open",url=U+"Wait"); time.sleep(3)
for i in (a,w): do("show",i); time.sleep(3); switcher(); time.sleep(2)
do("turn",w,"Sign in")
switcher() if not bar_() else None; time.sleep(3)
for shelf,page in (("Yours","One"),("Needs you","Wait"),("Your AI","Alpha")):
    do("light",url="0"); b(shelf); time.sleep(2); c=find(f"^(Selected.*)?Page {page}, Tab","content-desc"); card=box(c); head=(card[0],card[1],card[2],card[1]+110); foot=min(box(n)[1] for n in nodes() if re.match("Yours, ",n["content-desc"])); W,H=pic().size; bar=(0,foot,W,foot+200); still=pic(f"t-{shelf}-rest")
    check(f"{shelf}: still as long as the light is",differ(still,pic(),head)<.2,f"{differ(still,pic(),head):.2f}")
    for way in ("-0.5","0.5"): do("light",url=way); time.sleep(1); now=pic(f"t-{shelf}-{way}"); check(f"{shelf}: and on the bar below ({way})",differ(still,now,bar)>1,f"{differ(still,now,bar):.2f} of 255"); check(f"{shelf}: the light moves on the card ({way})",differ(still,now,head)>2,f"card {differ(still,now,head):.2f}, bar below {differ(still,now,bar):.2f} of 255")
    do("light",url="0"); time.sleep(1); end=pic(); check("  and back, both",differ(still,end,head)<.2 and differ(still,end,bar)<.2)
# The bar there is another one, which is always dark.
do("light",url="0"); b("Yours"); time.sleep(1); tap("Manage open tabs","content-desc"); tap("^New Incognito tab$","text"); time.sleep(4); switcher(); time.sleep(3); b("Incognito"); time.sleep(2); still=pic("t-Incognito-rest")
do("light",url="0.5"); time.sleep(1); now=pic("t-Incognito-0.5"); check("Incognito: on the bar below",bool(re.search("Incognito",str(chosen()))) and differ(still,now,bar)>.5,(chosen(),f"{differ(still,now,bar):.2f} of 255")); do("light",url="0")
done()
