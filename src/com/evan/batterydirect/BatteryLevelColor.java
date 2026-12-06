package com.evan.batterydirect;

/** Colors for fresh dashboard readings, chosen for contrast on white cards. */
final class BatteryLevelColor {
    static final int RED=0xffb3261e, YELLOW=0xff826200, GREEN=0xff17663a;

    private BatteryLevelColor(){}

    static int forPercent(int percent){
        return percent<=20?RED:percent<50?YELLOW:GREEN;
    }
}
