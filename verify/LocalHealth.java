package io.github.etiennebbeaulac.indexkey;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Tests the installed listener without exporting its key. Only a test event can be constructed. */
final class LocalHealth {
    static boolean check(Context context) throws IOException, java.security.GeneralSecurityException {
        String key=context.getSharedPreferences(ClickServer.STORE,0).getString(ClickServer.KEY,"");
        if(key.isEmpty()) return false;
        long now=System.currentTimeMillis();
        String delivery=UUID.randomUUID().toString();
        String body="{\"event\":\"button\",\"client\":\"ring\",\"clicks\":1,\"gesture\":\"click\",\"pressedAt\":"+now+",\"test\":true}";
        String signed="v1\n"+now/1000+"\n"+delivery+"\ntest-event\n1\n"+body;
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
        String signature=HexFormat.of().formatHex(mac.doFinal(signed.getBytes(StandardCharsets.UTF_8)));
        String request="POST "+ClickServer.PATH+" HTTP/1.1\r\nHost: 127.0.0.1\r\nX-Index-Trigger: test-event\r\n"+
            "X-Index-Webhook-Version: 1\r\nX-Index-Test: true\r\nX-Index-Delivery: "+delivery+
            "\r\nX-Index-Timestamp: "+now/1000+"\r\nX-Index-Signature: "+signature+
            "\r\nContent-Length: "+body.length()+"\r\nConnection: close\r\n\r\n"+body;
        try(Socket socket=new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1",ClickServer.PORT),1000);
            socket.setSoTimeout(1200);
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            return "HTTP/1.1 200 OK".equals(new BufferedReader(new InputStreamReader(
                socket.getInputStream(),StandardCharsets.US_ASCII)).readLine());
        }
    }
}
