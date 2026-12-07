package com.evan.batterydirect;

public final class BatteryRuntimeTest {
    private static final long M=60_000L;

    private static void check(boolean good,String message){
        if(!good)throw new AssertionError(message);
    }

    private static BatteryRuntime steady(){
        BatteryRuntime runtime=new BatteryRuntime();
        for(int i=0;i<=20;i++)runtime.record(i*M,80-i/2,false);
        return runtime;
    }

    public static void main(String[] ignored){
        BatteryRuntime runtime=steady();
        int remaining=runtime.minutesLeft(20*M,true);
        check(remaining>=136&&remaining<=142,"Steady drain should estimate about 140 minutes");
        check(runtime.changeLabel(20*M,true).equals("80% → 70% since first reading"),"Initial on-battery baseline");
        check(runtime.changeLabel(20*M,false).isEmpty(),"No change for duplicate or stale slots");
        check(runtime.minutesLeft(20*M,false)==-1,"Stale and duplicate slots must not display estimates");
        check(runtime.minutesLeft(24*M,true)==-1,"No estimate after missing reports");
        runtime.record(21*M,70,true);
        check(runtime.minutesLeft(21*M,true)==-1,"Plugged in clears the trend");
        check(runtime.changeLabel(21*M,true).isEmpty(),"No baseline while plugged");
        runtime.record(22*M,69,false);
        runtime.record(23*M,66,false);
        check(runtime.changeLabel(23*M,true).equals("69% → 66% since unplugging"),"New baseline after unplugging");
        runtime.record(27*M,62,false);
        check(runtime.changeLabel(27*M,true).equals("No change since first reading"),"Do not claim past unplugging after a gap");
        check(runtime.minutesLeft(22*M,true)==-1,"Unplugging cannot reuse trend before charge");

        runtime=steady();runtime.record(24*M,67,false);
        check(runtime.minutesLeft(24*M,true)==-1,"Offline gap resets the trend even on a fresh reading");
        runtime=steady();runtime.record(21*M,71,false);
        check(runtime.minutesLeft(21*M,true)==-1,"A rise starts a new trend");

        runtime=new BatteryRuntime();
        for(int i=0;i<=60;i++)runtime.record(i*M,80-(i==60?3:0),false);
        check(runtime.minutesLeft(60*M,true)==-1,"A single late drop is not a steady trend");
        runtime=new BatteryRuntime();
        for(int i=0;i<=10;i++)runtime.record(i*M,80-i,false);
        check(runtime.minutesLeft(10*M,true)==-1,"Require enough elapsed time");

        runtime=new BatteryRuntime();
        for(int i=0;i<=100;i++)runtime.record(i*M,79-Math.min(i,21)/2,false);
        check(runtime.minutesLeft(100*M,true)==-1,"Old drain does not determine current runtime");

        check(BatteryRuntime.label(-1).isEmpty(),"Unavailable estimate should not show a label");
        check(BatteryRuntime.label(139).equals("Est. 2 h 15 min left"),"Round long estimates");
        check(BatteryRuntime.label(4).equals("Est. under 5 min left"),"Describe short estimates");
        System.out.println("BatteryRuntimeTest passed");
    }
}
