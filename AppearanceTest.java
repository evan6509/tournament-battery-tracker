package com.evan.batterydirect;

public final class AppearanceTest {
    private static void check(boolean b,String message){
        if(!b)throw new AssertionError(message);
    }
    private static void contrast(int color,int background,String surface){
        check(AccentPalette.contrast(color,background)>=4.5,surface+" needs readable text");
    }
    public static void main(String[] args){
        check(Appearance.saved(null)==Appearance.LIGHT,"old installs remain light");
        check(Appearance.saved("bogus")==Appearance.LIGHT,"unknown values fall back to light");
        for(Appearance mode:Appearance.values()){
            check(Appearance.saved(mode.name())==mode,"selection can be restored");
            check(mode.isDark(false)==(mode==Appearance.DARK),"light OS theme");
            check(mode.isDark(true)==(mode!=Appearance.LIGHT),"dark OS theme");
        }
        for(UiColors colors:new UiColors[]{UiColors.LIGHT,UiColors.DARK}){
            for(int bg:new int[]{colors.surface,colors.card,colors.rail}){
                contrast(colors.ink,bg,"body");
                contrast(colors.subtle,bg,"secondary text");
            }
            contrast(colors.alert,colors.alertTint,"warning icon");
            contrast(colors.alert,colors.card,"warning text");
            for(int r=0;r<=255;r+=17)for(int g=0;g<=255;g+=17)for(int b=0;b<=255;b+=17){
                int rgb=0xff000000 | r<<16 | g<<8 | b;
                AccentPalette a=new AccentPalette(rgb,colors);
                check(a.selected==rgb,"accent choice remains exact");
                contrast(a.foreground,colors.surface,"accent on page");
                contrast(a.foreground,colors.card,"accent on card");
                contrast(a.foreground,a.tint,"accent on tinted panel");
                contrast(a.onForeground,a.foreground,"filled accent button");
                contrast(colors.subtle,a.tint,"dashboard metric labels");
                contrast(colors.alert,a.tint,"low battery summary");
            }
        }
        for(int p:new int[]{0,20,21,49,50,100})
            contrast(UiColors.DARK.battery(p),UiColors.DARK.card,"dark battery level");
        check(UiColors.DARK.battery(20)!=UiColors.DARK.battery(21),"low threshold stays separate");
        check(UiColors.DARK.battery(49)!=UiColors.DARK.battery(50),"healthy threshold stays separate");
        System.out.println("Appearance tests passed.");
    }
}
