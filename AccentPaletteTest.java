package com.evan.batterydirect;

public final class AccentPaletteTest {
    private static void check(boolean condition,String what) {
        if(!condition)throw new AssertionError(what);
    }
    public static void main(String[] args) {
        check(AccentPalette.parse(" #33aAfF ")==0xff33aaff,"hex with prefix and mixed case");
        check(AccentPalette.parse("000000")==0xff000000,"hex without prefix");
        for(String bad:new String[]{"#123","#12345678","dog","##123456","123 456",""})
            check(AccentPalette.parse(bad)==null,"reject "+bad);
        check(AccentPalette.hex(AccentPalette.DEFAULT).equals("#126A73"),"default hex");
        for(int r=0;r<256;r+=17)for(int g=0;g<256;g+=17)for(int b=0;b<256;b+=17) {
            int color=0xff000000 | (r<<16) | (g<<8) | b;
            AccentPalette palette=new AccentPalette(color);
            check(palette.selected==color,"exact chosen RGB retained");
            check(AccentPalette.parse(AccentPalette.hex(color))==color,"hex round trip");
            check(AccentPalette.contrast(palette.foreground,palette.tint)>=4.5,"tinted surface contrast");
            check(AccentPalette.contrast(palette.foreground,0xfff3f6fb)>=4.5,"main surface contrast");
        }
        System.out.println("Accent palette tests passed.");
    }
}
