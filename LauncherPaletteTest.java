package com.evan.batterydirect;

public final class LauncherPaletteTest {
    private static void expect(int rgb,LauncherPalette expected) {
        LauncherPalette actual=LauncherPalette.closest(rgb);
        if(actual!=expected)throw new AssertionError(AccentPalette.hex(rgb)+": "+actual+" instead of "+expected);
    }
    public static void main(String[] args) {
        for(LauncherPalette preset:LauncherPalette.values()) {
            expect(preset.reference,preset);
            expect(0xff000000|preset.reference,preset);
        }
        expect(AccentPalette.DEFAULT,LauncherPalette.TEAL);
        expect(0x000000,LauncherPalette.CHARCOAL);
        expect(0x777777,LauncherPalette.GRAY);
        expect(0xffffff,LauncherPalette.WHITE);
        expect(0xff2222,LauncherPalette.RED);
        expect(0xff8800,LauncherPalette.ORANGE);
        expect(0x3366ff,LauncherPalette.BLUE);
        expect(0x9944dd,LauncherPalette.PURPLE);
        System.out.println("Launcher preset tests passed.");
    }
}
