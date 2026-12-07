package com.evan.batterydirect;

import com.google.zxing.common.BitMatrix;
import java.net.*;
import java.util.concurrent.*;

public final class DashboardSetupTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}

    private static DashboardSetup scan(DashboardSetup setup) throws Exception{
        int size=576;
        BitMatrix matrix=PairQr.image(setup.encode(),size);
        byte[] frame=new byte[size*size];
        for(int y=0;y<size;y++)for(int x=0;x<size;x++)frame[y*size+x]=(byte)(matrix.get(x,y)?0:255);
        String scanned=PairQr.read(frame,size,size);
        check(Pairing.decode(scanned)==null,"a setup QR must not be interpreted as a tablet QR");
        return DashboardSetup.decode(scanned);
    }

    public static void main(String[] args) throws Exception{
        String event=Protocol.newKey();
        String[] all=new String[17];
        for(int i=1;i<=16;i++)all[i]=Protocol.newKey();
        DashboardSetup full=new DashboardSetup(event,0xbabe,all);
        DashboardSetup copy=scan(full);
        check(copy!=null&&copy.event.equals(event)&&copy.selection==0xbabe&&copy.pairedCount==16,"maximum-size QR round trip");
        for(int i=1;i<=16;i++)check(copy.token(i).equals(all[i]),"slot "+i);
        String[] partial=new String[17];
        partial[7]=all[7];
        DashboardSetup qrOnly=scan(new DashboardSetup("",Selection.bit(7),partial));
        check(qrOnly!=null&&qrOnly.event.isEmpty()&&qrOnly.pairedCount==1&&qrOnly.token(6)==null,"QR-only setup");
        DashboardSetup manual=scan(new DashboardSetup(event,Selection.ALL,new String[17]));
        check(manual!=null&&manual.event.equals(event)&&manual.pairedCount==0,"event-code-only setup");
        check(DashboardSetup.decode(Pairing.encode(7,all[7]))==null,"tablet QR stays distinct");
        check(DashboardSetup.decode(full.encode().substring(0,full.encode().length()-1))==null,"truncation");
        check(DashboardSetup.decode(full.encode().replace(all[16],all[1]))==null,"duplicate credentials");
        check(DashboardSetup.decode(full.encode().replace("VEXBATD:1:","VEXBATD:2:"))==null,"unknown version");
        check(DashboardSetup.decode(qrOnly.encode().replace("::40:","::41:"))==null,"invalid QR-only selection");
        check(DashboardSetup.decode(full.encode().replace(all[3],event))==null,"event credential not a private tablet route");
        String[] imported=new String[17];
        imported[7]=qrOnly.token(7);
        Pairing.Routes source=new Pairing.Routes("",partial),second=new Pairing.Routes(qrOnly.event,imported);
        String service=Protocol.group(all[7])+"7-device";
        check(source.slotOf(service)==7&&second.slotOf(service)==7,"same tablet discovered by both");
        InetAddress local=InetAddress.getLoopbackAddress();
        ExecutorService io=Executors.newFixedThreadPool(3);
        try(ServerSocket server=new ServerSocket(0,16,local)){
            server.setSoTimeout(4000);
            Future<Void> serving=io.submit(()->{
                for(int i=0;i<2;i++)try(Socket client=server.accept()){
                    AwakeProtocol.serve(client,all[7],new Protocol.Reading(7,61,false,"Tablet 7",101),
                        command->{check(command==AwakeProtocol.QUERY,"poll must not change tablet state");return AwakeProtocol.ON;});
                }
                return null;
            });
            CountDownLatch start=new CountDownLatch(1);
            Future<AwakeProtocol.Result> a=io.submit(()->{start.await();return AwakeProtocol.request(local,server.getLocalPort(),source.token(7),7,AwakeProtocol.QUERY);});
            Future<AwakeProtocol.Result> b=io.submit(()->{start.await();return AwakeProtocol.request(local,server.getLocalPort(),second.token(7),7,AwakeProtocol.QUERY);});
            start.countDown();
            check(a.get(5,TimeUnit.SECONDS).reading.level==61&&b.get(5,TimeUnit.SECONDS).reading.level==61,
                "two dashboards can poll the same tablet during the same interval");
            serving.get(5,TimeUnit.SECONDS);
        }finally{io.shutdownNow();}
        System.out.println("Dashboard setup QR and two-client tests passed");
    }
}
