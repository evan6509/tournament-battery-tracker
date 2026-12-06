package com.evan.batterydirect;

import java.io.*;
import java.net.*;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntSupplier;

public final class LockProtocolTest {
    private static final String KEY="0123456789ABCDEF";
    private static final InetAddress LOCAL=InetAddress.getLoopbackAddress();
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}

    private static final class Server implements AutoCloseable {
        final ServerSocket socket=new ServerSocket(0,1,LOCAL);
        final ExecutorService worker=Executors.newSingleThreadExecutor();
        final Future<?> result;
        Server(IntSupplier action) throws IOException {
            result=worker.submit(()->{
                try(Socket peer=socket.accept()){
                    peer.setSoTimeout(1500);
                    DataInputStream in=new DataInputStream(peer.getInputStream());
                    if(in.readInt()==LockProtocol.MAGIC)
                        LockProtocol.reply(in,new DataOutputStream(peer.getOutputStream()),KEY,5,action);
                }catch(GeneralSecurityException expected){
                    // Invalid credential or old replay is rejected.
                }catch(Exception e){throw new RuntimeException(e);}
            });
        }
        int port(){return socket.getLocalPort();}
        @Override public void close() throws Exception {
            socket.close();
            try{result.get(2,TimeUnit.SECONDS);}finally{worker.shutdownNow();}
        }
    }

    public static void main(String[] args) throws Exception {
        String consent=LockProtocol.consentFingerprint("5:"+KEY);
        check(!consent.contains(KEY)&&consent.equals(LockProtocol.consentFingerprint("5:"+KEY)),
            "saved consent is a stable fingerprint and does not include the QR key");
        check(!consent.equals(LockProtocol.consentFingerprint("6:"+KEY))&&
              !consent.equals(LockProtocol.consentFingerprint("5:0123456789ABCDEZ"))&&
              !consent.equals(LockProtocol.consentFingerprint("")),
            "consent is invalidated when the QR route changes or disappears");
        AtomicInteger actionCount=new AtomicInteger();
        IntSupplier apply=()->{actionCount.incrementAndGet();return LockProtocol.ACCEPTED;};
        try(Server server=new Server(apply)){
            check(LockProtocol.request(LOCAL,server.port(),KEY,5)==LockProtocol.ACCEPTED,"authenticated lock");
        }
        try(Server server=new Server(()->LockProtocol.OPT_IN)){
            check(LockProtocol.request(LOCAL,server.port(),KEY,5)==LockProtocol.OPT_IN,"disabled lock status");
        }
        try(Server server=new Server(()->LockProtocol.NO_CREDENTIAL)){
            check(LockProtocol.request(LOCAL,server.port(),KEY,5)==LockProtocol.NO_CREDENTIAL,"no credential status");
        }
        try(Server server=new Server(apply)){
            try{LockProtocol.request(LOCAL,server.port(),KEY,6);throw new AssertionError("Wrong slot accepted");}
            catch(EOFException expected){}
        }
        try(Server server=new Server(apply)){
            try{LockProtocol.request(LOCAL,server.port(),"0123456789ABCDEZ",5);throw new AssertionError("Wrong key accepted");}
            catch(EOFException expected){}
        }

        byte[] originalFrame;
        byte[] client=Protocol.nonce(),tablet=new byte[12];
        try(Server server=new Server(apply);Socket connection=Protocol.connect(LOCAL,server.port())){
            DataInputStream in=new DataInputStream(connection.getInputStream());
            DataOutputStream out=new DataOutputStream(connection.getOutputStream());
            out.writeInt(LockProtocol.MAGIC);out.write(client);out.flush();
            in.readFully(tablet);
            byte[] context=new byte[25];
            context[0]=3;
            System.arraycopy(client,0,context,1,12);
            System.arraycopy(tablet,0,context,13,12);
            ByteArrayOutputStream frame=new ByteArrayOutputStream();
            Protocol.writeFrame(new DataOutputStream(frame),KEY,context,new byte[]{5});
            originalFrame=frame.toByteArray();
            out.write(originalFrame);out.flush();
            context[0]=4;
            check(Arrays.equals(Protocol.readFrame(in,KEY,context),new byte[]{5,LockProtocol.ACCEPTED}),"valid original frame");
        }
        try(Server server=new Server(apply);Socket connection=Protocol.connect(LOCAL,server.port())){
            DataInputStream in=new DataInputStream(connection.getInputStream());
            DataOutputStream out=new DataOutputStream(connection.getOutputStream());
            out.writeInt(LockProtocol.MAGIC);out.write(client);out.flush();
            byte[] fresh=new byte[12];
            in.readFully(fresh);
            check(!Arrays.equals(tablet,fresh),"new challenge per request");
            out.write(originalFrame);out.flush();
            check(in.read()==-1,"captured request cannot be replayed");
        }
        check(actionCount.get()==2,"only two correctly authenticated requests reached the action");
        System.out.println("Tablet screen lock protocol tests passed");
    }
}
