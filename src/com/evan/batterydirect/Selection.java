package com.evan.batterydirect;
final class Selection {
    static final int ALL=0xffff;
    static int bit(int slot){return slot>=1&&slot<=16?1<<(slot-1):0;}
    static boolean picked(int mask,int slot){return (mask&bit(slot))!=0;}
    static int visibleSlots(int paired,int discovered,int previouslySeen){
        return (paired|discovered|previouslySeen)&ALL;
    }
    static int commitVisiblePicks(int saved,int offered,int picked){
        return ((saved&~offered)|(picked&offered))&ALL;
    }
    static String storageKey(String code){return "tablet_selection_"+Protocol.group(code);}
    static int slotOf(String service,String group){
        if(!service.startsWith(group))return 0;
        int start=group.length(), end=service.indexOf('-',start);
        if(end<=start || end-start>2)return 0;
        int slot=0;
        for(int i=start;i<end;i++){char c=service.charAt(i);if(c<'0'||c>'9')return 0;slot=slot*10+c-'0';}
        return bit(slot)!=0?slot:0;
    }
}
