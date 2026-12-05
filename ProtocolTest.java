package com.evan.batterydirect;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.AEADBadTagException;

public class ProtocolTest {
    public static void main(String[] args)throws Exception{
        String key=Protocol.newKey(), other=Protocol.newKey();
        if(!Protocol.valid(key)||Protocol.group(key).equals(Protocol.group(other)))throw new AssertionError("event code");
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
