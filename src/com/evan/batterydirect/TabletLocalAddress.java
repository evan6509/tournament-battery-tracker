package com.evan.batterydirect;

import java.net.InetAddress;

/** Selects a local-only address per attached physical transport, without doing any lookup. */
final class TabletLocalAddress {
    static final String NONE="No local Wi-Fi or Ethernet address";
    private InetAddress wifi,ethernet;

    void add(boolean wired,InetAddress candidate){
        if(rank(candidate)==0)return;
        InetAddress current=wired?ethernet:wifi;
        int difference=rank(candidate)-rank(current);
        if(difference<0||(difference==0&&candidate.getHostAddress().compareTo(current.getHostAddress())>=0))return;
        if(wired)ethernet=candidate;else wifi=candidate;
    }

    String display(){
        if(ethernet==null&&wifi==null)return NONE;
        String wired=ethernet==null?"":"Ethernet: "+ethernet.getHostAddress();
        String wireless=wifi==null?"":"Wi-Fi: "+wifi.getHostAddress();
        return wired+(ethernet!=null&&wifi!=null?"\n":"")+wireless;
    }

    private static int rank(InetAddress address){
        if(address==null)return 0;
        byte[] bytes=address.getAddress();
        int first=bytes[0]&255,second=bytes[1]&255;
        if(bytes.length==4){
            if(first==10||(first==172&&second>=16&&second<=31)||(first==192&&second==168))return 4;
            if(first==169&&second==254)return 2;
        }else{
            if((first&254)==252)return 3; // IPv6 unique local.
            if(address.isLinkLocalAddress())return 1;
        }
        return 0;
    }
}
