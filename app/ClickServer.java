package io.github.etiennebbeaulac.indexkey;

import android.content.Context;
import android.os.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Private IPv4 loopback receiver. No outgoing connections, URLs, recordings or request logs. */
final class ClickServer {
    static final int PORT=29483;
    static final String PATH="/index-click";
    static final String STORE="clicks", KEY="signing";
    enum Status { OFF, LISTENING, TEST_OK, REJECTED, UNAVAILABLE }
    interface Sink {
        void status(Status status);
        void event(Reconcile.Receipt receipt);
    }
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Sink sink;
    private final String key;
    private volatile ServerSocket listener;
    private volatile boolean closed;
    ClickServer(Context context,Sink sink) {
        this.sink=sink;
        key=context.getSharedPreferences(STORE,0).getString(KEY,"");
    }
    void start(){
        if(!key.isEmpty()) new Thread(this::run,"Index click receiver").start();
    }
    void close() {
        closed=true;
        ServerSocket socket=listener;
        if(socket!=null) try {socket.close();} catch(IOException ignored) {}
    }
    private void update(Status status) {
        main.post(()->{if(!closed)sink.status(status);});
    }
    private void run(){
        try(ServerSocket server=new ServerSocket()) {
            listener=server;
            if(closed) return;
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),PORT),6);
            update(Status.LISTENING);
            while(!closed) {
                try(Socket socket=server.accept()) {
                    socket.setSoTimeout(1200);
                    boolean accepted=receive(new BufferedInputStream(socket.getInputStream()));
                    if(!accepted) update(Status.REJECTED);
                    String response="HTTP/1.1 "+(accepted?"200 OK":"400 Bad Request")+
                        "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
                    socket.getOutputStream().write(response.getBytes(StandardCharsets.US_ASCII));
                } catch(SocketTimeoutException|EOFException ignored) {
                    // A partial request cannot become a command.
                } catch(IOException ex) {
                    if(server.isClosed()) break;
                }
            }
        } catch(IOException|SecurityException ex) { if(!closed)update(Status.UNAVAILABLE); }
    }
    private boolean receive(InputStream in) throws IOException {
        long deadline=SystemClock.elapsedRealtime()+1500;
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        int end=0;
        while(end!=0x0d0a0d0a) {
            if(buffer.size()>=8192 || SystemClock.elapsedRealtime()>deadline) return false;
            int b=in.read();
            if(b<0) return false;
            buffer.write(b);
            end=(end<<8)|b;
        }
        String[] lines=buffer.toString("US-ASCII").split("\r\n");
        if(lines.length<2 || !lines[0].equals("POST "+PATH+" HTTP/1.1")) return false;
        Map<String,String> headers=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for(int i=1;i<lines.length;i++){
            int pos=lines[i].indexOf(':');
            if(pos<1) return false;
            String name=lines[i].substring(0,pos).trim();
            if(headers.put(name,lines[i].substring(pos+1).trim())!=null &&
               (name.startsWith("X-") || name.toLowerCase(Locale.ROOT).startsWith("x-index-") ||
                name.equalsIgnoreCase("Content-Length"))) return false;
        }
        String length=headers.getOrDefault("Content-Length","");
        if(!length.matches("[1-9][0-9]{0,3}") || Integer.parseInt(length)>4096 ||
           headers.containsKey("Transfer-Encoding") || !"1".equals(headers.get("X-Index-Webhook-Version"))) return false;
        byte[] bytes=new byte[Integer.parseInt(length)];
        for(int i=0;i<bytes.length;) {
            if(SystemClock.elapsedRealtime()>deadline) return false;
            int got=in.read(bytes,i,bytes.length-i);
            if(got<=0) return false;
            i+=got;
        }
        String ts=headers.getOrDefault("X-Index-Timestamp","");
        String delivery=headers.getOrDefault("X-Index-Delivery","");
        String signature=headers.getOrDefault("X-Index-Signature","");
        String trigger=headers.getOrDefault("X-Index-Trigger","");
        boolean test="true".equals(headers.get("X-Index-Test"));
        if(!trigger.equals(test?"test-event":"click") || !ts.matches("[0-9]{10}") ||
            Math.abs(System.currentTimeMillis()/1000-Long.parseLong(ts))>15 ||
            !signature.matches("[a-f0-9]{64}") || !delivery.matches("[a-fA-F0-9-]{36}")) return false;
        try {
            UUID id=UUID.fromString(delivery);
            String prefix="v1\n"+ts+"\n"+delivery+"\n"+trigger+"\n"+(test?"1":"0")+"\n";
            Mac mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            mac.update(prefix.getBytes(StandardCharsets.UTF_8));
            if(!MessageDigest.isEqual(mac.doFinal(bytes),HexFormat.of().parseHex(signature))) return false;
            JSONObject data=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
            if(!"button".equals(data.optString("event")) || !"click".equals(data.optString("gesture")) ||
               !"ring".equals(data.optString("client")) || data.optInt("clicks")!=1 ||
               data.optBoolean("test",false)!=test) return false;
            if(test) {update(Status.TEST_OK);return true;}
            long wall=data.getLong("pressedAt");
            if(wall<=0) return false;
            main.post(()->{
                if(closed)return;
                long now=SystemClock.elapsedRealtime();
                sink.event(new Reconcile.Receipt(id,now+(wall-System.currentTimeMillis()),now));
            });
            return true;
        } catch(JSONException|GeneralSecurityException|IllegalArgumentException ex) {return false;}
    }
}
