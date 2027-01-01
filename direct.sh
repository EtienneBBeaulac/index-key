#!/system/bin/sh
# From a computer with one authorized phone connected, use
# adb shell sh -s direct < direct.sh
# adb shell sh -s restore < direct.sh
# Parse all functions before touching settings, even if USB disconnects.
set -u
pebble=coredevices.coreapp
activity=coredevices.coreapp/.MainActivity
listener=io.github.etiennebbeaulac.indexkey/.Listener
fail() { echo "$*" >&2; exit 1; }
identity() {
    [ "$(am get-current-user)" = 0 ] || return 1
    packages=$(cmd package list packages -U --user 0) || return 1
    owner=$(echo "$packages" | awk -v p="package:$pebble" '$1==p {sub(/^uid:/,"",$2); print $2}')
    case "$owner" in ''|*[!0-9]*) return 1 ;; esac
    [ "$owner" -ge 10000 ] && [ "$owner" -lt 100000 ] || return 1
    [ "$(echo "$packages" | awk -v id="uid:$owner" '$2==id {n++} END {print n+0}')" = 1 ] || return 1
    echo "$owner"
}
mode() {
    [ "$(identity)" = "$uid" ] || return 1
    raw=$(cmd appops get --user 0 --uid "$pebble" BLUETOOTH_SCAN) || return 1
    # Android can print a historical package-level allow below a UID override.
    printf '%s\n' "$raw" | awk -F';' '
        $1=="Uid mode: BLUETOOTH_SCAN: ignore" {ignored++; next}
        $1=="BLUETOOTH_SCAN: allow" {allowed++; next}
        {unrecognized=1}
        END {
            if (unrecognized || ignored>1 || allowed>1) exit 1
            if (ignored) print "ignore"
            else if (allowed) print "allow"
            else exit 1
        }'
}
live() {
    dumpsys activity service "$listener" | awk '
        $1=="Direct" && $2=="primary=true" && $3~/^session=(MEDIA|BOOK)_DIRECT$/ &&
        $4=="scan=LISTENING" && $5~/^ageMs=[0-9]+$/ {
            sub(/^ageMs=/,"",$5)
            if ($5+0 <= 60000) n++
        }
        END {exit n!=1}'
}
running() {
    ps -A -n -o UID,NAME | awk -v u="$uid" -v p="$pebble" '$1==u && $2==p {found=1} END {exit !found}'
}
restart() {
    [ "$(identity)" = "$uid" ] || return 1
    am force-stop --user 0 "$pebble" || return 1
    sleep 1
    running && return 0
    am start --user 0 -W -n "$activity" </dev/null || return 1
    running
}
set_mode() {
    [ "$(identity)" = "$uid" ] || return 1
    cmd appops set --user 0 --uid "$pebble" BLUETOOTH_SCAN "$1" || return 1
    [ "$(mode)" = "$1" ]
}
restore() {
    case "$(mode)" in
        ignore) set_mode allow || return 1 ;;
        allow) ;;
        *) return 1 ;;
    esac
    restart || return 1
    [ "$(mode)" = allow ] && rmdir "$receipt" || return 1
    echo 'Pebble scanning restored. Stop Direct in Index Key and restore the ring’s Input device switch if needed.'
}
rollback() {
    trap - EXIT HUP INT TERM
    echo 'Direct setup did not finish. Restoring Pebble scanning.' >&2
    restore || echo 'Reconnect and run restore. Check the manual recovery steps if Pebble cannot start.' >&2
}
main() {
    [ "$(id -u)" = 2000 ] || fail 'Run via adb shell on an unrooted Android phone.'
    uid=$(identity) || fail 'Expected Pebble in the primary profile with a unique UID. Nothing changed.'
    receipt=/data/local/tmp/index-key-scan-$uid
    before=$(mode) || fail 'Unknown or custom Pebble scan setting. Nothing changed.'
    case "${1:-status}" in
        status) echo "Pebble scan mode is $before"; return ;;
        restore)
            [ -d "$receipt" ] || fail 'No setup record. See manual recovery in the guide.'
            restore || fail 'Could not verify recovery. See the guide.'
            return ;;
        direct) ;;
        *) fail 'Use status, direct or restore.' ;;
    esac
    [ "$before" = allow ] || fail 'Pebble scanning is restricted already. Nothing changed.'
    live || fail 'Start Direct and tap your ring once within the last minute. Nothing changed.'
    echo 'Pausing Bluetooth scanning for the whole Pebble app until restore.'
    umask 077
    mkdir "$receipt" || fail 'Cannot save restore record. Check status and run restore first.'
    trap rollback EXIT
    trap 'exit 1' HUP INT TERM
    [ "$(mode)" = allow ] && set_mode ignore && restart && [ "$(mode)" = ignore ] && live ||
        fail 'Could not confirm Direct mode.'
    trap - EXIT HUP INT TERM
    echo 'Direct configured. Test three taps one second apart. Run restore before stopping or uninstalling.'
}
main "$@"
