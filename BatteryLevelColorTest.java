package com.evan.batterydirect;

public final class BatteryLevelColorTest {
    private static void check(int level,int color){
        if(BatteryLevelColor.forPercent(level)!=color)
            throw new AssertionError("Unexpected battery color at "+level+"%");
    }

    public static void main(String[] args){
        check(0,BatteryLevelColor.RED);
        check(20,BatteryLevelColor.RED);
        check(21,BatteryLevelColor.YELLOW);
        check(49,BatteryLevelColor.YELLOW);
        check(50,BatteryLevelColor.GREEN);
        check(100,BatteryLevelColor.GREEN);
        System.out.println("Battery level color tests passed");
    }
}
