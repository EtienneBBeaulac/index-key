"""Exercise signed single-click delivery and simulated BLE with a silent MediaBrowser."""
import hashlib, hmac, http.client, json, re, subprocess, time, uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RECEIVER, SENDER = 'emulator-5584', 'emulator-5586'

def adb(*args, target=RECEIVER):
    return subprocess.check_output(['adb','-s',target,*args], text=True, timeout=30).strip()

def status():
    return adb('shell','dumpsys activity service io.github.etiennebbeaulac.indexkey/.Listener 2>&1 | cat')

def snapshot(dispatched, confirmed, matched, recovered):
    value = status()
    print(value.split('Client:')[-1].strip(), flush=True)
    expected = dict(dispatched=dispatched, confirmed=confirmed, matched=matched, recovered=recovered)
    counters = {k:int(v) for k,v in re.findall(r'(\w+)=(\d+)',value)}
    if any(counters.get(k)!=v for k,v in expected.items()):
        raise RuntimeError('Expected '+str(expected))

def press(counter):
    subprocess.run(['bash','lab.sh','5586','replay','--ei','n',str(counter),
                    '--es','pattern','150'],cwd=ROOT,check=True,timeout=8)

def event(port, key, millis, delivery, test=False, valid=True):
    timestamp = adb('shell','date +%s')
    trigger = 'test-event' if test else 'click'
    data = dict(event='button', client='ring', clicks=1, gesture='click', pressedAt=millis)
    if test:
        data['test'] = True
    body = json.dumps(data).encode()
    message = f'v1\n{timestamp}\n{delivery}\n{trigger}\n{int(test)}\n'.encode() + body
    headers = {'X-Index-Trigger':trigger, 'X-Index-Webhook-Version':'1', 'X-Index-Timestamp':timestamp,
               'X-Index-Delivery':delivery, 'Content-Type':'application/json',
               'X-Index-Signature':hmac.digest(key if valid else b'wrong',message,hashlib.sha256).hex()}
    if test:
        headers['X-Index-Test']='true'
    conn = http.client.HTTPConnection('127.0.0.1',port,timeout=4)
    try:
        conn.request('POST','/index-click',body,headers)
        result = conn.getresponse().status
        if result != (200 if valid else 400):
            raise RuntimeError('Unexpected HTTP status '+str(result))
    finally:
        conn.close()

def now():
    return int(adb('shell','date +%s%3N'))

def run():
    for target in (RECEIVER,SENDER):
        if not adb('shell','getprop ro.hardware',target=target).startswith('ranchu'):
            raise SystemExit('Use the two disposable emulators.')
    if 'io.github.etiennebbeaulac.indexkey.fixture' not in adb('shell','dumpsys package io.github.etiennebbeaulac.indexkey | grep -F io.github.etiennebbeaulac.indexkey.fixture'):
        raise SystemExit('Install the labapp variant with its silent player.')
    if 'Index Key session=' in status():
        raise SystemExit('Stop the previous emulator test first.')
    result=adb('shell','am instrument -w -e provision true io.github.etiennebbeaulac.indexkey.verify/io.github.etiennebbeaulac.indexkey.Proof')
    key=re.search(r'setup=([a-f0-9]{48})',result)[1].encode()
    port=int(adb('forward','tcp:0','tcp:29483'))
    try:
        adb('shell','am start-foreground-service -n io.github.etiennebbeaulac.indexkey/.Listener -a BOOK_FAST')
        adb('shell','input keyevent KEYCODE_SLEEP')
        deadline=time.monotonic()+40
        while 'Backup=LISTENING' not in status() and time.monotonic()<deadline: time.sleep(.2)
        time.sleep(1.5)
        if 'Backup=LISTENING' not in status():
            raise RuntimeError('Check the test bond and the labapp installation.')
        event(port,key,now(),str(uuid.uuid4()),test=True)
        event(port,key,now(),str(uuid.uuid4()),valid=False)
        snapshot(0,0,0,0)
        for pair in range(2):
            base=2*pair
            t=now()
            press(100+base)
            time.sleep(.85)
            event(port,key,t+150,str(uuid.uuid4()))
            time.sleep(.35)
            snapshot(base+1,base+1,pair+1,pair)
            time.sleep(max(0,(t+2200-now())/1000))
            release=now()
            identifier=str(uuid.uuid4())
            time.sleep(.9)
            # A second click during the connection has no new advertisement.
            event(port,key,release,identifier)
            event(port,key,release,identifier)
            time.sleep(.5)
            snapshot(base+2,base+2,pair+1,pair+1)
            time.sleep(3)
        event(port,key,now()-20000,str(uuid.uuid4()))
        time.sleep(.5)
        snapshot(4,4,2,2)
        if 'discarded=3 ' not in status():
            raise RuntimeError('Expected two repeat deliveries and one expired event.')
        # Start the next trial playing, then pause from BLE and resume by webhook alone.
        event(port,key,now(),str(uuid.uuid4()))
        time.sleep(.6)
        snapshot(5,5,2,3)
        print('Testing the reverse direction after 35 seconds idle.',flush=True)
        time.sleep(35)
        t=now()
        press(105)
        time.sleep(.95)
        event(port,key,t+150,str(uuid.uuid4()))
        time.sleep(.45)
        snapshot(6,6,3,3)
        time.sleep(max(0,(t+2100-now())/1000))
        release=now()
        time.sleep(.95)
        event(port,key,release,str(uuid.uuid4()))
        time.sleep(.65)
        snapshot(7,7,3,4)
        time.sleep(1.2)
        event(port,key,now(),str(uuid.uuid4()))
        time.sleep(.6)
        snapshot(8,8,3,5)
        print('Three pairs and two standalone clicks confirmed without extra commands.')
    finally:
        adb('forward','--remove','tcp:'+str(port))
        # Android can return 255 while printing 'Service stopped'.
        adb('shell','am stop-service -n io.github.etiennebbeaulac.indexkey/.Listener 2>&1 | cat')
        if 'Index Key session=' in status():
            raise RuntimeError('Emulator listener still active.')

if __name__=='__main__':
    run()
