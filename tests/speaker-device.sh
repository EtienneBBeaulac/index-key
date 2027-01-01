#!/bin/bash
set -euo pipefail
unset ANDROID_SERIAL
cd "$(dirname "$0")/.."
phone() { adb -s emulator-5584 "$@"; }
[[ "$(phone shell getprop ro.hardware)" == ranchu && "$(adb -s emulator-5586 shell getprop ro.hardware)" == ranchu ]]
[[ "$(phone shell dumpsys package io.github.etiennebbeaulac.indexkey)" == *"queriesPackages=[io.github.etiennebbeaulac.indexkey.fixture]"* ]]
phone shell pm clear io.github.etiennebbeaulac.indexkey.fixture
phone install --no-incremental -r -g build/fixture.apk
phone shell 'input keyevent KEYCODE_WAKEUP;wm dismiss-keyguard'
bash lab.sh 5584 speaker
sleep 1
restore() {
    phone shell 'input keyevent KEYCODE_WAKEUP;wm dismiss-keyguard'
    bash lab.sh 5584 normal
}
trap restore EXIT
python3 tests/burst-device.py --releases
python3 tests/burst-device.py --direct
