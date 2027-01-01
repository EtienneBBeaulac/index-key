# Direct mode for closely spaced taps

Use this if quick repeats disappear during ordinary listening. Android may connect to the ring as a keyboard, and the Pebble app can connect while the ring is broadcasting. A connected ring may stop advertising the next tap.

**Read before changing anything.** Direct setup pauses Bluetooth scanning for the whole Pebble app, including watches. It restarts Pebble, can delay or prevent voice sync, and persists after Stop, reboot and uninstall. Wait for any transfers to finish. Keep the restore instructions handy. Skip this if you depend on another Pebble device or if you cannot use a computer again to restore scanning.

## Set up once

1. Complete the [regular setup](../README.md#get-started). In Android's Bluetooth settings, open the gear beside the ring. Note the original **Input device** switch and turn it off for the ring only. This is the Bluetooth keyboard connection. Your on-screen keyboard stays available. Keep the ring paired.
2. In Index Key, stop listening. Select **First press**, choose your player, check **Direct mode** and start listening. A hold can toggle playback. Tap once and check for a first signal. Audio may play through the speaker.
3. On a trusted computer, download [direct.sh](https://github.com/EtienneBBeaulac/index-key/releases/download/v0.1.0/direct.sh) and [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools). Unzip the tools and put the script beside `adb`. [Enable USB debugging](https://developer.android.com/tools/adb#Enabling), connect only this phone, unlock it and accept the computer's debugging prompt.
4. Open a terminal in that folder. On macOS or Linux use `./adb devices`. On Windows use `adb devices` in **Command Prompt**. Check that one authorized phone is listed. Tap the ring again if more than a minute has passed. Run the command below.

| Computer | Enable Direct | Restore |
| --- | --- | --- |
| macOS or Linux | `./adb shell sh -s direct < direct.sh` | `./adb shell sh -s restore < direct.sh` |
| Windows Command Prompt | `adb shell sh -s direct < direct.sh` | `adb shell sh -s restore < direct.sh` |

5. Look for **Direct configured**. Lock the screen and try three taps one second apart. Check both the counter and the player. Disconnect and turn USB debugging off when done.

The helper accepts the primary Android user, a unique Pebble UID, an observed allowed scan operation and a recent signal in Direct. It changes only Pebble’s `BLUETOOTH_SCAN` app operation. It does not change system scan intervals, grant Index Key extra privileges or edit firmware. If setup refuses an unknown mode, use ordinary listening. The helper attempts rollback if a change fails.

## Restore

1. Reconnect the authorized phone. Run **Restore** from the table above. It also works after Index Key is removed. Look for **Pebble scanning restored**.
2. Stop Direct in Index Key. Restore the original **Input device** switch. Open Pebble, confirm your devices sync and turn USB debugging back off.
3. For ordinary listening, uncheck Direct before starting again. To return fully to Pebble, restore the original ring button assignments too.

**Interrupted setup or missing record**. With the same authorized phone, replace `direct` after `-s` with `status` to check scanning. The helper keeps an empty restore directory named for Pebble’s UID under `/data/local/tmp`. If it was cleared and **you know this tool changed scanning from allow to ignore**, restore that one setting manually in the primary profile. Use `./adb` on macOS or Linux. Do not overwrite an unrelated restriction.

```sh
adb shell cmd appops set --user 0 --uid coredevices.coreapp BLUETOOTH_SCAN allow
adb shell am force-stop --user 0 coredevices.coreapp
adb shell am start --user 0 -n coredevices.coreapp/.MainActivity
adb shell cmd appops get --user 0 --uid coredevices.coreapp BLUETOOTH_SCAN
```

If the UID still says `ignore`, scanning is still restricted. A historical package line saying `allow` underneath it is insufficient.

## What changes

After 3.7 seconds of quiet following a release, Index Key briefly connects to the bonded ring. Pebble can join that connection to sync. A new observed press cancels the pending attempt. Index Key does not read or write characteristics or retrieve audio. A press during transfer can still be missed. Only an active Direct session requests a restart at boot. Check the notification after reboot and reopen the app if Android blocked startup.
