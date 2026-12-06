package com.evan.batterydirect;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.PowerManager;
import java.util.function.BooleanSupplier;

/** Lives only for a single foreground tablet reporting session. */
@SuppressWarnings("deprecation")
final class ScreenHold {
    private final PowerManager power;
    private final KeyguardManager keyguard;
    private final BooleanSupplier enabled,remoteAllowed;
    private final ScreenHoldPolicy policy=new ScreenHoldPolicy();
    private PowerManager.WakeLock lock;
    private boolean closed;

    ScreenHold(Context context,BooleanSupplier enabled,BooleanSupplier remoteAllowed){
        power=context.getSystemService(PowerManager.class);
        keyguard=context.getSystemService(KeyguardManager.class);
        this.enabled=enabled;
        this.remoteAllowed=remoteAllowed;
    }

    synchronized void updatePower(Boolean plugged){policy.setPower(plugged);reconcile();}
    synchronized void screenOff(){policy.screenOff();release();}
    synchronized void screenOn(){policy.screenOn();reconcile();}
    synchronized void preferencesChanged(){
        if(!remoteAllowed.getAsBoolean())policy.pause(false);
        reconcile();
    }
    synchronized boolean isHeld(){return lock!=null&&lock.isHeld();}

    private boolean interactive(){
        return power.isInteractive()&&(keyguard==null||!keyguard.isKeyguardLocked());
    }

    synchronized int apply(int command){
        if(closed)return AwakeProtocol.UNAVAILABLE;
        if(!remoteAllowed.getAsBoolean()||!enabled.getAsBoolean())return AwakeProtocol.OPT_IN;
        if(command==AwakeProtocol.DISABLE){policy.pause(true);release();return AwakeProtocol.OFF;}
        if(command==AwakeProtocol.ENABLE){
            if(!interactive())return AwakeProtocol.SCREEN_OFF;
            policy.pause(false);
        }
        return reconcile();
    }

    private int reconcile(){
        if(closed)return AwakeProtocol.UNAVAILABLE;
        if(!policy.shouldHold(enabled.getAsBoolean(),interactive())){release();return AwakeProtocol.OFF;}
        if(!isHeld()){
            try{
                if(!power.isWakeLockLevelSupported(PowerManager.SCREEN_DIM_WAKE_LOCK))
                    return AwakeProtocol.UNAVAILABLE;
                // No wake-up flag: never turn on a sleeping screen. Charging releases
                // this lock so Android's plugged-in screen policy remains in charge.
                lock=power.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK,"TournamentBattery:StayAwake");
                lock.setReferenceCounted(false);
                lock.acquire();
            }catch(RuntimeException e){release();return AwakeProtocol.UNAVAILABLE;}
        }
        return AwakeProtocol.ON;
    }

    private void release(){
        if(lock!=null){
            try {if(lock.isHeld())lock.release();} catch(RuntimeException ignored){}
            finally{lock=null;}
        }
    }

    synchronized void close(){closed=true;release();}
}
