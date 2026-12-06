package com.evan.batterydirect;

import android.app.KeyguardManager;
import android.app.admin.DeviceAdminReceiver;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

/** Optional administrator with only Android's force-lock policy. */
public final class TabletLockAdmin extends DeviceAdminReceiver {
    static final String OPT_IN="lock_approved_qr_route";

    static ComponentName component(Context c){return new ComponentName(c,TabletLockAdmin.class);}
    static boolean active(Context c){
        DevicePolicyManager manager=c.getSystemService(DevicePolicyManager.class);
        return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_DEVICE_ADMIN)&&
            manager!=null&&manager.isAdminActive(component(c));
    }
    static boolean secured(Context c){
        KeyguardManager manager=c.getSystemService(KeyguardManager.class);
        return manager!=null&&manager.isDeviceSecure();
    }
    static String route(int slot,String token){return slot+":"+token;}
    static String currentRoute(SharedPreferences p){
        String key=p.getString("tablet_qr_token","");
        int slot=p.getInt("slot",0);
        return p.getBoolean("tablet",false)&&p.getBoolean("qr_reporter",false)&&
            Selection.bit(slot)!=0&&Protocol.valid(key)?route(slot,key):"";
    }
    static int lock(Context c,SharedPreferences p,int slot,String key){
        String expected=route(slot,key);
        try{
            if(!expected.equals(currentRoute(p))||!expected.equals(p.getString(OPT_IN,""))||!active(c))
                return LockProtocol.OPT_IN;
            if(!secured(c))return LockProtocol.NO_CREDENTIAL;
            c.getSystemService(DevicePolicyManager.class).lockNow();
            return LockProtocol.ACCEPTED;
        }catch(RuntimeException e){return LockProtocol.UNAVAILABLE;}
    }
    @Override public void onDisabled(Context c,Intent i){
        c.getSharedPreferences("setup",Context.MODE_PRIVATE).edit().remove(OPT_IN).apply();
    }
}
