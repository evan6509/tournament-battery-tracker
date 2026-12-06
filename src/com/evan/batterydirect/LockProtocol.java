package com.evan.batterydirect;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.util.function.IntSupplier;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/** One QR-key authenticated screen-lock request, bound to a slot and a fresh tablet challenge. */
final class LockProtocol {
    static final int MAGIC=0x56424133;
    static final String TXT="lock";
    static final int ACCEPTED=0, OPT_IN=1, NO_CREDENTIAL=2, UNAVAILABLE=3;

    // Bind Android's pending consent to the exact QR route without putting the key in saved UI state.
    static String consentFingerprint(String route){
        if(route.isEmpty())return "";
        try{
            byte[] digest=MessageDigest.getInstance("SHA-256")
                .digest(("vexbattery lock consent "+route).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        }catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }

    private static byte[] context(int direction,byte[] client,byte[] tablet){
        byte[] aad=new byte[25];
        // Distinct from Stay awake's AAD so a frame cannot cross protocols.
        aad[0]=(byte)direction;
        System.arraycopy(client,0,aad,1,12);
        System.arraycopy(tablet,0,aad,13,12);
        return aad;
    }
    static int request(InetAddress address,int port,String key,int slot) throws Exception{
        try(Socket socket=Protocol.connect(address,port)){
            DataInputStream in=new DataInputStream(socket.getInputStream());
            DataOutputStream out=new DataOutputStream(socket.getOutputStream());
            byte[] client=Protocol.nonce(),tablet=new byte[12];
            out.writeInt(MAGIC);out.write(client);out.flush();
            in.readFully(tablet);
            Protocol.writeFrame(out,key,context(3,client,tablet),new byte[]{(byte)slot});
            byte[] result=Protocol.readFrame(in,key,context(4,client,tablet));
            if(result.length!=2||result[0]!=slot||result[1]<ACCEPTED||result[1]>UNAVAILABLE)
                throw new IOException("Invalid lock response");
            return result[1];
        }
    }
    static void reply(DataInputStream in,DataOutputStream out,String key,int slot,
                      IntSupplier lock) throws Exception{
        byte[] client=new byte[12],tablet=Protocol.nonce();
        in.readFully(client);out.write(tablet);out.flush();
        byte[] request=Protocol.readFrame(in,key,context(3,client,tablet));
        if(request.length!=1||request[0]!=slot)return;
        int status=lock.getAsInt();
        Protocol.writeFrame(out,key,context(4,client,tablet),new byte[]{(byte)slot,(byte)status});
    }
}
