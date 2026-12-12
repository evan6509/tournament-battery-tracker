package com.evan.batterydirect;

/** The closest shipped launcher icon, measured in perceptual OKLab color space. */
enum LauncherPalette {
    TEAL("Teal",0x126a73),
    RED("Red",0xe53b48),
    ORANGE("Orange",0xf77d23),
    YELLOW("Yellow",0xf7d143),
    LIME("Lime",0xa5d63b),
    GREEN("Green",0x29ac5b),
    CYAN("Cyan",0x20c9e8),
    BLUE("Blue",0x3068ee),
    INDIGO("Indigo",0x4942a9),
    PURPLE("Purple",0xa04be2),
    PINK("Pink",0xe650a9),
    CHARCOAL("Charcoal",0x191919),
    GRAY("Gray",0x808080),
    WHITE("White",0xf5f5f5);

    final String label;
    final int reference;
    private final double[] lab;
    private static final LauncherPalette[] PRESETS=values();

    LauncherPalette(String label,int reference) {
        this.label=label;this.reference=reference;this.lab=toLab(reference);
    }

    static LauncherPalette closest(int rgb) {
        double[] sample=toLab(rgb);
        LauncherPalette best=TEAL;
        double bestDistance=Double.POSITIVE_INFINITY;
        for(LauncherPalette preset:PRESETS) {
            double dL=sample[0]-preset.lab[0],dA=sample[1]-preset.lab[1],dB=sample[2]-preset.lab[2];
            double distance=dL*dL+dA*dA+dB*dB;
            if(distance<bestDistance){bestDistance=distance;best=preset;}
        }
        return best;
    }

    private static double linear(int channel) {
        double v=channel/255.0;
        return v<=0.04045?v/12.92:Math.pow((v+0.055)/1.055,2.4);
    }

    private static double[] toLab(int rgb) {
        double r=linear((rgb>>>16)&255),g=linear((rgb>>>8)&255),b=linear(rgb&255);
        double l=Math.cbrt(0.4122214708*r+0.5363325363*g+0.0514459929*b);
        double m=Math.cbrt(0.2119034982*r+0.6806995451*g+0.1073969566*b);
        double s=Math.cbrt(0.0883024619*r+0.2817188376*g+0.6299787005*b);
        return new double[]{
            0.2104542553*l+0.7936177850*m-0.0040720468*s,
            1.9779984951*l-2.4285922050*m+0.4505937099*s,
            0.0259040371*l+0.7827717662*m-0.8086757660*s
        };
    }
}
