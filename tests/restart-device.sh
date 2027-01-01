#!/bin/bash
set -euo pipefail
unset ANDROID_SERIAL
sim() { adb -s emulator-5584 "$@"; }
dump() { sim shell 'dumpsys activity service io.github.etiennebbeaulac.indexkey/.Listener 2>&1|head -9'; }
guard() {
    [[ "$(sim shell getprop ro.hardware)" == ranchu ]]
    [[ "$(sim emu avd name|head -1)" == IdleTest5584* ]]
    [[ "$(sim shell dumpsys package io.github.etiennebbeaulac.indexkey)" == *"queriesPackages=[io.github.etiennebbeaulac.indexkey.fixture]"* ]]
}
restart() {
    guard
    id="$(sim shell cat /proc/sys/kernel/random/boot_id)"
    sim reboot
    sleep 7
    for i in {1..90};do
        if [[ "$(sim shell getprop sys.boot_completed 2>/dev/null || :)" == 1 && "$(sim shell cat /proc/sys/kernel/random/boot_id)" != "$id" ]];then break;fi
        sleep 1
    done
    [[ "$(sim shell cat /proc/sys/kernel/random/boot_id)" != "$id" ]]
    guard
    sim shell 'input keyevent KEYCODE_WAKEUP;wm dismiss-keyguard'
    sleep 8
}
guard
sim shell am start-foreground-service -n io.github.etiennebbeaulac.indexkey/.Listener -a BOOK_DIRECT
sleep 1
dump
[[ "$(dump)" == *"session=BOOK_DIRECT"* ]]
restart
for i in {1..35}; do [[ "$(dump)" == *"Scan=LISTENING"* ]] && break;sleep 1;done
dump
[[ "$(dump)" == *"session=BOOK_DIRECT"* && "$(dump)" == *"Scan=LISTENING"* ]]
sim shell am start-foreground-service -n io.github.etiennebbeaulac.indexkey/.Listener -a STOP
sleep 1
[[ "$(dump)" != *'session='* ]]
restart
dump
[[ "$(dump)" != *'session='* ]]
echo "Direct resumed after reboot. Explicit stop survived second reboot."
