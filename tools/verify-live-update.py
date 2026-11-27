import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

serial, directory = sys.argv[1:3]
installed_only = sys.argv[3:] == ['--installed']
assert re.fullmatch('emulator-[0-9]+', serial)
out = Path(directory); out.mkdir(parents=True, exist_ok=True)
base = ['adb', '-s', serial]

def command(*args):
    return subprocess.check_output([*base, *args], timeout=45).decode().strip()

assert command('emu', 'avd', 'name').splitlines()[0] == 'TTTBEInstaller35'
package = 'ph.tttbe.practice'
activity = package + '/ph.tttbe.app.MainActivity'
def shell(*args): return command('shell', *args)
def capture(name): (out / (name+'.png')).write_bytes(subprocess.check_output([*base, 'exec-out', 'screencap', '-p'], timeout=10))
def labels():
    shell('uiautomator','dump','/sdcard/tttbe-edition-check.xml')
    root=ET.fromstring(command('exec-out','cat','/sdcard/tttbe-edition-check.xml'))
    return [(node.get('text','') or node.get('content-desc',''),node.get('bounds',''),node.get('enabled')=='true') for node in root.iter('node')]
def find(label, tap=False, scroll=False, attempts=15):
    for attempt in range(attempts):
        items=labels()
        for text,bounds,enabled in items:
            if text.casefold()==label.casefold() and (enabled or not tap):
                if tap:
                    left,top,right,bottom=map(int,re.findall(r'\d+',bounds));shell('input','tap',str((left+right)//2),str((top+bottom)//2));time.sleep(.45)
                return
        if scroll and attempt>=1:shell('input','swipe','380','1260','380','540','300')
        time.sleep(.3)
    raise AssertionError(f'Missing {label!r}; last labels: {[text for text,_,_ in items if text][:28]}')
def appversion():return re.search(r'versionCode=(\d+)',shell('dumpsys','package',package)).group(1)
def open_updates():
    shell('am','start','-W','-n',activity);find('Settings',True);find('Updates',True,True);find('Check now')

def check_installed():
    assert appversion()=='3'
    if 'com.android.packageinstaller' in shell('dumpsys','activity','top').split('ACTIVITY ')[-1].splitlines()[0]:
        find('Done',True)
    shell('am','force-stop',package);open_updates();find('Check now',True);find('You’re up to date.');capture('up-to-date');print('PASS installed public release reports up to date',flush=True)

if installed_only:
    check_installed();sys.exit()

assert appversion()=='2'; shell('wm','dismiss-keyguard');open_updates()
find('Check now',True);find('Update to 0.3.0');capture('detected');print('PASS public stable release detected by installed lower-version app',flush=True)
find('Update to 0.3.0',True);find('Allow from this source',attempts=32);capture('install-access');shell('input','keyevent','BACK');find('Install verified update');assert appversion()=='2';print('PASS denying install access leaves lower edition intact',flush=True)
find('Install verified update',True);find('Allow from this source',True);shell('input','keyevent','BACK');find('Install verified update',True)
find('Update');find('Cancel',True);assert appversion()=='2';print('PASS system installer cancellation leaves old edition intact',flush=True)
find('Install verified update',True);find('Update');capture('installer-confirmation');find('Update',True)
for attempt in range(40):
    if appversion()=='3':break
    time.sleep(.5)
assert appversion()=='3';print('PASS user-confirmed Android installer upgrades to versionCode 3',flush=True)
find('App installed.');find('Done',True);check_installed()
