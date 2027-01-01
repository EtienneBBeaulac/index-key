# Recover a missed single click

This is optional. A local signed webhook can fill a gap when the ring is already connected to Pebble. It needs **First press** or **Direct** and works with either player. A late event may arrive up to eight seconds after the press. The two signals have no shared event identifier, so a late tap can still be missed or counted twice.

1. Stop listening. Tap **Optional Pebble backup** and **Create secret**. Use **Copy URL**.
2. In Pebble, open **Ring Button**, **Click**, **Send to webhook** and **Webhook settings**. Paste the URL. It should be `http://127.0.0.1:29483/index-click`.
3. Return to Index Key, open the backup again and tap **Copy secret**. In Pebble, enable **Sign requests** and paste the secret. Leave custom headers and payload empty. Keep the secret private. Do not share screenshots of that field.
4. In Index Key, tap **Test without playback**. In Pebble, **Send test event**. Check for **200 OK** and **Pebble test received**. Save in Pebble, then start listening in Index Key. Keep Double and Triple click set to Nothing.

**Disable** by setting Click to Nothing in Pebble. Stop listening, open the backup settings in Index Key and tap **Disable** to delete the local key. Repeat setup to create a new secret. Uninstalling also deletes the key inside Index Key.
