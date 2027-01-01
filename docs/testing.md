# Build and test

Use Bash on macOS or Linux with JDK 21, Python 3.10 or later, zip and an Android SDK. Java sources target Java 17. Set `ANDROID_HOME` to the SDK root. Install Platform Tools, Build Tools 36.1.0 and platform android-36.1. Put the platform-tools folder on your PATH.

```sh
sdkmanager 'platform-tools' 'platforms;android-36.1' 'build-tools;36.1.0'
bash test.sh
python3 tests/setup-test.py
bash build.sh app
```

This creates `build/app.apk` with a local debug certificate. A debug build cannot update a signed release. To build for distribution, set `KEYSTORE` to an external signing keystore and provide `KEYSTORE_PASS` through the environment. Test builds reject that setting. Never put a private key or its password in the repository.

To check a downloaded release, run these commands from its download directory with the Android Build Tools on PATH.

```sh
shasum -a 256 -c SHA256SUMS
apksigner verify --print-certs Index-Key.apk
```

The certificate SHA-256 fingerprint for v0.1.0 is `61b15692beed54b05c68d22ed92dbfd045f17b090056c7678388b94d3c96f5e2`.

## What the tests establish

- The host suite replays reduced radio samples, checks counter wrap, ignores duplicates, covers delayed events and exercises the quiet window. Files contain relative timing, counters, flags and synthetic grouping values. No addresses, audio or signing secrets are needed.
- The seeded cadence model starts with a known count and at least one signal per tap. At one-second spacing, 10,000 six-tap runs completed without an extra or missing decision. At 900 ms, 9,359 did. In a separate model with missing radio signals and delayed webhooks, just 3,630 of 4,500 one-second pairs were complete. These simulations cannot measure radio reception or predict a success rate on your phone.
- The shell tests replace Android commands with local fakes and cover intervening failures, pre-existing restrictions, shared UIDs, a different user, stale signals and restoration after removal.
- A physical Index 01 and a Pixel running an earlier prototype demonstrated rapid taps and playback in Absorb. The release uses a separate application ID and signer. Phone-wide Bluetooth timing tweaks used in earlier experiments are excluded. The release tests use disposable Android emulators. Audible playback, real-world voice delivery, headphones, other phones and long-term battery use need more reports.

## Simulate a ring and a player

Use **two fresh disposable Android emulators only**, with Bluetooth enabled and shared virtual radio support. The scripts expect the listener on `emulator-5584` and the ring on `emulator-5586` (tested on API 36 Google Play images). They change Bluetooth state, clear fixture data, change screen state and may restart a test device. Do not use personal emulators. Disconnect physical devices.

```sh
for v in fixture labapp verify; do bash build.sh "$v"; done
for port in 5584 5586; do
  adb -s emulator-$port install -r -g build/fixture.apk
done
adb -s emulator-5584 install -r -g build/labapp.apk
adb -s emulator-5584 install -r build/verify.apk
bash lab.sh 5586 remote
# Wait for advertising to start, then pair both emulators.
bash lab.sh 5584 pair
```

Accept the pairing request on both emulators, including the notification on the sender. The advertised name is **Pebble Index LAB**. Then run these checks sequentially.

```sh
bash lab.sh 5586 stop
bash tests/speaker-device.sh
python3 tests/continuity-device.py
python3 tests/late-device.py
python3 tests/recover-device.py
python3 tests/edge-device.py
```

The speaker fixture simulates a player that ignores Play after an ordinary transport pause. Expect six alternating commands, followed by one delayed link. Continuity checks process loss and stop. Other cases cover a late buffering transition, signed click recovery, replay rejection, Bluetooth restart and a 35-second idle. The optional `bash tests/restart-device.sh` reboots the receiver twice and requires an AVD named `IdleTest5584`.

To exercise the ordinary Android player path on a fresh emulator with the fixture, run `bash lab.sh 5584 player` and select Android in the app. With the listener running and the receiving screen locked, run `bash lab.sh 5586 direct` to send a baseline followed by six release counts. Check the player state transitions in `adb -s emulator-5584 logcat -d -s LabReader:I`. End with `bash lab.sh 5586 stop`. The lab instrumentation can provision a disposable secret. Do not publish its output.

## Physical checks

1. In Test without playback, confirm that three taps increment counters without an Index Key playback request. Try a hold and compare Short click with First press.
2. Start the intended player, then enable listening. Check one tap after several minutes locked, six taps one second apart, and the first tap after syncing. Count actual pauses and resumes separately from requested actions.
3. Turn Bluetooth off and back on. Check that the listener returns and a new tap works. Verify Stop leaves it stopped. If using Direct, check reboot and restore as well.
4. If voice is important, verify a real note reaches Pebble. Do this before relying on it. Avoid recording or sharing private content in a bug report.
