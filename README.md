# Index Key

**Play or pause Android audio with one tap on a Pebble Index 01.** Your phone listens for the ring directly, including with the screen locked. No relay, account or computer needed for regular use.

[**Download Index Key for Android**](https://github.com/EtienneBBeaulac/index-key/releases/download/v0.1.0/Index-Key.apk) · [Release notes and checksums](https://github.com/EtienneBBeaulac/index-key/releases/tag/v0.1.0) · [Direct mode and undo](docs/direct.md)

Experimental v0.1.0 for Android 14 and newer. Independent community project. Missed taps are possible, particularly during a Pebble connection.

## Get started

1. Pair **one** Index 01 in the Pebble app. In **Ring Button**, set **Click**, **Double click** and **Triple click** to **Nothing**. Keep your hold actions for voice. Two play/pause actions can cancel each other.
2. Open the APK on your phone. If Android asks, allow this install from your browser or Files. You can turn that permission back off afterward.
3. Play something in your audio app. Open Index Key, leave **Android** and **First press** selected, then tap **Start listening** and **Start**. Allow **Nearby devices**. Allow notifications to get a Stop button.
4. Lock your phone and tap once. Wait a second and tap again. To check the button silently first, use **Test without playback**. Index Key counts signals while Pebble can still run its own actions.

| Set up | Listen |
| --- | --- |
| <img src="docs/setup.png" width="280" alt="Player and gesture choices in Index Key"> | <img src="docs/listening.png" width="280" alt="A running listener with observed taps and playback requests"> |

**If you use voice notes**, try **Short click**. It waits for a release and 380 ms of quiet. It can miss a tap if either signal gets lost. **First press** responds sooner and can also trigger at the start of a hold. A missed tap while out of range can trigger when you return.

**If you use Absorb**, select **Absorb** to target the open book directly. Start the book in Absorb once. Its rewind settings still apply. Android mode sends a standard media button to the player Android chooses. The request count alone cannot tell you whether you heard audio.

## If a second tap goes missing

Start with **Test without playback** and make three single taps about one second apart. If you see three signals but playback stays put, check the player and make sure Pebble has no overlapping actions. If the count stalls, try these options.

- **[Direct mode](docs/direct.md)** is designed for quick repeats. It needs one computer setup and changes Bluetooth scanning for **the entire Pebble app**. Other Pebble devices can be affected. Use the restore command before uninstalling.
- **[Optional Pebble backup](docs/backup.md)** can recover a missing single click via a signed webhook on the same phone. It can take several seconds. Setup is entirely on the phone.

If the first click after starting is only a release, the listener may need it to learn the count. Keep listening between uses. Ordinary mode needs starting again after reboot. If Android limits repeated starts, wait for the automatic retry. A running Bluetooth scan uses battery.

## Privacy and control

Index Key listens for one bonded ring whose name starts with `Pebble Index `. Bluetooth advertisements are unauthenticated. Keep this for media controls. The app skips commands during calls and audio chats when Android reports them.

The foreground service uses Bluetooth, brief wake locks and an optional notification. Direct mode saves the ring address, completed count and observation time in app-private storage for restart. A count expires after 24 hours. Stop clears the checkpoint and automatic startup. App settings and a short scan registration history stay local. The Internet permission is for the optional receiver bound to `127.0.0.1`. There are no analytics, remote servers or microphone permissions. Opening the guide launches your browser.

To remove Index Key, [restore Direct mode settings](docs/direct.md#restore) if used, stop listening, remove any Pebble webhook, restore your original button actions and uninstall the app.

## Development

[Build, emulate taps and check the results](docs/testing.md) · [Report an issue](https://github.com/EtienneBBeaulac/index-key/issues/new) · [MIT license](LICENSE)

Include your Android version, phone model, player, gesture, number of taps and observed response. Keep webhook secrets, device addresses, recordings, diagnostics and book titles out of public reports.
