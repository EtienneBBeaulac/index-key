"""A player ignores a pause sent while it is starting playback."""
from pathlib import Path
import runpy, time, re, uuid
tools=runpy.run_path(str(Path(__file__).with_name('edge-device.py')))
adb,now,status,lab,event,wait_for=(tools[k] for k in ('adb','now','status','lab','event','wait_for'))
if not adb('shell','getprop ro.hardware').startswith('ranchu') or 'queriesPackages=[io.github.etiennebbeaulac.indexkey.fixture]' not in adb('shell','dumpsys package io.github.etiennebbeaulac.indexkey'):
    raise RuntimeError('Silent emulator only')
if 'Index Key session=' in status(): raise RuntimeError('Stop the test listener')
setup=adb('shell','am instrument -w -e provision true io.github.etiennebbeaulac.indexkey.verify/io.github.etiennebbeaulac.indexkey.Proof')
key=re.search(r'setup=([a-f0-9]{48})',setup)[1].encode()
port=int(adb('forward','tcp:0','tcp:29483'))
try:
    adb('shell','input keyevent KEYCODE_WAKEUP;wm dismiss-keyguard')
    lab('late')
    time.sleep(.6)
    adb('shell','input keyevent KEYCODE_SLEEP')
    adb('shell','am start-foreground-service -n io.github.etiennebbeaulac.indexkey/.Listener -a BOOK_FAST')
    wait_for('Backup=LISTENING',40)
    time.sleep(.3)
    t=now()
    event(port,key,t,str(uuid.uuid4()))
    time.sleep(.82)
    event(port,key,now(),str(uuid.uuid4()))
    time.sleep(2.1)
    states=[line.split('LabReader: ')[1] for line in adb('logcat','-d','-v','epoch','-s','LabReader:I').splitlines() if 'LabReader: ' in line and float(line.split()[0])*1000>=t]
    print(states,status(),flush=True)
    if states[-1]!='state=false' or [s for s in states if 'command=' in s]!=['command=play','command=pause','command=pause'] or not re.search(r'confirmed=1(?![0-9])',status()):
        raise RuntimeError('Pause did not survive buffering')
finally:
    adb('forward','--remove','tcp:'+str(port))
    adb('shell','am stop-service -n io.github.etiennebbeaulac.indexkey/.Listener 2>&1 | cat')
    adb('shell','input keyevent KEYCODE_WAKEUP;wm dismiss-keyguard')
    lab('normal')
