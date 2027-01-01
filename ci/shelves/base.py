"""drive.py <out dir> <log name>: uses the browser like a person would, through the accessibility tree"""
import subprocess as S,sys,time,re,json,os,urllib.request,xml.etree.ElementTree as E
D=sys.argv[1]; os.makedirs(D,exist_ok=True); P='com.monkopedia.ralkalest'; res=[]
def sh(*a): return S.run(['adb','shell',*a],capture_output=True,text=True).stdout
def shot(n): open(f'{D}/{n}.png','wb').write(S.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
def nodes():
    for _ in range(4):
        sh('uiautomator','dump','/data/local/tmp/u.xml'); t=sh('cat','/data/local/tmp/u.xml')
        try: return [dict(n.attrib) for n in E.fromstring(t).iter('node')]
        except E.ParseError: time.sleep(1)
    return []
def find(rx,key=None,tries=6):
    for _ in range(tries):
        for n in nodes():
            for k in ([key] if key else ['content-desc','text','resource-id']):
                if re.search(rx,n.get(k,'')): return n
        time.sleep(1)
def box(n): return list(map(int,re.findall(r'-?\d+',n['bounds'])))
def tap(rx,key=None,long=False):
    n=find(rx,key)
    if not n: return False
    x1,y1,x2,y2=box(n); c=[str((x1+x2)//2),str((y1+y2)//2)]
    sh('input','swipe',*c,*c,'900') if long else sh('input','tap',*c); time.sleep(2); return True
def pages(): return [p for p in json.load(urllib.request.urlopen('http://127.0.0.1:19582/json',timeout=10)) if p['type']=='page']
def titles(): return sorted(p['title'] or p['url'] for p in pages())
def open_(u): sh('am','start','-n',P+'/com.google.android.apps.chrome.Main','-a','android.intent.action.VIEW','-d',u,'--es','com.android.browser.application_id','t'+str(time.time())); time.sleep(4)
def cards(): return sorted({m.group(1) for n in nodes() for m in [re.match(r'(?:Selected )?(Page \w+)',n.get('content-desc','') or n.get('text',''))] if m})
def check(name,ok,info=''): res.append(ok); print(('ok   ' if ok else 'FAIL ')+name,info,flush=True)
def log(): return [l for l in S.run(['adb','logcat','-d'],capture_output=True,text=True).stdout.split('\n') if re.search(r'F DEBUG|FATAL|JNI DETECTED|UnsatisfiedLink|E AndroidRuntime|hashes do not|CRASH',l)]
def switcher(): return tap('tab_switcher_button|tab_switcher_mode_tab_switcher_button','resource-id')
