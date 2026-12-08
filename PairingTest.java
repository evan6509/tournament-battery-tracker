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
        String unnumbered=Pairing.encode(tablet);
        Pairing fresh=Pairing.decode(unnumbered);
        check(fresh!=null&&fresh.slot==0&&fresh.token.equals(tablet),"new QR contains only a private key");
        check(Pairing.decode(unnumbered+":3")==null,"unnumbered QR cannot include a slot");
        BitMatrix qr = PairQr.image(unnumbered, 340);
        int width = 640, height = 480;
        byte[] frame = new byte[width*height*3/2];
        java.util.Arrays.fill(frame, (byte)255);
        for (int y=0;y<340;y++) for(int x=0;x<340;x++)
            if (qr.get(x,y)) frame[(70+x)*width+(489-y)] = 0;
        check(unnumbered.equals(PairQr.read(frame,width,height)), "phone decodes rotated tablet QR in a preview frame");
        check(PairQr.read(frame,0,height)==null, "invalid frame dimensions");
        check(PairQr.read(new byte[width*height],width,height)==null,"frame without QR");

        String[] tokens = new String[17];
        tokens[pair.slot] = pair.token;
        tokens[16] = other;
        Pairing.Routes mixed = new Pairing.Routes(legacy,tokens);
        Pairing.Routes qrOnly = new Pairing.Routes("",tokens);
        String service = Protocol.group(tablet)+"2-registered";
        check(mixed.slotOf(service)==2 && qrOnly.slotOf(service)==2,"paired service detected");
        Pairing.Match reassigned=mixed.match(Protocol.group(tablet)+"3-registered");
        check(reassigned.dashboardSlot==2&&reassigned.wireSlot==3,"paired key gets the saved dashboard number, independently of the wire slot");
        check(mixed.match(Protocol.group(tablet)+"0-invalid")==null,"reject invalid transport slot");
        check(mixed.slotOf(Protocol.group(legacy)+"2-old")==0,"legacy does not shadow replacement");
        check(mixed.slotOf(Protocol.group(legacy)+"1-manual")==1 && legacy.equals(mixed.token(1)),"legacy unaffected");
        check(qrOnly.slotOf(Protocol.group(legacy)+"1-manual")==0,"QR-only rejects unrelated service");
        check(mixed.slotOf(Protocol.group(other)+"16-registered")==16,"independent second tablet");
        check(pair.token.equals(mixed.token(2)) && other.equals(mixed.token(16)),"correct per-tablet transport keys");
        String[] scanOrder=new String[17];
        int first=Pairing.dashboardSlot(other,scanOrder);scanOrder[first]=other;
        int second=Pairing.dashboardSlot(tablet,scanOrder);scanOrder[second]=tablet;
        check(first==1&&second==2&&Pairing.dashboardSlot(other,scanOrder)==1,"first scan wins, and rescans are idempotent");
        Pairing.Routes ordered=new Pairing.Routes("",scanOrder);
        check(ordered.match(Protocol.group(other)+"1-first").dashboardSlot==1&&
            ordered.match(Protocol.group(tablet)+"1-second").dashboardSlot==2,"two new tablets may report the same private wire slot");
        scanOrder[1]=null;
        check(Pairing.dashboardSlot(other,scanOrder)==1,"fill the first gap without moving the existing pairing");
        check(Pairing.dashboardSlot(tablet,scanOrder)==2,"rescanning retains a later slot even when an earlier slot is free");
        for(int i=1;i<=16;i++)scanOrder[i]=Protocol.newKey();
        check(Pairing.dashboardSlot(tablet,scanOrder)==0,"full dashboard never overwrites pairings");
        scanOrder[6]=null;
        check(Pairing.dashboardSlot(tablet,scanOrder)==6,"reuse a hole when the highest slot is already taken");
        String[] legacyPair=new String[17];legacyPair[1]=tablet;
        Pairing.Routes dual=new Pairing.Routes(legacy,legacyPair);
        Pairing.Match privateAd=dual.match(Protocol.group(tablet)+"2-a03f056d (2)");
        Pairing.Match manualAd=dual.match(Protocol.group(legacy)+"2-a03f056d");
        java.util.Set<String> privateIds=java.util.Collections.singleton(privateAd.identity);
        check(privateAd.privateRoute&&privateAd.dashboardSlot==1&&manualAd.dashboardSlot==2,
            "a legacy tablet can advertise under two slots before deduplication");
        check(!privateAd.shadowedBy(privateIds)&&manualAd.shadowedBy(privateIds),"prefer the paired private route");
        check(!manualAd.shadowedBy(java.util.Collections.emptySet()),"manual fallback when private advertisement is absent");
        check(!dual.match(Protocol.group(legacy)+"2-a03f056e").shadowedBy(privateIds),
            "keep a different manual tablet even on the same wire slot");
        check(!dual.match(Protocol.group(legacy)+"3-a03f056d").shadowedBy(privateIds),
            "keep a different wire slot even when the device suffix collides");
        ExecutorService worker=Executors.newSingleThreadExecutor();
        InetAddress loopback=InetAddress.getByName("127.0.0.1");
        try(ServerSocket server=new ServerSocket(0,4,loopback)){
            server.setSoTimeout(2000);
            Future<?> reply=worker.submit(()->{
                for(int i=0;i<3;i++)try(Socket socket=server.accept()){
                    AwakeProtocol.serve(socket,tablet,new Protocol.Reading(1,79,true,"Tablet",4),
                        command->command==AwakeProtocol.ENABLE?AwakeProtocol.ON:AwakeProtocol.OFF);
                }catch(Exception e){throw new RuntimeException(e);}
            });
            Pairing.Match endpoint=ordered.match(Protocol.group(tablet)+"1-second");
            Protocol.Reading reading=Protocol.read(loopback,server.getLocalPort(),ordered.token(endpoint.dashboardSlot));
            check(reading.slot==endpoint.wireSlot&&reading.level==79,"scanned token authenticates battery reading");
            check(AwakeProtocol.request(loopback,server.getLocalPort(),ordered.token(endpoint.dashboardSlot),
                endpoint.wireSlot,AwakeProtocol.ENABLE).state==AwakeProtocol.ON,
                "authorized commands address the wire slot, not the dashboard number");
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
