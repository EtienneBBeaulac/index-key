"""Buffering, hot connection, late release and Bluetooth lifecycle. Disposable lab only."""
import runpy, re, time, subprocess, uuid, sys, statistics
from pathlib import Path

root=Path(__file__).resolve().parents[1]
helpers=runpy.run_path(str(root/'tests/recover-device.py'))
adb,now,event,status,press=(helpers[name] for name in ('adb','now','event','status','press'))

def lab(action, port='5584', *args):
    subprocess.run(['bash','lab.sh',port,action,*args],cwd=root,check=True,timeout=10)

def wait_for(label,limit=10):
    end=time.monotonic()+limit
    while time.monotonic()<end:
        if label in status(): return
        time.sleep(.2)
    raise RuntimeError(label+' missing from '+status())

def ensure(condition,message):
    if not condition: raise RuntimeError(message)

def main():
    for device in ('emulator-5584','emulator-5586'):
        ensure(adb('shell','getprop ro.hardware',target=device).startswith('ranchu'),'Emulators only')
    ensure('queriesPackages=[io.github.etiennebbeaulac.indexkey.fixture]' in adb('shell','dumpsys package io.github.etiennebbeaulac.indexkey'),'Need silent labapp')
    ensure('Index Key session=' not in status(),'Stop the previous session first')
    result=adb('shell','am instrument -w -e provision true io.github.etiennebbeaulac.indexkey.verify/io.github.etiennebbeaulac.indexkey.Proof')
    key=re.search(r'setup=([a-f0-9]{48})',result)[1].encode()
    port=int(adb('forward','tcp:0','tcp:29483'))
    def click():
        t=now()
        event(port,key,t,str(uuid.uuid4()))
        return t
    def commands():
        log=adb('logcat','-d','-v','epoch','-s','LabReader:I')
        return [(round(float(line.split()[0])*1000),line.split('command=')[1]) for line in log.splitlines() if 'command=' in line]
    def start():
        adb('shell','am start-foreground-service -n io.github.etiennebbeaulac.indexkey/.Listener -a BOOK_FAST')
        wait_for('Backup=LISTENING',40)
        time.sleep(.3)
    def stop():
        adb('shell','am stop-service -n io.github.etiennebbeaulac.indexkey/.Listener 2>&1 | cat')
        ensure('Index Key session=' not in status(),'Still active')
    def fixture(mode):
        adb('shell','input keyevent KEYCODE_WAKEUP;wm dismiss-keyguard')
        lab(mode)
        time.sleep(.5)
        adb('shell','input keyevent KEYCODE_SLEEP')
        time.sleep(.5)
    try:
        fixture('normal')
        start()
        points=[]
        for n in range(8):
            points.append(click())
            wait_for('confirmed='+str(n+1),4)
            time.sleep(max(0,(points[-1]+1120-now())/1000))
        got=[(t,cmd) for t,cmd in commands() if t>=points[0]]
        ensure([v for t,v in got]==['play','pause']*4,str(got))
        times=[t-x for (t,cmd),x in zip(got,points)]
        print('First and subsequent clock sample to command (ms)',times,'follow-up median',statistics.median(times[1:]),flush=True)
        print(status(),flush=True)
        stop()
        fixture('buffer')
        start()
        t=click()
        time.sleep(1.12)
        click()
        time.sleep(.4)
        slow=[cmd for stamp,cmd in commands() if stamp>=t]
        print('Buffering commands',slow,status(),flush=True)
        ensure(slow==['play','pause'],'unexpected buffering commands')
        wait_for('reversed=1')
        wait_for('confirmed=1')
        time.sleep(2.25)
        ensure('state=true' not in '\n'.join(line for line in adb('logcat','-d','-v','epoch','-s','LabReader:I').splitlines()
            if 'state=' in line and float(line.split()[0])*1000>=t),'Playback unexpectedly resumed')
        stop()
        fixture('normal')
        start()
        # Learn counter 253, recover 254, see a late echo of 254, then a real 255 release.
        lab('idle','5586','--ei','n','253')
        time.sleep(2.2)
        ensure('packets=0 ' not in status(),'No radio baseline')
        click()
        wait_for('confirmed=1')
        time.sleep(2.1)
        lab('idle','5586','--ei','n','254')
        time.sleep(2.2)
        ensure('dispatched=1 ' in status(),'Late echo played twice')
        lab('idle','5586','--ei','n','255')
        wait_for('confirmed=2')
        print('Late echo and following release',status(),flush=True)
        adb('shell','svc bluetooth disable')
        wait_for('Scan=WAITING')
        ensure('Backup=OFF' in status(),'Webhook still listening without Bluetooth')
        time.sleep(.5)
        ensure('dispatched=2 ' in status(),'Playback while suspended')
        adb('shell','svc bluetooth enable')
        wait_for('Scan=LISTENING',50)
        time.sleep(2)
        press(255)
        wait_for('confirmed=3')
        print('Reconnected after Bluetooth restart',status(),flush=True)
        # A request with a delivery-time stamp can be the earlier radio press.
        # Expect a match without another command. Then supply a separate timed click.
        time.sleep(2)
        click()
        wait_for('matched=1 ')
        ensure('dispatched=3 ' in status(),'Unstamped delivery played twice')
        time.sleep(1.1)
        t=now()
        time.sleep(.9)
        event(port,key,t,str(uuid.uuid4()))
        wait_for('confirmed=4')
        print('Delivery-time match and separate timed tap',status(),flush=True)
        stop()
        adb('shell','svc bluetooth disable')
        time.sleep(2)
        adb('shell','svc bluetooth enable')
        time.sleep(4)
        ensure('Index Key session=' not in status(),'Manual stop was undone')
        print('Manual stop preserved',flush=True)
    finally:
        adb('forward','--remove','tcp:'+str(port))
        stop()
        adb('shell','svc bluetooth enable')
        fixture('normal')

if __name__=='__main__': main()
