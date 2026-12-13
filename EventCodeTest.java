package com.evan.batterydirect;

import java.net.*;
import java.util.concurrent.*;

public final class EventCodeTest {
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
    }

    public static void main(String[] args) throws Exception {
        String event="Ab_9-Z", full=Protocol.newKey(), token=Protocol.newKey();
        check(full.length()==16&&Protocol.valid(full)&&Protocol.validEvent(full),"generated code unchanged");
        for(String invalid:new String[]{null,"","abcde",full+"a","abc de","abcde:","é23456","abcdef\n"}){
            check(!Protocol.validEvent(invalid),"invalid event accepted");
            check(!TabletReporting.configured(true,3,false,token,invalid),"invalid reporter event");
            check(Pairing.tabletRoutes(false,token,invalid,true).length==0,"invalid tablet route");
        }
        for(int n=6;n<16;n++){
            String shorter=full.substring(0,n);
            check(Protocol.validEvent(shorter)&&!Protocol.valid(shorter),"event-only length "+n);
            check(!TabletReporting.configured(true,3,true,shorter,full),"short private key");
            check(Pairing.tabletRoutes(true,shorter,full,true).length==0,"short private reporting route");
            check(Pairing.decode("VEXBAT:1:3:"+shorter)==null&&Pairing.decode("VEXBAT:2:"+shorter)==null,
                "short private QR");
            Pairing.TabletRoute[] routes=Pairing.tabletRoutes(false,token,shorter,true);
            check(routes.length==2&&!routes[0].control&&routes[1].qr&&routes[1].control,"shared read-only vs private control");
        }
        check(Pairing.tabletRoutes(false,token,full,true)[0].control,"legacy opt-in retained");
        check(!Pairing.tabletRoutes(false,token,full,false)[0].control,"no implicit grant");
        check(TabletReporting.configured(true,3,false,token,event),"short-code reporter resumes");
        String[] tokens=new String[17];tokens[2]=token;
        DashboardSetup setup=new DashboardSetup(event,Selection.ALL,tokens);
        DashboardSetup copy=DashboardSetup.decode(setup.encode());
        check(copy!=null&&copy.event.equals(event)&&copy.selection==Selection.ALL&&token.equals(copy.token(2)),
            "short event and private slots round trip");
        check(DashboardSetup.decode(setup.encode().replace(token,event))==null,"short token in dashboard QR");
        check(DashboardSetup.decode(setup.encode().replace(event+":","abcde:"))==null,"short event rejected");
        check(DashboardSetup.decode(setup.encode().replace(event+":",full+"x:"))==null,"overlong event rejected");
        check(DashboardSetup.decode(new DashboardSetup("",Selection.bit(2),tokens).encode()).event.isEmpty(),
            "QR-only setup still accepts empty event");
        Pairing.Routes dashboard=new Pairing.Routes(copy.event,tokens);
        check(dashboard.slotOf(Protocol.group(event)+"3-testing")==3,"manual service matched");
        check(dashboard.slotOf(Protocol.group(event)+"2-testing")==0&&token.equals(dashboard.token(2)),
            "QR precedence");
        check(dashboard.slotOf(Protocol.group("ab_9-Z")+"3-testing")==0,"case-sensitive event");
        check(!Selection.storageKey(event).equals(Selection.storageKey(full)),"independent saved selections");

        // Mirror the reporter's route gate with real loopback requests and the existing wire format.
        Pairing.TabletRoute shared=Pairing.tabletRoutes(false,token,event,true)[0];
        InetAddress local=InetAddress.getLoopbackAddress();
        ExecutorService worker=Executors.newSingleThreadExecutor();
        try(ServerSocket server=new ServerSocket(0,4,local)){
            server.setSoTimeout(3000);
            Future<Void> reply=worker.submit(()->{
                for(int i=0;i<2;i++)try(Socket client=server.accept()){
                    AwakeProtocol.serve(client,shared.key,new Protocol.Reading(3,63,false,"Tablet 3",0),
                        command->shared.control?AwakeProtocol.ON:AwakeProtocol.OPT_IN);
                }
                return null;
            });
            for(int command:new int[]{AwakeProtocol.QUERY,AwakeProtocol.ENABLE}){
                AwakeProtocol.Result result=AwakeProtocol.request(local,server.getLocalPort(),dashboard.token(3),3,command);
                check(result.reading.level==63&&result.state==AwakeProtocol.OPT_IN,"read-only reporting");
            }
            reply.get(4,TimeUnit.SECONDS);
        }finally{worker.shutdownNow();}
        System.out.println("Event code range, QR isolation, dashboard transfer and read-only reporting passed.");
    }
}
