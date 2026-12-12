package com.evan.batterydirect;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;
import java.util.ArrayList;
import java.util.List;

/** Switch launcher entries, never the activity or foreground reporting service. */
final class LauncherIcons {
    static int icon(LauncherPalette preset) {
        switch(preset) {
            case RED:return R.mipmap.ic_launcher_red;
            case ORANGE:return R.mipmap.ic_launcher_orange;
            case YELLOW:return R.mipmap.ic_launcher_yellow;
            case LIME:return R.mipmap.ic_launcher_lime;
            case GREEN:return R.mipmap.ic_launcher_green;
            case CYAN:return R.mipmap.ic_launcher_cyan;
            case BLUE:return R.mipmap.ic_launcher_blue;
            case INDIGO:return R.mipmap.ic_launcher_indigo;
            case PURPLE:return R.mipmap.ic_launcher_purple;
            case PINK:return R.mipmap.ic_launcher_pink;
            case CHARCOAL:return R.mipmap.ic_launcher_charcoal;
            case GRAY:return R.mipmap.ic_launcher_gray;
            case WHITE:return R.mipmap.ic_launcher_white;
            default:return R.mipmap.ic_launcher;
        }
    }

    static boolean apply(Context context,LauncherPalette selected) {
        PackageManager pm=context.getPackageManager();
        ComponentName enable=null;
        List<ComponentName> disable=new ArrayList<>();
        try {
            for(LauncherPalette preset:LauncherPalette.values()) {
                ComponentName component=new ComponentName(context,context.getPackageName()+".Launcher"+preset.label);
                int state=pm.getComponentEnabledSetting(component);
                // Teal is the only entry enabled by default in the manifest.
                boolean active=state==PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                    (state==PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && preset==LauncherPalette.TEAL);
                if(preset==selected && !active)enable=component;
                if(preset!=selected && active)disable.add(component);
            }
            if(enable==null && disable.isEmpty())return true;
            int flags=PackageManager.DONT_KILL_APP;
            if(Build.VERSION.SDK_INT>=33) {
                List<PackageManager.ComponentEnabledSetting> changes=new ArrayList<>();
                if(enable!=null)changes.add(new PackageManager.ComponentEnabledSetting(
                    enable,PackageManager.COMPONENT_ENABLED_STATE_ENABLED,flags));
                for(ComponentName component:disable)changes.add(new PackageManager.ComponentEnabledSetting(
                    component,PackageManager.COMPONENT_ENABLED_STATE_DISABLED,flags));
                pm.setComponentEnabledSettings(changes);
            }else{
                // Enable the new entry first so a failed switch cannot remove the only launch entry.
                if(enable!=null)pm.setComponentEnabledSetting(enable,PackageManager.COMPONENT_ENABLED_STATE_ENABLED,flags);
                for(ComponentName component:disable)
                    pm.setComponentEnabledSetting(component,PackageManager.COMPONENT_ENABLED_STATE_DISABLED,flags);
            }
            return true;
        }catch(IllegalArgumentException | SecurityException e) {
            Log.w("TabletManager","Could not refresh the launcher icon",e);
            return false;
        }
    }

    private LauncherIcons(){}
}
