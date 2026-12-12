package com.evan.batterydirect;

import java.util.Locale;

/** Keeps the selected RGB color separate from tones used for legible controls. */
final class AccentPalette {
    static final int DEFAULT=0xff126a73;
    final int selected, foreground, tint, ripple;

    AccentPalette(int rgb) {
        selected=0xff000000 | rgb;
        tint=mix(0xffffffff,selected,0.12);
        int candidate=selected;
        // Match the contrast requirement for small text on the tinted accent surface.
        for(int i=5;Math.min(contrast(candidate,tint),contrast(candidate,0xfff3f6fb))<4.5 && i<=100;i+=5)
            candidate=mix(selected,0xff000000,i/100.0);
        foreground=candidate;
        ripple=0x22000000 | (candidate & 0xffffff);
    }

    static Integer parse(String value) {
        String rgb=value.trim();
        if(rgb.startsWith("#"))rgb=rgb.substring(1);
        if(!rgb.matches("[0-9a-fA-F]{6}"))return null;
        return 0xff000000 | Integer.parseInt(rgb,16);
    }

    static String hex(int color) {
        return String.format(Locale.ROOT,"#%06X",color & 0xffffff);
    }

    private static int channel(int rgb,int shift) {return (rgb >>> shift) & 255;}
    private static int mix(int a,int b,double weight) {
        int mixed=0xff000000;
        for(int shift=0;shift<=16;shift+=8)
            mixed|=((int)Math.round(channel(a,shift)*(1-weight)+channel(b,shift)*weight))<<shift;
        return mixed;
    }
    private static double linear(int value) {
        double v=value/255.0;
        return v<=0.04045?v/12.92:Math.pow((v+0.055)/1.055,2.4);
    }
    private static double luminance(int color) {
        return 0.2126*linear(channel(color,16))+0.7152*linear(channel(color,8))+0.0722*linear(channel(color,0));
    }
    static double contrast(int first,int second) {
        double a=luminance(first),b=luminance(second);
        return (Math.max(a,b)+0.05)/(Math.min(a,b)+0.05);
    }
}
