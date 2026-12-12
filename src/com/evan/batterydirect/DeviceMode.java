package com.evan.batterydirect;

final class DeviceMode {
    // Use Android's smallest width, not the current orientation or telephony/camera capabilities.
    private static final int TABLET_WIDTH_DP=600;

    static boolean initialTabletMode(Boolean savedTabletMode,int smallestWidthDp) {
        return savedTabletMode!=null?savedTabletMode:smallestWidthDp>=TABLET_WIDTH_DP;
    }

    private DeviceMode(){}
}
