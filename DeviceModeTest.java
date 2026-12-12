package com.evan.batterydirect;

public final class DeviceModeTest {
    private static void expect(Boolean saved,int width,boolean tablet) {
        if(DeviceMode.initialTabletMode(saved,width)!=tablet)
            throw new AssertionError("Mode for saved="+saved+", smallestWidthDp="+width);
    }

    public static void main(String[] args) {
        expect(null,0,false); // Unknown width is conservative.
        expect(null,360,false);
        expect(null,599,false);
        expect(null,600,true);
        expect(null,800,true);
        expect(true,360,true);  // Saved tablet stays reporting on a narrow device or window.
        expect(false,800,false); // Saved dashboard stays dashboard on a tablet-sized display.
        expect(true,0,true);
        expect(false,600,false);
        System.out.println("Device mode defaults and saved overrides passed.");
    }
}
