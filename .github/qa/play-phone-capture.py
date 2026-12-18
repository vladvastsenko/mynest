import re, subprocess as s, sys, time
from pathlib import Path
from xml.etree import ElementTree as E

pkg=sys.argv[1]
folder=Path('capture')
folder.mkdir(exist_ok=True)
def adb(*a,data=None):
    return s.run(['adb',*a],input=data,stdout=s.PIPE,check=True,timeout=45).stdout
def shell(*a):return adb('shell',*a)
def pref(name, body):
    adb('exec-in','run-as',pkg,'sh','-c',f"'mkdir -p shared_prefs && cat > shared_prefs/{name}.xml'",data=('<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map>'+body+'</map>').encode())
def start():
    shell('am','force-stop',pkg)
    shell('monkey','-p',pkg,'-c','android.intent.category.LAUNCHER','1')
    time.sleep(7)
def nodes():
    try:
        shell('uiautomator','dump','/sdcard/capture.xml')
        return list(E.fromstring(shell('cat','/sdcard/capture.xml')).iter('node'))
    except Exception as e:
        print('dump error',e)
        return []
def label(n):return n.get('text') or n.get('content-desc') or ''
def spot(pattern):
    allnodes=nodes()
    for n in allnodes:
        if re.search(pattern,label(n),re.I):
            p=list(map(int,re.findall(r'\d+',n.get('bounds',''))))
            if len(p)==4 and p[0]<p[2] and p[1]<p[3]:
                return (p[0]+p[2])//2,(p[1]+p[3])//2
    print('Not found',pattern,'visible:',[label(n) for n in allnodes if label(n)])
def tap(pattern):
    p=spot(pattern)
    if p:
        shell('input','tap',*map(str,p));time.sleep(1.0)
    return bool(p)
def back():
    shell('input','keyevent','4');time.sleep(1)
def swipe():
    shell('input','swipe','540','1550','540','700','450');time.sleep(.6)
def capture(name):
    allnodes=nodes()
    (folder/(name+'.png')).write_bytes(adb('exec-out','screencap','-p'))
    print(name,[label(n) for n in allnodes if label(n)])
def visit(pattern,name):
    if tap(pattern):
        capture(name)
        return True
    return False

start()
if tap('^Continue$|^Get started$|^Start$'):
    time.sleep(4)
if tap('^Try Premium free for 7 days$'):
    time.sleep(3)
shell('input','swipe','540','1300','540','965','450');time.sleep(1)
capture('01-calendar')
swipe();capture('02-home-modules');swipe();capture('03-more-home-modules')
for pattern,name in [('^Assets$|^My items$','04-belongings'),('^Shopping$|^Shopping list$','05-shopping'),('^Documents$','06-documents'),('^Expenses$','07-expenses')]:
    start()
    for attempt in range(5):
        if visit(pattern,name):
            break
        swipe()
