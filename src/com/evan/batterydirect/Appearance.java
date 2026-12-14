package com.evan.batterydirect;

/** The user's local theme choice. Existing installs keep the light appearance by default. */
enum Appearance {
    LIGHT("Light"), DARK("Dark"), SYSTEM("Follow system");

    static final String KEY="appearance";
    final String label;

    Appearance(String label){this.label=label;}

    static Appearance saved(String value){
        for(Appearance mode:values())if(mode.name().equals(value))return mode;
        return LIGHT;
    }

    boolean isDark(boolean systemDark){
        return this==DARK || (this==SYSTEM && systemDark);
    }
}
