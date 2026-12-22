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
