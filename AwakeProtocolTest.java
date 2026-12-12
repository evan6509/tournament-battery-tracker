package com.evan.batterydirect;

import java.io.*;
import java.net.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public final class AwakeProtocolTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void verifyOlderTablet(InetAddress address,String key) throws Exception{
        ExecutorService worker=Executors.newSingleThreadExecutor();
        AtomicInteger changes=new AtomicInteger();
        try(ServerSocket server=new ServerSocket(0,8,address)){
            server.setSoTimeout(3000);
            Future<?> served=worker.submit(()->{
                try{
                    // An older reporter reads the magic and closes without reading
                    // the rest of the request. Either EOF or TCP reset is valid here.
                    try(Socket c=server.accept()){
                        check(new DataInputStream(c.getInputStream()).readInt()==AwakeProtocol.TRANSPORT_MAGIC,
                            "new dashboard first tries a transport-aware read");
                    }
                    try(Socket c=server.accept()){
                        AwakeProtocol.serve(c,key,new Protocol.Reading(7,50,false,"Tablet 7",101),
                            action->{changes.incrementAndGet();return AwakeProtocol.ON;},
                            ()->{throw new AssertionError("old wire version must not add a byte");});
                    }
                }catch(Exception e){throw new RuntimeException(e);}
            });
            AwakeProtocol.Result r=AwakeProtocol.request(address,server.getLocalPort(),key,7,AwakeProtocol.ENABLE);
            check(r.transport==AwakeProtocol.UNKNOWN&&r.state==AwakeProtocol.ON,"old tablet still works");
            served.get(4,TimeUnit.SECONDS);
            check(changes.get()==1,"version negotiation must not send a command twice");
        }finally{worker.shutdownNow();}
    }
    public static void main(String[] args) throws Exception{
        String key=Protocol.newKey();
        Pairing.Routes manual=new Pairing.Routes(key,new String[17]);
        String manualToken=manual.token(7);
        check(key.equals(manualToken),"manual dashboard uses the event code as the credential");
        InetAddress addr=InetAddress.getByName("127.0.0.1");
        AtomicInteger changes=new AtomicInteger(),state=new AtomicInteger(AwakeProtocol.OFF);
        AtomicInteger transport=new AtomicInteger(AwakeProtocol.WIFI);
        AtomicBoolean allowed=new AtomicBoolean(false);
        AtomicBoolean interactive=new AtomicBoolean(true);
        ExecutorService worker=Executors.newSingleThreadExecutor();
        try(ServerSocket server=new ServerSocket(0,8,addr)){
            server.setSoTimeout(4000);
            int port=server.getLocalPort();
            Future<?> served=worker.submit(()->{
                for(int n=0;n<10;n++)try(Socket client=server.accept()){
                    AwakeProtocol.serve(client,key,new Protocol.Reading(7,50,false,"Skills",101),action->{
                        if(!allowed.get())return AwakeProtocol.OPT_IN;
                        if(action==AwakeProtocol.ENABLE&&!interactive.get())return AwakeProtocol.SCREEN_OFF;
                        if(action!=AwakeProtocol.QUERY){
                            changes.incrementAndGet();
                            state.set(action==AwakeProtocol.ENABLE?AwakeProtocol.ON:AwakeProtocol.OFF);
                        }
                        return state.get();
                    },transport::get);
                }catch(SocketTimeoutException e){throw new AssertionError(e);}
                catch(Exception rejected){}
            });
            check(Protocol.read(addr,port,key).slot==7,"old dashboard still polls battery");
            check(AwakeProtocol.request(addr,port,manualToken,7,AwakeProtocol.ENABLE).state==AwakeProtocol.OPT_IN,
                "knowing the event code is not sufficient before tablet opt-in");
            allowed.set(true);
            AwakeProtocol.Result wifi=AwakeProtocol.request(addr,port,manualToken,7,AwakeProtocol.QUERY);
            check(wifi.state==AwakeProtocol.OFF&&wifi.transport==AwakeProtocol.WIFI,"initial state over Wi-Fi");
            transport.set(AwakeProtocol.ETHERNET);
            check(AwakeProtocol.request(addr,port,manualToken,7,AwakeProtocol.ENABLE).state==AwakeProtocol.ON,"authenticated on");
            AwakeProtocol.Result wired=AwakeProtocol.request(addr,port,manualToken,7,AwakeProtocol.QUERY);
            check(wired.state==AwakeProtocol.ON&&wired.transport==AwakeProtocol.ETHERNET,
                "next poll observes lock and change to Ethernet");
            check(AwakeProtocol.request(addr,port,manualToken,7,AwakeProtocol.DISABLE).state==AwakeProtocol.OFF,"authenticated off");
            allowed.set(false);
            check(AwakeProtocol.request(addr,port,manualToken,7,AwakeProtocol.ENABLE).state==AwakeProtocol.OPT_IN,"opt-in required");
            allowed.set(true);interactive.set(false);
            check(AwakeProtocol.request(addr,port,manualToken,7,AwakeProtocol.ENABLE).state==AwakeProtocol.SCREEN_OFF,"no wake from off");
            try{AwakeProtocol.request(addr,port,Protocol.newKey(),7,AwakeProtocol.ENABLE);throw new AssertionError("accepted wrong key");}
            catch(IOException expected){}
            try{AwakeProtocol.request(addr,port,key,8,AwakeProtocol.ENABLE);throw new AssertionError("accepted wrong slot");}
            catch(IOException expected){}
            served.get(4,TimeUnit.SECONDS);
            check(changes.get()==2,"only two authorized mutations");
        }finally{worker.shutdownNow();}
        verifyOlderTablet(addr,key);
        System.out.println("Stay awake protocol tests passed");
    }
}
