package com.evan.batterydirect;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Base64;
import javax.crypto.*;
import javax.crypto.spec.*;

final class Protocol {
    static final String TYPE="_vexbattery._tcp.";
    static final SecureRandom random=new SecureRandom();
    static String newKey(){byte[] b=new byte[12];random.nextBytes(b);return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
    static boolean valid(String k){return k.matches("[A-Za-z0-9_-]{16}");}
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
    static void reply(Socket s,String key,Reading r) throws Exception{
        s.setSoTimeout(1200);
        DataInputStream in=new DataInputStream(s.getInputStream());byte[] challenge=new byte[12];
        if(in.readInt()!=0x56424131) return;
        in.readFully(challenge);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        DataOutputStream body=new DataOutputStream(bytes);
        body.writeByte(r.slot);body.writeByte(r.level);body.writeBoolean(r.plugged);body.writeUTF(r.label);body.writeByte(r.delta);
        byte[] iv=nonce(), cipher=cipher(Cipher.ENCRYPT_MODE,key,iv,challenge).doFinal(bytes.toByteArray());
        DataOutputStream out=new DataOutputStream(s.getOutputStream());
        out.write(iv);out.writeShort(cipher.length);out.write(cipher);out.flush();
    }
    static Reading read(InetAddress addr,int port,String key) throws Exception{
        if(!(addr.isSiteLocalAddress()||addr.isLinkLocalAddress()||addr.isLoopbackAddress()||
                (addr instanceof Inet6Address && (addr.getAddress()[0]&0xfe)==0xfc)))throw new IOException("Not a local address");
        try(Socket s=new Socket()){
            s.connect(new InetSocketAddress(addr,port),1300);s.setSoTimeout(1500);
            DataOutputStream out=new DataOutputStream(s.getOutputStream());
            byte[] challenge=nonce();out.writeInt(0x56424131);out.write(challenge);out.flush();
            DataInputStream in=new DataInputStream(s.getInputStream());
            byte[] iv=new byte[12];in.readFully(iv);int n=in.readUnsignedShort();
            if(n<16||n>512)throw new IOException("Invalid response size");
            byte[] ct=new byte[n];in.readFully(ct);
            DataInputStream body=new DataInputStream(new ByteArrayInputStream(cipher(Cipher.DECRYPT_MODE,key,iv,challenge).doFinal(ct)));
            int slot=body.readUnsignedByte(),level=body.readUnsignedByte();boolean plugged=body.readBoolean();String label=body.readUTF();
            int delta=body.readByte();
            if(slot<1||slot>16||level>100||label.length()>48||delta < -100||delta>101||body.available()!=0)throw new IOException("Invalid battery reading");
            return new Reading(slot,level,plugged,label,delta);
        }
    }
}
