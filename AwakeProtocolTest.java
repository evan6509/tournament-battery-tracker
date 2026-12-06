package com.evan.batterydirect;

import java.io.*;
import java.net.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public final class AwakeProtocolTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args) throws Exception{
        String key=Protocol.newKey();
        Pairing.Routes manual=new Pairing.Routes(key,new String[17]);
        String manualToken=manual.token(7);
        check(key.equals(manualToken),"manual dashboard uses the event code as the credential");
        InetAddress addr=InetAddress.getByName("127.0.0.1");
        AtomicInteger changes=new AtomicInteger(),state=new AtomicInteger(AwakeProtocol.OFF);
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
                    });
                }catch(SocketTimeoutException e){throw new AssertionError(e);}
                catch(Exception rejected){}
            });
            check(Protocol.read(addr,port,key).slot==7,"old dashboard still polls battery");
            check(AwakeProtocol.request(addr,port,manualToken,7,AwakeProtocol.ENABLE).state==AwakeProtocol.OPT_IN,
                "knowing the event code is not sufficient before tablet opt-in");
            allowed.set(true);
            check(AwakeProtocol.request(addr,port,manualToken,7,AwakeProtocol.QUERY).state==AwakeProtocol.OFF,"initial state");
            check(AwakeProtocol.request(addr,port,manualToken,7,AwakeProtocol.ENABLE).state==AwakeProtocol.ON,"authenticated on");
            check(AwakeProtocol.request(addr,port,manualToken,7,AwakeProtocol.QUERY).state==AwakeProtocol.ON,"next poll observes lock");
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
        System.out.println("Stay awake protocol tests passed");
    }
}
