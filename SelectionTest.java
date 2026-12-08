package com.evan.batterydirect;
public class SelectionTest {
    public static void main(String[] args) {
        String k=Protocol.newKey(), g=Protocol.group(k);
        int subset=Selection.bit(2)|Selection.bit(11)|Selection.bit(16), hits=0;
        for(int i=1;i<=16;i++){
            int slot=Selection.slotOf(g+i+"-deadbeef",g);
            if(slot!=i || !Selection.picked(Selection.ALL,slot))throw new AssertionError("discovery slot "+i);
            if(Selection.picked(subset,slot)){
                if(i!=2&&i!=11&&i!=16)throw new AssertionError("unselected slot "+i);
                hits++;
            }
        }
        if(hits!=3 || Selection.picked(0,2)||Selection.picked(Selection.ALL,0)||Selection.picked(Selection.ALL,17))
            throw new AssertionError("mask");
        if(Selection.slotOf("some-other-app-2-0000",g)!=0 || Selection.slotOf(g+"17-foo",g)!=0 || Selection.slotOf(g+"x-foo",g)!=0)
            throw new AssertionError("invalid or unrelated service");
        if(Selection.storageKey(k).equals(Selection.storageKey(Protocol.newKey())))throw new AssertionError("event isolation");
        if(!Selection.storageKey(k).equals(Selection.storageKey(k)))throw new AssertionError("stable key");
        int paired=Selection.bit(2)|Selection.bit(10), discovered=Selection.bit(1), stale=Selection.bit(5);
        int offered=Selection.visibleSlots(paired,discovered,stale);
        if(offered!=(paired|discovered|stale)||Selection.picked(offered,3))
            throw new AssertionError("only real pairings or seen tablets are shown");
        int wanted=Selection.commitVisiblePicks(Selection.ALL,offered,discovered);
        if(!Selection.picked(wanted,3)||Selection.picked(wanted,2)||!Selection.picked(wanted,1))
            throw new AssertionError("editing visible choices preserves default monitoring for later arrivals");
        int lost=Selection.visibleSlots(paired,0,stale);
        int deselected=Selection.commitVisiblePicks(Selection.ALL,lost,lost&~stale);
        // An offline device stays offered from discovery history even after readings are cleared.
        if(Selection.picked(deselected,5)||!Selection.picked(Selection.visibleSlots(paired,0,stale),5)||
            !Selection.picked(Selection.commitVisiblePicks(deselected,lost,lost),5))
            throw new AssertionError("allow reselecting a previously discovered offline tablet");
        System.out.println("PASS: all 16 discovered slots parse; only selected slots pass the polling filter; selection keys are stable and isolated by code.");
    }
}
