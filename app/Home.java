package io.github.etiennebbeaulac.indexkey;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class Home extends Activity {
    private static final int INK=0xff112c29, MUTED=0xff47615c, LIME=0xffbcf481, PAPER=0xfff5f6f1;
    private TextView status, summary, counts, foot;
    private Button preview, enable, stop, backup;
    private TextView advice;
    private Backup keys;
    private LinearLayout choices;
    private RadioButton shortMode, books;
    private CheckBox direct;
    private Listener.Local binder;
    private Listener.Session pending;
    private final ServiceConnection connection=new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder value) {
            binder=(Listener.Local)value;
            binder.watch(Home.this::render);
        }
        @Override public void onServiceDisconnected(ComponentName name) { binder=null; }
    };
    private int dp(float value) { return Math.round(getResources().getDisplayMetrics().density*value); }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private <T extends View> T add(LinearLayout parent,T view,int top) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.topMargin=dp(top); parent.addView(view,p); return view;
    }
    private TextView text(LinearLayout parent,String label,int size,int color,boolean bold,int top) {
        TextView v=add(parent,new TextView(this),top);
        v.setText(label); v.setTextSize(size); v.setTextColor(color); v.setLetterSpacing(0);
        if(bold) v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        return v;
    }
    private LinearLayout box(LinearLayout parent,int top,int color,int pad) {
        LinearLayout b=add(parent,new LinearLayout(this),top);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(dp(pad),dp(pad),dp(pad),dp(pad));
        b.setBackground(shape(color,20)); return b;
    }
    private Button button(LinearLayout parent,String label,int bg,int fg,Runnable run) {
        Button b=add(parent,new Button(this),12);
        b.setText(label); b.setTextSize(16); b.setAllCaps(false); b.setLetterSpacing(0); b.setTextColor(fg);
        b.setMinHeight(dp(52)); b.setPadding(dp(12),dp(8),dp(12),dp(8)); b.setBackground(shape(bg,27));
        b.setOnClickListener(v->run.run()); return b;
    }
    private RadioButton pair(LinearLayout parent,String primary,String alternative) {
        RadioGroup group=add(parent,new RadioGroup(this),2);
        group.setOrientation(RadioGroup.HORIZONTAL);
        for(String label:List.of(primary,alternative)) {
            RadioButton item=new RadioButton(this);
            item.setId(View.generateViewId()); item.setText(label); item.setTextColor(INK); item.setTextSize(15);
            item.setMinHeight(dp(48)); group.addView(item,new RadioGroup.LayoutParams(0,-2,1));
        }
        RadioButton first=(RadioButton)group.getChildAt(0);
        group.check(first.getId()); return first;
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        ScrollView scroll=new ScrollView(this); scroll.setBackgroundColor(PAPER);
        scroll.setOnApplyWindowInsetsListener((view,insets)->{
            Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            view.setPadding(i.left,i.top,i.right,i.bottom);
            return insets;
        });
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22),dp(22),dp(22),dp(32)); scroll.addView(root);
        keys=new Backup(this);
        TextView title=text(root,"Index Key",35,INK,true,0);
        title.setLetterSpacing(-0.045f);
        text(root,"One tap on your Index 01 to play or pause",16,MUTED,false,2);
        LinearLayout panel=box(root,20,INK,19);
        status=text(panel,"Ready to start",21,LIME,true,0);
        summary=text(panel,"",15,Color.WHITE,false,6);
        counts=text(panel,"",14,0xffc3d6cd,false,10);
        enable=button(panel,"Start listening",LIME,INK,this::confirm);
        preview=button(panel,"Test without playback",0xff254640,Color.WHITE,()->launch(Listener.Session.PREVIEW));
        stop=button(panel,"Stop listening",Color.WHITE,INK,()->{ if(binder!=null) binder.stop(); });
        stop.setVisibility(View.GONE);
        choices=box(root,16,Color.WHITE,17);
        text(choices,"Player",17,INK,true,0);
        RadioButton system=pair(choices,"Android","Absorb");
        books=(RadioButton)((RadioGroup)system.getParent()).getChildAt(1);
        text(choices,"Gesture",17,INK,true,10);
        RadioButton first=pair(choices,"First press","Short click");
        shortMode=(RadioButton)((RadioGroup)first.getParent()).getChildAt(1);
        advice=text(choices,"",14,MUTED,false,3);
        direct=add(choices,new CheckBox(this),6);
        direct.setText("Direct mode  ·  requires setup");
        direct.setTextColor(INK);
        direct.setMinHeight(dp(48));
        Listener.Session preferred=Startup.preferred(this);
        if(saved!=null) {
            pending=Listener.Session.parse(saved.getString("pending")).orElse(null);
            preferred=Listener.Session.parse(saved.getString("selected")).orElse(preferred);
        }
        if(preferred.books()) books.setChecked(true);
        if(preferred.shortClick()) shortMode.setChecked(true);
        direct.setChecked(preferred.direct());
        shortMode.setOnCheckedChangeListener((b,on)->{
            if(on) direct.setChecked(false);
            describe();
        });
        direct.setOnCheckedChangeListener((b,on)->describe());
        describe();
        foot=text(root,"",15,MUTED,false,16);
        button(root,"Setup and restore",0xffe2ebe0,INK,this::guide);
        backup=button(root,"Optional Pebble backup",0xffe2ebe0,INK,keys::open);
        setContentView(scroll);
    }
    private void describe() {
        direct.setVisibility(shortMode.isChecked()?View.GONE:View.VISIBLE);
        advice.setText(shortMode.isChecked()?
            "Wait for release and a short quiet period. Better for voice holds, but easier to miss a tap.":
            direct.isChecked()?"Fast taps with delayed Pebble sync. Holds can also toggle audio. Read Setup and restore first.":
            "Respond immediately. A voice hold can also toggle audio.");
    }
    private void guide() {
        new AlertDialog.Builder(this).setTitle("Setup and restore")
            .setMessage("Pair one Index in Pebble. Set Click, Double click and Triple click to Nothing unless you configured the signed backup for Click. Start audio once in your player.\n\nMissing fast taps? Direct needs a one-time computer setup. It pauses scanning for all Pebble devices. Stop and uninstall cannot reverse that change. Run the restore command in the guide, then restore the ring’s Input device switch.")
            .setPositiveButton("Open guide",(d,w)->open(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://github.com/EtienneBBeaulac/index-key/releases/tag/v0.1.0"))))
            .setNeutralButton("Bluetooth",(d,w)->open(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)))
            .setNegativeButton("App settings",(d,w)->settings()).show();
    }
    private void open(Intent i) {
        try { startActivity(i); }
        catch(ActivityNotFoundException ex) { Toast.makeText(this,"No app can open this link",Toast.LENGTH_LONG).show(); }
    }
    private void settings() {
        open(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));
    }
    private void render(Listener.ViewState state) {
        var session=state.session();
        boolean stopped=session==null;
        boolean testing=session==Listener.Session.PREVIEW;
        boolean armed=stopped && Startup.armed(this).isPresent();
        status.setText(stopped?(armed?"Direct restart enabled":"Ready to start"):session.label);
        summary.setText(state.note());
        counts.setVisibility(!stopped || state.packets()>0?View.VISIBLE:View.GONE);
        counts.setText("First signals   "+state.fast()+"     Short clicks   "+state.shortClicks()+
            (testing?"":"\nPlayback requests   "+state.commands())+
            (state.backup()==ClickServer.Status.OFF?"":"\n"+switch(state.backup()) {
                case LISTENING -> "Local backup on";
                case TEST_OK -> "Pebble test received";
                case REJECTED -> "Check Pebble signing settings";
                case UNAVAILABLE -> "Local backup unavailable";
                case OFF -> "";
            }+"     Recovered   "+state.recovered()));
        preview.setVisibility(stopped && !armed?View.VISIBLE:View.GONE);
        stop.setText(armed?"Disable automatic restart":"Stop listening");
        stop.setVisibility(stopped && !armed?View.GONE:View.VISIBLE);
        enable.setVisibility(stopped || (testing && state.scan()==Listener.Scan.LISTENING)?View.VISIBLE:View.GONE);
        backup.setVisibility(stopped?View.VISIBLE:View.GONE);
        backup.setText(keys.enabled()?"Manage Pebble backup":"Optional Pebble backup");
        choices.setVisibility(stopped || testing?View.VISIBLE:View.GONE);
        foot.setText(armed?"Start Direct again or disable automatic restart. Restore Pebble scanning separately.":
            stopped?"For a silent check, tap Test without playback. Lock the screen and try three single clicks one second apart.":
            testing?"Index Key won’t send playback commands. Check the counts after three single clicks. Pebble can still run its own actions.":
            session.direct()?"Direct reconnects after 3.7 seconds of quiet. Stop cancels automatic restart. Use the restore guide to undo changes to Pebble scanning.":
            "Listening with the screen locked uses battery. Stop here or from the notification. Open Index Key again after reboot.");
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if(pending!=null) out.putString("pending",pending.name());
        out.putString("selected",selection().name());
    }
    private Listener.Session selection() {
        return books.isChecked()?
            (shortMode.isChecked()?Listener.Session.BOOK_SHORT:direct.isChecked()?Listener.Session.BOOK_DIRECT:Listener.Session.BOOK_FAST):
            (shortMode.isChecked()?Listener.Session.MEDIA_SHORT:direct.isChecked()?Listener.Session.MEDIA_DIRECT:Listener.Session.MEDIA_FAST);
    }
    private void confirm() {
        Listener.Session session=selection();
        String click=keys.enabled() && session.usesBackup()?"Keep the signed webhook on Click. Set Double and Triple click to Nothing.":
            "Set Click, Double click and Triple click to Nothing in Pebble to avoid duplicate commands.";
        String gesture=session.shortClick()?"Try one short click. Leave the hold actions for voice.":
            "Holds can toggle audio. A missed click can trigger on return to range.";
        if(session.direct()) gesture+="\n\nDirect connects briefly after taps and restarts on reboot. The computer step pauses scanning for all Pebble devices until you restore it, even after uninstall. Voice sync can be delayed.";
        new AlertDialog.Builder(this).setTitle(session.label)
            .setMessage(click+"\n\n"+gesture+"\n\nPlayback uses the current output, including the speaker. Bluetooth scanning uses battery.")
            .setNegativeButton("Cancel",null).setPositiveButton("Start",(d,w)->launch(session)).show();
    }
    private boolean allowed(String permission) { return checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED; }
    private void launch(Listener.Session session) {
        List<String> missing=new ArrayList<>();
        for(String permission:List.of(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.POST_NOTIFICATIONS))
            if(!allowed(permission)) missing.add(permission);
        if(!missing.isEmpty()) { pending=session; requestPermissions(missing.toArray(new String[0]),7); return; }
        listen(session);
    }
    private void listen(Listener.Session session) {
        try {startForegroundService(new Intent(this,Listener.class).setAction(session.name()));}
        catch(SecurityException|IllegalStateException ex){summary.setText("Check Nearby devices and Bluetooth, then try again.");}
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(code,permissions,results);
        if(pending==null || code!=7) return;
        Listener.Session session=pending; pending=null;
        if(allowed(Manifest.permission.BLUETOOTH_SCAN) && allowed(Manifest.permission.BLUETOOTH_CONNECT)) listen(session);
        else new AlertDialog.Builder(this).setTitle("Allow Nearby devices")
            .setMessage("Index Key needs Bluetooth access to recognize your paired ring. You can grant it in app settings.")
            .setPositiveButton("App settings",(d,w)->settings()).setNegativeButton("Cancel",null).show();
    }
    @Override protected void onStart() {
        super.onStart(); bindService(new Intent(this,Listener.class),connection,BIND_AUTO_CREATE);
    }
    @Override protected void onStop() {
        if(binder!=null) binder.unwatch();
        binder=null;
        unbindService(connection); super.onStop();
    }
}
