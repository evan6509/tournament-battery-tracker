package com.evan.batterydirect;

import java.net.InetAddress;

public final class TabletLocalAddressTest {
    private static void add(TabletLocalAddress addresses,boolean wired,String address)throws Exception{
        addresses.add(wired,InetAddress.getByName(address));
    }
    private static void expect(String actual,String expected){
        if(!actual.equals(expected))throw new AssertionError("Expected "+expected+"; got "+actual);
    }
    public static void main(String[] args)throws Exception{
        TabletLocalAddress addresses=new TabletLocalAddress();
        for(String rejected:new String[]{"0.0.0.0","8.8.8.8","100.64.0.1","127.0.0.1","172.15.0.1","172.32.0.1",
            "224.0.0.1","255.255.255.255","::","::1","2001:4860::1","ff02::1"}){
            add(addresses,true,rejected);add(addresses,false,rejected);
        }
        expect(addresses.display(),TabletLocalAddress.NONE);
        add(addresses,false,"fe80::1");
        expect(addresses.display(),"Wi-Fi: "+InetAddress.getByName("fe80::1").getHostAddress());
        add(addresses,true,"169.254.1.2");
        add(addresses,false,"fd12::1");
        expect(addresses.display(),"Ethernet: 169.254.1.2\nWi-Fi: "+InetAddress.getByName("fd12::1").getHostAddress());
        add(addresses,true,"172.16.0.7");
        add(addresses,false,"192.168.1.8");
        add(addresses,false,"10.13.0.5");
        add(addresses,false,"10.13.0.6");
        expect(addresses.display(),"Ethernet: 172.16.0.7\nWi-Fi: 10.13.0.5");
    }
}
