package com.evan.batterydirect;

/** Semantic screen colors, shared by the dashboard, settings, history and scanner. */
final class UiColors {
    static final UiColors LIGHT=new UiColors(false,0xfff4f6f9,0xffffffff,0xff142235,0xff526479,
        0xffdce3eb,0xffe6ebf1,0xffac3027,0xffffebe9,0xffe9b6b1,0xffecf0f4);
    static final UiColors DARK=new UiColors(true,0xff111821,0xff1b2532,0xffeef3fa,0xffaebed0,
        0xff374554,0xff263343,0xffffa59d,0xff492b30,0xff865550,0xff283543);
    final boolean dark;
    final int surface,card,ink,subtle,border,rail,alert,alertTint,alertBorder,grid;

    private UiColors(boolean dark,int surface,int card,int ink,int subtle,int border,int rail,
                     int alert,int alertTint,int alertBorder,int grid){
        this.dark=dark;this.surface=surface;this.card=card;this.ink=ink;this.subtle=subtle;
        this.border=border;this.rail=rail;this.alert=alert;this.alertTint=alertTint;
        this.alertBorder=alertBorder;this.grid=grid;
    }

    int battery(int percent){
        if(!dark)return BatteryLevelColor.forPercent(percent);
        return percent<=20?0xffffa59d:percent<50?0xfff6d76b:0xff84dfa7;
    }
}
