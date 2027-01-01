"""Restore the last count on the silent emulator after process loss. Manual Stop must clear it."""
import runpy,time
from pathlib import Path
a=runpy.run_path(str(Path(__file__).with_name('edge-device.py')))
adb,status,lab,wait_for=(a[k] for k in ('adb','status','lab','wait_for'))
for serial in ('emulator-5584','emulator-5586'):
    if not adb('shell','getprop ro.hardware',target=serial).startswith('ranchu'): raise RuntimeError('Emulators only')
if 'queriesPackages=[io.github.etiennebbeaulac.indexkey.fixture]' not in adb('shell','dumpsys package io.github.etiennebbeaulac.indexkey'):raise RuntimeError('Silent app only')
def start():
    adb('shell','am start-foreground-service -n io.github.etiennebbeaulac.indexkey/.Listener -a BOOK_DIRECT')
    wait_for('Scan=LISTENING',40)
def stop():
    if 'session=' in status():adb('shell','am start-foreground-service -n io.github.etiennebbeaulac.indexkey/.Listener -a STOP')
    time.sleep(.45)
def loss():
    adb('shell','am force-stop io.github.etiennebbeaulac.indexkey')
    time.sleep(.35)
    start()
def check(n,restored,commands):
    lab('idle','5586','--ei','n',str(n))
    time.sleep(2)
    s=status()
    print(s,flush=True)
    if 'packets=0 ' in s or f'restored={restored}' not in s or f'dispatched={commands} confirmed={commands}' not in s:
        raise RuntimeError('Lost or extra action')
try:
    stop()
    lab('stop','5586')
    start()
    check(255,0,0)
    loss()
    check(0,1,1)
    loss()
    check(0,1,0)
    check(1,1,1)
    stop()
    start()
    check(2,0,0)
    print('Restored after wrap. No repeated click. Manual Stop cleared the checkpoint.')
finally:
    stop()
    lab('stop','5586')
