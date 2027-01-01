package io.github.etiennebbeaulac.indexkey;
import android.app.Activity;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.os.*;
import android.util.Log;
import android.widget.TextView;
import java.util.*;

public final class Lab extends Activity {
    private BluetoothAdapter bt;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final String tag="IndexLab";
    private final String deviceName="Pebble Index LAB";
    private final AdvertiseCallback callback=new AdvertiseCallback(){
        @Override public void onStartFailure(int reason){ Log.e(tag,"Advertising error "+reason); }
    };
    private final ScanCallback search=new ScanCallback(){
        @Override public void onScanResult(int type,ScanResult result) {
            if(result.getScanRecord()==null || !deviceName.equals(result.getScanRecord().getDeviceName())) return;
            Log.i(tag,"Found test radio, pairing");
            bt.getBluetoothLeScanner().stopScan(this);
            result.getDevice().createBond();
        }
        @Override public void onScanFailed(int reason){ Log.e(tag,"Scan error "+reason); }
    };
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if(!Build.MODEL.startsWith("sdk_gphone") || !Build.HARDWARE.startsWith("ranchu")) {finish(); return;}
        TextView label=new TextView(this);
        label.setText("Index Key Bluetooth test fixture"); setContentView(label);
        bt=getSystemService(BluetoothManager.class).getAdapter();
        run(getIntent());
    }
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if(bt!=null) run(i);
    }
    private void run(Intent i) {
        handler.removeCallbacksAndMessages(null);
        Log.i(tag,"Mode "+i.getAction());
        switch(i.getAction()) {
            case "buffer", "normal", "late", "speaker" -> getSharedPreferences("lab",MODE_PRIVATE)
                .edit().putString("behavior",i.getAction()).apply();
            case "player" -> startService(new Intent(this,Reader.class));
            case "remote" -> {
                bt.setName(deviceName);
                handler.postDelayed(()->advertise(0,0,true),900);
            }
            case "pair" -> bt.getBluetoothLeScanner().startScan(search);
            case "idle" -> {
                int count=i.getIntExtra("n",0);
                if(count<0 || count>255) throw new IllegalArgumentException();
                advertise(count,0,false);
                handler.postDelayed(()->bt.getBluetoothLeAdvertiser().stopAdvertising(callback),1800);
            }
            case "burst", "releases", "direct" -> {
                // Withhold every other press. Delay its release report to stress rearming.
                int base=253;
                advertise(base,0,false);
                for(int j=0;j<6;j++){
                    int start=base+j;
                    int t=(j+1)*1000;
                    if(j%2==1 && "burst".equals(i.getAction()))handler.postDelayed(()->advertise(start,32,false),t);
                    handler.postDelayed(()->advertise(start+1,0,false),t+(j%2==0?330:110));
                }
                handler.postDelayed(()->bt.getBluetoothLeAdvertiser().stopAdvertising(callback),"direct".equals(i.getAction())?13500:7000);
            }
            case "replay" -> {
                int n=i.getIntExtra("n",15);
                int t=0;
                String pattern=i.getStringExtra("pattern");
                for(String word:pattern.split(",")){
                    int ms=Integer.parseInt(word);
                    if(ms<20 || ms>5000) throw new IllegalArgumentException();
                    int start=n++;
                    handler.postDelayed(()->advertise(start,32,false),t);
                    handler.postDelayed(()->advertise(start+1,0,false),t+ms);
                    t+=ms+1400;
                }
                handler.postDelayed(()->bt.getBluetoothLeAdvertiser().stopAdvertising(callback),t);
            }
            case "stop" -> { bt.getBluetoothLeAdvertiser().stopAdvertising(callback); finish(); }
        }
    }
    private void advertise(int n,int flags,boolean name) {
        var sender=bt.getBluetoothLeAdvertiser();
        sender.stopAdvertising(callback);
        AdvertiseSettings settings=new AdvertiseSettings.Builder().setConnectable(true)
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY).build();
        AdvertiseData.Builder packet=new AdvertiseData.Builder().setIncludeDeviceName(name);
        if(!name) packet.addManufacturerData(Radio.COMPANY,new byte[]{23,18,7,19,(byte)n,(byte)flags})
            .addServiceUuid(ParcelUuid.fromString("607b5c9b-3700-4e94-f44a-2df900bcb0c3"));
        Log.i(tag,"Send "+n+" "+flags);
        sender.startAdvertising(settings,packet.build(),callback);
    }
}
