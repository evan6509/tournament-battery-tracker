package com.evan.batterydirect;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Base64;
import javax.crypto.*;
import javax.crypto.spec.*;

final class Protocol {
    static final int READ_MAGIC=0x56424131;
    static final String TYPE="_vexbattery._tcp.";
    static final SecureRandom random=new SecureRandom();
    static String newKey(){byte[] b=new byte[12];random.nextBytes(b);return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
    // Only a manually shared event code may be shorter than a generated private credential.
    static boolean valid(String k){return k!=null&&k.matches("[A-Za-z0-9_-]{16}");}
    static boolean validEvent(String k){return k!=null&&k.matches("[A-Za-z0-9_-]{6,16}");}
    static byte[] nonce(){byte[] b=new byte[12];random.nextBytes(b);return b;}
    static String group(String k){
        try{
            byte[] hash=MessageDigest.getInstance("SHA-256").digest(("vexbattery discovery "+k).getBytes(StandardCharsets.UTF_8));
            return "vbat-"+Base64.getUrlEncoder().withoutPadding().encodeToString(hash).substring(0,10)+"-";
        }catch(GeneralSecurityException e){throw new IllegalStateException(e);}
    }
    static Cipher cipher(int mode,String key,byte[] iv,byte[] request) throws GeneralSecurityException{
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(("vexbattery protocol "+key).getBytes(StandardCharsets.UTF_8));
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode,new SecretKeySpec(digest,"AES"),new GCMParameterSpec(128,iv));
        c.updateAAD(request);return c;
    }
    static final class Reading {
        final int slot,level,delta;
        final boolean plugged;
        final String label;
        Reading(int s,int l,boolean p,String n,int d){slot=s;level=l;plugged=p;label=n;delta=d;}
    }
    static void writeReading(DataOutputStream body,Reading r) throws IOException{
        body.writeByte(r.slot);body.writeByte(r.level);body.writeBoolean(r.plugged);body.writeUTF(r.label);body.writeByte(r.delta);
    }
    static Reading readReading(DataInputStream body) throws IOException{
        int slot=body.readUnsignedByte(),level=body.readUnsignedByte();boolean plugged=body.readBoolean();String label=body.readUTF();
        int delta=body.readByte();
        if(slot<1||slot>16||level>100||label.length()>48||delta < -100||delta>101)throw new IOException("Invalid battery reading");
        return new Reading(slot,level,plugged,label,delta);
    }
    // Hand each message to TCP whole. In pieces, the kernel holds back everything after
    // the first until the other device acknowledges it, which it may delay by 40 ms.
    static void writeHello(DataOutputStream out,int magic,byte[] challenge) throws IOException{
        out.write(ByteBuffer.allocate(4+challenge.length).putInt(magic).put(challenge).array());out.flush();
    }
    static void writeFrame(DataOutputStream out,String key,byte[] context,byte[] payload) throws Exception{
        byte[] iv=nonce(), encrypted=cipher(Cipher.ENCRYPT_MODE,key,iv,context).doFinal(payload);
        out.write(ByteBuffer.allocate(iv.length+2+encrypted.length)
            .put(iv).putShort((short)encrypted.length).put(encrypted).array());out.flush();
    }
    static byte[] readFrame(DataInputStream in,String key,byte[] context) throws Exception{
        byte[] iv=new byte[12];in.readFully(iv);int n=in.readUnsignedShort();
        if(n<16||n>512)throw new IOException("Invalid response size");
        byte[] ct=new byte[n];in.readFully(ct);
        return cipher(Cipher.DECRYPT_MODE,key,iv,context).doFinal(ct);
    }
    static void reply(Socket s,String key,Reading r) throws Exception{
        s.setSoTimeout(1200);
        DataInputStream in=new DataInputStream(s.getInputStream());
        if(in.readInt()==READ_MAGIC)replyReading(in,new DataOutputStream(s.getOutputStream()),key,r);
    }
    static void replyReading(DataInputStream in,DataOutputStream out,String key,Reading r) throws Exception{
        byte[] challenge=new byte[12];in.readFully(challenge);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        writeReading(new DataOutputStream(bytes),r);
        writeFrame(out,key,challenge,bytes.toByteArray());
    }
    static Socket connect(InetAddress addr,int port) throws IOException{
        if(!(addr.isSiteLocalAddress()||addr.isLinkLocalAddress()||addr.isLoopbackAddress()||
                (addr instanceof Inet6Address && (addr.getAddress()[0]&0xfe)==0xfc)))throw new IOException("Not a local address");
        Socket s=new Socket();
        try {
            s.connect(new InetSocketAddress(addr,port),1300);s.setSoTimeout(1500);return s;
        } catch(IOException | RuntimeException e) {s.close();throw e;}
    }
    static Reading read(InetAddress addr,int port,String key) throws Exception{
        try(Socket s=connect(addr,port)){
            DataOutputStream out=new DataOutputStream(s.getOutputStream());
            byte[] challenge=nonce();writeHello(out,READ_MAGIC,challenge);
            DataInputStream in=new DataInputStream(s.getInputStream());
            DataInputStream body=new DataInputStream(new ByteArrayInputStream(readFrame(in,key,challenge)));
            Reading r=readReading(body);
            if(body.available()!=0)throw new IOException("Invalid battery reading");
            return r;
        }
    }
}
