package com.evan.batterydirect;

public final class BatteryLevelColorTest {
    private static void check(int level,int color){
        if(BatteryLevelColor.forPercent(level)!=color)
            throw new AssertionError("Unexpected battery color at "+level+"%");
    }

    private static double linear(int channel){
        double value=channel/255.0;
        return value<=.04045?value/12.92:Math.pow((value+.055)/1.055,2.4);
    }

    public static void main(String[] args){
        check(0,BatteryLevelColor.RED);
        check(20,BatteryLevelColor.RED);
        check(21,BatteryLevelColor.YELLOW);
        check(49,BatteryLevelColor.YELLOW);
        check(50,BatteryLevelColor.GREEN);
        check(100,BatteryLevelColor.GREEN);
        int yellow=BatteryLevelColor.YELLOW;
        double luminance=.2126*linear(yellow>>16&255)+.7152*linear(yellow>>8&255)+.0722*linear(yellow&255);
        if(1.05/(luminance+.05)<3)throw new AssertionError("Large bold percentage must contrast with white");
        System.out.println("Battery level color tests passed");
    }
}
