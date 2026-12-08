package com.evan.batterydirect;

public final class BatteryHistoryTest {
    private static void check(boolean pass,String why){if(!pass)throw new AssertionError(why);}
    public static void main(String[] args){
        long t=2*BatteryHistory.DAY,m=BatteryHistory.MINUTE;
        BatteryHistory h=new BatteryHistory();
        check(h.record("event a","tablet-a",1,"Field 1",t,80),"first reading");
        check(!h.record("event a","tablet-a",1,"Field 1",t+1000,80),"polls do not oversample");
        check(h.record("event a","tablet-a",1,"Field 1",t+m,75),"discharge");
        check(h.record("event a","tablet-a",1,"Field 1",t+2*m,79),"charging");
        check(h.record("event a","tablet-b",1,"Backup, café",t+2*m,60),"duplicate slot distinct");
        check(h.record("event b","tablet-a",1,"Another field",t+2*m,90),"event isolation");
        check(!h.record("event a","tablet-a",1,"Field 1",t+2*m,110),"invalid level rejected");
        check(h.record("event a","tablet-a",1,"Field 1",t+8*m,76),"return after gap");
        BatteryHistory copy=BatteryHistory.load("not a valid row\n"+h.save(t+8*m),t+8*m);
        java.util.List<BatteryHistory.Series> a=copy.series("event a",Selection.bit(1),t+8*m);
        check(a.size()==2&&a.get(0).points.size()==4&&a.get(1).label.equals("Backup, café"),"separate saved series");
        java.util.List<BatteryHistory.Point> points=new java.util.ArrayList<>(a.get(0).points);
        check(points.get(1).percent==75&&points.get(2).percent==79,"charge and discharge preserved");
        check(BatteryHistory.segmentBetween(points.get(0),points.get(1))==BatteryHistory.Segment.SOLID,
            "adjacent readings use a solid line");
        check(BatteryHistory.segmentBetween(points.get(2),points.get(3))==BatteryHistory.Segment.DASHED,
            "connect longer gaps while distinguishing missing readings");
        check(BatteryHistory.nearestForScrub(points,t+m)==points.get(1),"scrub to exact observation");
        check(BatteryHistory.nearestForScrub(points,t+m/2)==points.get(0),"snap ties to earlier reading");
        check(BatteryHistory.nearestForScrub(points,t+5*m)==null,"no made-up battery readings inside a gap");
        check(BatteryHistory.nearestForScrub(points,t+20*m)==null,"no extrapolation after final observation");
        check(BatteryHistory.nearestForScrub(java.util.Collections.emptyList(),t)==null,"no history");
        BatteryHistory.Point first=points.get(0);
        check(BatteryHistory.segmentBetween(first,new BatteryHistory.Point(t+3*m,80))==BatteryHistory.Segment.SOLID,
            "three-minute boundary is solid even at unchanged percentage");
        check(BatteryHistory.segmentBetween(first,new BatteryHistory.Point(t+3*m+1,80))==BatteryHistory.Segment.DASHED,
            "anything beyond the boundary is dashed");
        check(BatteryHistory.segmentBetween(first,first)==BatteryHistory.Segment.NONE&&
              BatteryHistory.segmentBetween(points.get(1),first)==BatteryHistory.Segment.NONE,
            "do not draw non-forward segments");
        check(copy.series("event a",Selection.bit(2),t+8*m).isEmpty(),"hide unselected slots");
        check(copy.series("event b",Selection.ALL,t+8*m).get(0).last().percent==90,"event isolation persisted");
        check(a.get(0).pointsBetween(t+7*m,t+60*m).size()==1,"rolling window leaves old points behind");
        check(a.get(0).pointsBetween(t+9*m,t+69*m).isEmpty(),"visible range expires without new samples");
        check(copy.series("event a",Selection.ALL,t+BatteryHistory.DAY+9*m).isEmpty(),"history expires");
        BatteryHistory backwards=BatteryHistory.load(h.save(t+8*m),t+m);
        check(backwards.series("event a",Selection.ALL,t+m).get(0).last().time==t+m,"drop future readings");
        BatteryHistory moved=new BatteryHistory();
        moved.record("event","same-device",1,"Tablet 1",t,80);
        check(moved.record("event","same-device",2,"Tablet 2",t+1000,80),"move series without requiring a new sample");
        moved=BatteryHistory.load(moved.save(t+1000),t+1000);
        check(moved.series("event",Selection.bit(1),t+1000).isEmpty()&&
            moved.series("event",Selection.bit(2),t+1000).get(0).last().percent==80,"history follows the tablet after reassignment");
        BatteryHistory bound=new BatteryHistory();
        for(int i=0;i<60;i++)bound.record("scope","peer-"+i,1,"Peer",t+i,80);
        check(bound.series("scope",Selection.ALL,t+60).size()==48,"bounded devices");
        System.out.println("Battery history tests passed");
    }
}
