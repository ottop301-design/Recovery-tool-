import re, subprocess as sp, time, xml.etree.ElementTree as ET
def adb(*args):
 return sp.check_output(['adb',*map(str,args)],timeout=70).decode().strip()
def screen():
 adb('shell','uiautomator','dump','/sdcard/app.xml')
 return ET.fromstring(adb('exec-out','cat','/sdcard/app.xml'))
def find(word):
 for i in range(5):
  tree=screen()
  for node in tree.iter():
   if word.lower() in (node.get('text','')+node.get('content-desc','')).lower():
    x,y,a,b=map(int,re.findall('[0-9]+',node.get('bounds')))
    if b>y and a>x:return (x+a)//2,(y+b)//2
  adb('shell','input','swipe',450,1050,450,630,400)
  time.sleep(1)
 raise AssertionError(word)
pkg='de.recoverytool.app.stable'
def launch():
 adb('shell','am','start','-W','-n',pkg+'/de.recoverytool.app.MainActivity')
 time.sleep(3)
print(adb('install','before.apk'))
launch()
adb('shell','input','tap',*find('Profil erstellen'))
time.sleep(2)
find('Heute')
adb('shell','am','force-stop',pkg)
print(adb('install','-r','Recovery-Tool.apk'))
launch()
find('Heute')
assert 'Profil erstellen' not in ET.tostring(screen(),encoding='unicode')
print('ANDROID_UPDATE_OK')
adb('shell','pm','grant',pkg,'android.permission.POST_NOTIFICATIONS')
adb('shell','input','tap',*find('Einstellungen'))
time.sleep(1)
adb('shell','input','tap',*find('Timer testen'))
time.sleep(1)
adb('shell','input','keyevent','KEYCODE_HOME')
time.sleep(2)
def check_timer():
 data=adb('shell','dumpsys','notification','--noredact')
 assert 'Satzpause läuft' in data and re.search('android.showChronometer.*true',data), [l for l in data.splitlines() if 'Satzpause' in l or 'Chronometer' in l]
check_timer()
adb('shell','input','keyevent','KEYCODE_SLEEP')
time.sleep(2)
check_timer()
adb('shell','input','keyevent','KEYCODE_WAKEUP')
print('BACKGROUND_TIMER_OK')
adb('shell','wm','dismiss-keyguard')
adb('shell','am','start','-W','-n',pkg+'/de.recoverytool.app.MainActivity','-a','de.recoverytool.app.stable.REST')
find('Zum Training')
print('LARGE_TIMER_OK')
