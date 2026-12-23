import re, subprocess as sp, time, xml.etree.ElementTree as ET
def adb(*args):
 return sp.check_output(['adb',*map(str,args)],timeout=70).decode().strip()
def screen():
 for attempt in range(5):
  adb('shell','rm','-f','/sdcard/app.xml')
  try:
   adb('shell','uiautomator','dump','/sdcard/app.xml')
   return ET.fromstring(adb('exec-out','cat','/sdcard/app.xml'))
  except (ET.ParseError,sp.CalledProcessError):
   time.sleep(2)
 raise AssertionError('No valid UI dump')
def find(word):
 for i in range(10):
  tree=screen()
  for node in tree.iter():
   if word.lower() in (node.get('text','')+node.get('content-desc','')).lower():
    x,y,a,b=map(int,re.findall('[0-9]+',node.get('bounds')))
    if word in ('Spotify verbinden','Timer testen','Alternativ über Spotify-App','Client ID') and (y+b)//2>1800:
     break
    if b>y and a>x:return (x+a)//2,(y+b)//2
  start,end=(630,1350) if word in ('Einstellungen','Moin') else (1050,630)
  adb('shell','input','swipe',450,start,450,end,400)
  time.sleep(1)
 print([(n.get('bounds'),n.get('text','')[:50],n.get('content-desc','')[:50]) for n in tree.iter()])
 raise AssertionError(word)
pkg='de.recoverytool.app.stable'
def launch():
 adb('shell','am','start','-W','-n',pkg+'/de.recoverytool.app.MainActivity')
 time.sleep(6)
print(adb('install','before.apk'))
launch()
adb('shell','input','tap',*find('Profil erstellen'))
time.sleep(2)
if 'Profil erstellen' in ET.tostring(screen(),encoding='unicode'):
 adb('shell','input','swipe',830,1470,830,670,400)
 time.sleep(1)
 adb('shell','input','tap',*find('Profil erstellen'))
 time.sleep(2)
find('Moin')
assert 'Profil erstellen' not in ET.tostring(screen(),encoding='unicode')
print('PROFILE_CREATED_OK')
adb('shell','am','force-stop',pkg)
print(adb('install','-r','Recovery-Tool.apk'))
launch()
find('Moin')
assert 'Profil erstellen' not in ET.tostring(screen(),encoding='unicode')
print('ANDROID_UPDATE_OK')
adb('shell','pm','grant',pkg,'android.permission.POST_NOTIFICATIONS')
time.sleep(2)
adb('shell','input','swipe',450,650,450,1500,400)
time.sleep(1)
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
adb('shell','input','keyevent','KEYCODE_BACK')
time.sleep(1)
adb('shell','input','tap',*find('Spotify verbinden'))
time.sleep(1)
adb('shell','input','tap',*find('Client ID'))
time.sleep(1)
adb('shell','input','text','a'*32)
time.sleep(1)
if 'mInputShown=true' in adb('shell','dumpsys','input_method'):
 adb('shell','input','keyevent','KEYCODE_BACK')
time.sleep(1)
def submit():
 for node in screen().iter():
  if node.get('text','').lower()=='verbinden' or node.get('content-desc','').lower()=='verbinden':
   x,y,a,b=map(int,re.findall('[0-9]+',node.get('bounds')))
   adb('shell','input','tap',(x+a)//2,(y+b)//2)
   return
 raise AssertionError('No Spotify submit')
adb('shell','input','tap',*find('Alternativ über Spotify-App'))
time.sleep(2)
find('Spotify-App nicht gefunden')
print('SPOTIFY_FEEDBACK_OK')

resolved=adb('shell','cmd','package','resolve-activity','--brief','-a','android.intent.action.VIEW','-d','recoverytool://spotify/callback',pkg)
assert 'MainActivity' in resolved, resolved
print('SPOTIFY_CALLBACK_OK')
