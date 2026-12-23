"""Only use a disposable API 36 emulator on the fixed emulator transport."""
import base64, os, re, shlex, subprocess as sp, time
from pathlib import Path
root=Path(__file__).resolve().parent.parent
def run(args,data=None):
    return sp.run(args,input=data,check=True,capture_output=True,timeout=20).stdout.decode('utf8','replace').strip()
def shell(cmd,data=None):
    return run([os.environ['TEST_ADB'],'-s','emulator-5576','shell','-T',cmd],data)
def check():
    if shell('getprop ro.kernel.qemu')!='1' or shell('getprop ro.build.version.sdk')!='36':raise RuntimeError('missing emulator')
check()
d=lambda s:base64.b64decode(s).decode()
out=run(['java.exe','-cp',str(root/'testBuild'),'io.github.iloveyui.wifipin.EmulatorArgs'])
for li in out.splitlines():
    kind,ssid,pin,stdin,*args=li.split()
    name=d(ssid)
    assert name.startswith('样机 WiFi, ')
    check()
    answer=shell(shlex.join(list(map(d,args))),base64.b64decode(stdin)+b'\n')
    time.sleep(.45)
    expected=pin.lower() if pin!='auto' else 'null'
    dump=shell("dumpsys wifi | sed -n '/WifiConfigManager - Configured networks Begin/,/WifiConfigManager - Configured networks End/p' | grep -iEo 'ID: [0-9]+ SSID: .* BSSID: ([0-9a-f:]{17}|null|any)' | sort -u")
    lines=[s for s in dump.splitlines() if '"'+name+'"' in s]
    print('type',kind, 'target',pin,'readback',lines,'pass',len(lines)==1 and lines[0].endswith(expected))
    if len(lines)!=1 or not lines[0].endswith(expected):print('Reply:',answer[:100]);raise RuntimeError('mismatch')
    assert 'SSID: "AndroidWifi" PROVIDER-NAME: null BSSID: 02:15:b2:00:00:01' in dump
print('Emulator write and release checks passed; original connection profile unchanged.')
