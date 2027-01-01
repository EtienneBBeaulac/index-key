package io.github.etiennebbeaulac.indexkey;

import android.app.*;
import android.content.*;
import android.os.PersistableBundle;
import android.widget.Toast;
import java.security.SecureRandom;
import java.util.HexFormat;

/** Configuration is available only while stopped. A listener owns one key for its lifetime. */
final class Backup {
    private final Activity home;
    private final SharedPreferences store;
    Backup(Activity activity) {
        home=activity;
        store=home.getSharedPreferences(ClickServer.STORE,0);
    }
    boolean enabled() { return store.contains(ClickServer.KEY); }
    void open() {
        if(!enabled()) {
            new AlertDialog.Builder(home).setTitle("Recover missed clicks")
                .setMessage("Optional for First press and Direct. Pebble can send signed clicks to a receiver on this phone. A delayed click can arrive up to 8 seconds later.\n\nYou’ll need to set up a webhook in Pebble. No computer required.")
                .setNegativeButton("Cancel",null).setPositiveButton("Create secret",(d,w)->{
                    byte[] bytes=new byte[24];
                    new SecureRandom().nextBytes(bytes);
                    store.edit().putString(ClickServer.KEY,HexFormat.of().formatHex(bytes)).apply();
                    open();
                }).show();
            return;
        }
        new AlertDialog.Builder(home).setTitle("Pebble backup")
            .setMessage("1. Copy and paste each value separately. Return here for the next one.\n\n2. In Pebble, set Click to Send to webhook. Paste the URL. Enable Sign requests and paste the secret. Leave other fields empty.\n\n3. Start Test without playback here, then send a test in Pebble. Look for “Pebble test received” here, then save in Pebble. Keep the secret private.")
            .setNeutralButton("Disable",(d,w)->{
                store.edit().remove(ClickServer.KEY).apply();
                Toast.makeText(home,"Secret deleted. Set Click to Nothing in Pebble.",Toast.LENGTH_LONG).show();
            })
            .setNegativeButton("Copy URL",(d,w)->copy("http://127.0.0.1:"+ClickServer.PORT+ClickServer.PATH,false))
            .setPositiveButton("Copy secret",(d,w)->copy(store.getString(ClickServer.KEY,""),true)).show();
    }
    private void copy(String value,boolean secret) {
        ClipData clip=ClipData.newPlainText("Index Key",value);
        if(secret) {
            PersistableBundle flags=new PersistableBundle();
            flags.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true);
            clip.getDescription().setExtras(flags);
        }
        home.getSystemService(ClipboardManager.class).setPrimaryClip(clip);
    }
}
