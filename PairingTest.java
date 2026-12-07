package com.evan.batterydirect;

import com.google.zxing.common.BitMatrix;
import java.net.*;
import java.util.concurrent.*;

public final class PairingTest {
    private static void check(boolean ok, String issue) {
        if (!ok) throw new AssertionError(issue);
    }

    public static void main(String[] args) throws Exception {
        String legacy = "AAAABBBBCCCCDDDD";
        String tablet = "qr12345678_-abcd";
        String other = "otherABCDEFGHIJK";
        String payload = Pairing.encode(2, tablet);
        Pairing pair = Pairing.decode(payload);
        check(pair.slot == 2 && pair.token.equals(tablet), "pairing payload round trip");
        check(Pairing.decode(Pairing.encode(16, other)).slot == 16, "last slot");
        for (String bad : new String[]{null,"","https://example.org", payload+"\n", payload+":x",
            payload.replace(":1:",":2:"), payload.replace(":2:",":0:"), payload.replace(":2:",":02:"),
            payload.replace(":2:",":17:"), payload.replace("_","/")}) {
            check(Pairing.decode(bad) == null, "reject malformed QR");
        }
        BitMatrix qr = PairQr.image(payload, 340);
        int width = 640, height = 480;
        byte[] frame = new byte[width*height*3/2];
        java.util.Arrays.fill(frame, (byte)255);
        for (int y=0;y<340;y++) for(int x=0;x<340;x++)
            if (qr.get(x,y)) frame[(70+x)*width+(489-y)] = 0;
        check(payload.equals(PairQr.read(frame,width,height)), "phone decodes rotated tablet QR in a preview frame");
        check(PairQr.read(frame,0,height)==null, "invalid frame dimensions");
        check(PairQr.read(new byte[width*height],width,height)==null,"frame without QR");

        String[] tokens = new String[17];
        tokens[pair.slot] = pair.token;
        tokens[16] = other;
        Pairing.Routes mixed = new Pairing.Routes(legacy,tokens);
        Pairing.Routes qrOnly = new Pairing.Routes("",tokens);
        String service = Protocol.group(tablet)+"2-registered";
        check(mixed.slotOf(service)==2 && qrOnly.slotOf(service)==2,"paired service detected");
        check(mixed.slotOf(Protocol.group(tablet)+"3-impostor")==0,"paired token cannot register another slot");
        check(mixed.slotOf(Protocol.group(legacy)+"2-old")==0,"legacy does not shadow replacement");
        check(mixed.slotOf(Protocol.group(legacy)+"1-manual")==1 && legacy.equals(mixed.token(1)),"legacy unaffected");
        check(qrOnly.slotOf(Protocol.group(legacy)+"1-manual")==0,"QR-only rejects unrelated service");
        check(mixed.slotOf(Protocol.group(other)+"16-registered")==16,"independent second tablet");
        check(pair.token.equals(mixed.token(2)) && other.equals(mixed.token(16)),"correct per-tablet transport keys");
        ExecutorService worker=Executors.newSingleThreadExecutor();
        InetAddress loopback=InetAddress.getByName("127.0.0.1");
        try(ServerSocket server=new ServerSocket(0,4,loopback)){
            server.setSoTimeout(2000);
            Future<?> reply=worker.submit(()->{
                for(int i=0;i<2;i++)try(Socket socket=server.accept()){
                    Protocol.reply(socket,tablet,new Protocol.Reading(2,79,true,"Field 2",4));
                }catch(Exception e){throw new RuntimeException(e);}
            });
            Protocol.Reading reading=Protocol.read(loopback,server.getLocalPort(),mixed.token(mixed.slotOf(service)));
            check(reading.slot==2 && reading.level==79 && reading.label.equals("Field 2"),"scanned token authenticates battery reading");
            boolean isolated=false;
            try { Protocol.read(loopback,server.getLocalPort(),mixed.token(16)); }
            catch (javax.crypto.AEADBadTagException expected) { isolated=true; }
            check(isolated,"the other tablet's token cannot decrypt readings");
            reply.get(3,TimeUnit.SECONDS);
        }finally{worker.shutdownNow();}
        String eventMode=Protocol.newKey(), qrMode=Protocol.newKey();
        Pairing.TabletRoute[] routes2=Pairing.tabletRoutes(false,qrMode,eventMode,false);
        check(routes2.length==2&&routes2[0].key.equals(eventMode)&&!routes2[0].qr&&!routes2[0].control,
            "existing event-code reports continue without an implicit control grant");
        check(routes2[1].key.equals(qrMode)&&routes2[1].qr&&routes2[1].control,
            "private QR has its own authenticated route and control");
        check(Pairing.tabletRoutes(false,qrMode,eventMode,true)[0].control,"preserve previous manual opt-in");
        check(Pairing.tabletRoutes(false,eventMode,eventMode,false).length==1,"do not grant control using shared key as QR");
        check(Pairing.tabletRoutes(true,qrMode,eventMode,false).length==1,"QR-only mode ignores existing event code");
        check(Pairing.tabletRoutes(true,"",eventMode,true).length==0,"no fallback to a different credential");
        System.out.println("Pairing tests passed");
    }
}
