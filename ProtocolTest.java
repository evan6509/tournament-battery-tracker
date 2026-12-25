package com.evan.batterydirect;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.AEADBadTagException;

public class ProtocolTest {
    /** Records each write that would become its own TCP segment. */
    private static final class Segments extends OutputStream {
        final List<byte[]> writes=new ArrayList<>();
        @Override public void write(int b){writes.add(new byte[]{(byte)b});}
        @Override public void write(byte[] b,int from,int n){writes.add(Arrays.copyOfRange(b,from,from+n));}
    }

    // A message split over several small writes waits for the other side's delayed
    // ACK (about 40 ms) before its tail is sent, on every single poll.
    private static void messagesAreSentInOneWrite(String key) throws Exception{
        byte[] nonce=Protocol.nonce(), payload={7,1};
        Segments hello=new Segments();
        Protocol.writeHello(new DataOutputStream(hello),AwakeProtocol.TRANSPORT_MAGIC,nonce);
        if(hello.writes.size()!=1)throw new AssertionError("greeting used "+hello.writes.size()+" writes");
        DataInputStream greeting=new DataInputStream(new ByteArrayInputStream(hello.writes.get(0)));
        byte[] sent=new byte[12];
        if(greeting.readInt()!=AwakeProtocol.TRANSPORT_MAGIC)throw new AssertionError("greeting magic");
        greeting.readFully(sent);
        if(!Arrays.equals(sent,nonce)||greeting.available()!=0)throw new AssertionError("greeting wire format");

        Segments frame=new Segments();
        Protocol.writeFrame(new DataOutputStream(frame),key,nonce,payload);
        if(frame.writes.size()!=1)throw new AssertionError("frame used "+frame.writes.size()+" writes");
        // Released wire format: 12-byte IV, 2-byte length, ciphertext and 16-byte tag.
        byte[] wire=frame.writes.get(0);
        if(wire.length!=12+2+payload.length+16||wire[12]!=0||wire[13]!=payload.length+16)
            throw new AssertionError("frame wire format");
        if(!Arrays.equals(Protocol.readFrame(new DataInputStream(new ByteArrayInputStream(wire)),key,nonce),payload))
            throw new AssertionError("frame round trip");
    }

    public static void main(String[] args)throws Exception{
        String key=Protocol.newKey(), other=Protocol.newKey();
        if(!Protocol.valid(key)||Protocol.group(key).equals(Protocol.group(other)))throw new AssertionError("event code");
        messagesAreSentInOneWrite(key);
        InetAddress local=InetAddress.getByName("127.0.0.1");
        ExecutorService ex=Executors.newFixedThreadPool(8);
        List<ServerSocket> sockets=new ArrayList<>();
        try{
            for(int i=1;i<=16;i++)sockets.add(new ServerSocket(0,4,local));
            List<Future<?>> servers=new ArrayList<>();
            for(int i=1;i<=16;i++){
                final int slot=i;
                final ServerSocket server=sockets.get(i-1);
                servers.add(ex.submit(()->{try(Socket c=server.accept()){
                   Protocol.reply(c,key,new Protocol.Reading(slot,slot*5,slot%2==0,"Field "+slot,-3));
                }catch(Exception e){throw new RuntimeException(e);}}));
                Protocol.Reading r=Protocol.read(local,server.getLocalPort(),key);
                if(r.slot!=slot||r.level!=slot*5||r.plugged!=(slot%2==0)||!r.label.equals("Field "+slot)||r.delta!=-3)
                    throw new AssertionError("wrong reading");
            }
            for(Future<?> f:servers)f.get();
            Future<?> last=ex.submit(()->{try(Socket c=sockets.get(0).accept()){
                Protocol.reply(c,key,new Protocol.Reading(1,25,false,"Tablet 1",101));
            }catch(Exception e){throw new RuntimeException(e);}});
            try{Protocol.read(local,sockets.get(0).getLocalPort(),other);throw new AssertionError("wrong key accepted");}
            catch(AEADBadTagException expected){}
            last.get();
        }finally{
            for(ServerSocket s:sockets)s.close();ex.shutdownNow();
        }
        System.out.println("PASS: 16 independent tablet responders, sample data matches, and wrong event code is rejected.");
    }
}
