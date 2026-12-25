package com.evan.batterydirect;

import java.net.InetAddress;
import java.util.*;

public final class KnownAddressesTest {
    private static void check(boolean ok,String issue){if(!ok)throw new AssertionError(issue);}

    public static void main(String[] args) throws Exception{
        long now=1_800_000_000_000L;
        KnownAddresses known=new KnownAddresses();
        check(known.recent(now).isEmpty()&&known.save(now).isEmpty(),"starts empty");
        known.confirmed("vbat-a-1-00000001",InetAddress.getByName("192.168.4.20"),41001,now);
        known.confirmed("vbat-b-1-00000002 (2)",InetAddress.getByName("fd00::12"),41002,now+1);
        known.confirmed("vbat-a-1-00000001",InetAddress.getByName("192.168.4.21"),41009,now+2);

        List<KnownAddresses.Entry> restored=KnownAddresses.load(known.save(now+2),now+3).recent(now+3);
        check(restored.size()==2,"one address per tablet survives a restart");
        Map<String,KnownAddresses.Entry> byName=new HashMap<>();
        for(KnownAddresses.Entry e:restored)byName.put(e.service,e);
        KnownAddresses.Entry a=byName.get("vbat-a-1-00000001"),b=byName.get("vbat-b-1-00000002 (2)");
        check(a.address().equals(InetAddress.getByName("192.168.4.21"))&&a.port==41009,"newest address wins");
        check(a.at(InetAddress.getByName("192.168.4.21"),41009)&&!a.at(InetAddress.getByName("192.168.4.21"),41001)
            &&!a.at(InetAddress.getByName("192.168.4.20"),41009),"recognizes its own address and port");
        check(b.address().equals(InetAddress.getByName("fd00::12"))&&b.port==41002,"IPv6 and renamed services survive");

        check(known.recent(now+KnownAddresses.KEEP_MS+2).size()==1,"addresses expire");
        check(known.recent(now-60_000).isEmpty(),"future entries are ignored after a clock correction");
        check(KnownAddresses.load(known.save(now+2),now+2+KnownAddresses.KEEP_MS+1).recent(now+2+KnownAddresses.KEEP_MS+1).isEmpty(),
            "a saved address expires too");

        // Saved text must never cause a DNS lookup or a malformed connection.
        String good=known.save(now+2).split("\n")[0];
        String[] f=good.split(",",-1);
        for(String bad:new String[]{"","x",f[0]+",example.org,"+f[2]+","+f[3],f[0]+",localhost,"+f[2]+","+f[3],
            f[0]+","+f[1]+",0,"+f[3],f[0]+","+f[1]+",65536,"+f[3],f[0]+","+f[1]+",x,"+f[3],"*,"+f[1]+","+f[2]+","+f[3],good+",1"})
            check(KnownAddresses.load(bad,now+3).recent(now+3).isEmpty(),"reject "+bad);
        check(KnownAddresses.load("junk\n"+good,now+3).recent(now+3).size()==1,"one bad line does not discard the rest");

        KnownAddresses many=new KnownAddresses();
        for(int i=0;i<100;i++)many.confirmed("vbat-"+i,InetAddress.getByName("10.0.0."+i),40000+i,now+i);
        List<KnownAddresses.Entry> kept=many.recent(now+100);
        check(kept.size()==KnownAddresses.MAX,"bounded");
        for(KnownAddresses.Entry e:kept)check(e.port>=40100-KnownAddresses.MAX,"the oldest addresses are dropped first");
        System.out.println("Known tablet address tests passed");
    }
}
