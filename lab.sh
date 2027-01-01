#!/bin/bash
set -eu
case "$1" in 5584|5586) ;; *) exit 2;; esac
serial="emulator-$1"; shift
[[ "$(adb -s "$serial" shell getprop ro.hardware)" == ranchu ]] || exit 1
adb -s "$serial" shell am start -n io.github.etiennebbeaulac.indexkey.fixture/io.github.etiennebbeaulac.indexkey.Lab -a "$@"
