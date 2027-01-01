"""Six one-second presses over emulated Bluetooth. No Pebble events."""
import re,runpy,subprocess,time,sys
from pathlib import Path
root=Path(__file__).resolve().parents[1]
api=runpy.run_path(str(root/'tests/recover-device.py'))
adb,status,now=[api[k] for k in ('adb','status','now')]
def lab(action):
    subprocess.run(['bash','lab.sh','5586',action],cwd=root,check=True,timeout=10)
for serial in ('emulator-5584','emulator-5586'):
    if not adb('shell','getprop ro.hardware',target=serial).startswith('ranchu'):raise SystemExit('Emulators only')
if 'queriesPackages=[io.github.etiennebbeaulac.indexkey.fixture]' not in adb('shell','dumpsys package io.github.etiennebbeaulac.indexkey'):
    raise SystemExit('Requires silent labapp')
if 'Index Key session=' in status(): raise SystemExit('Stop previous session')
pattern={(): "burst", ("--releases",): "releases", ("--direct",): "direct"}[tuple(sys.argv[1:])]
session="BOOK_DIRECT" if pattern=="direct" else "BOOK_FAST"
try:
    lab('stop')
    adb('shell','input keyevent KEYCODE_SLEEP')
    adb('shell','am start-foreground-service -n io.github.etiennebbeaulac.indexkey/.Listener -a '+session)
    deadline=time.monotonic()+40
    while 'Scan=LISTENING' not in status() and time.monotonic()<deadline: time.sleep(.2)
    time.sleep(1)
    if 'Scan=LISTENING' not in status():raise RuntimeError(status())
    start=now()
    lab(pattern)
    time.sleep(8)
    dump=status()
    print(dump)
    counters={k:int(v) for k,v in re.findall(r'(\w+)=(\d+)',dump)}
    commands=[line.split('command=')[1] for line in adb('logcat','-d','-v','epoch','-s','LabReader:I').splitlines()
              if 'command=' in line and round(float(line.split()[0])*1000)>=start]
    print(commands)
    if commands!=['play','pause']*3 or any(counters.get(k)!=v for k,v in dict(dispatched=6,confirmed=6,recovered=0,matched=0).items()):
        raise RuntimeError('Incomplete six-click burst')
    if pattern=="direct":
        if "Link=Waiting attempts=0" not in dump:raise RuntimeError("Link attempted before quiet")
        time.sleep(6)
        dump=status()
        print(dump)
        if 'attempts=1 established=1 errors=0' not in dump or 'dispatched=6 confirmed=6' not in dump:
            raise RuntimeError("Delayed connection or playback count")
finally:
    lab('stop')
    if 'Index Key session=' in status():
        adb('shell','am start-foreground-service -n io.github.etiennebbeaulac.indexkey/.Listener -a STOP')
