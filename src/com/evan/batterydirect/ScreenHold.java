package com.evan.batterydirect;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.PowerManager;
import android.os.SystemClock;
import java.util.function.BooleanSupplier;

/** Lives only for a single foreground tablet reporting session. */
@SuppressWarnings("deprecation")
final class ScreenHold {
    private static final long MAX_HOLD_MS=4*60*60*1000L;
    private final PowerManager power;
    private final KeyguardManager keyguard;
    private final BooleanSupplier allowed;
    private PowerManager.WakeLock lock;
    private long expiresAt;
    private boolean closed;

    ScreenHold(Context context,BooleanSupplier allowed){
        power=context.getSystemService(PowerManager.class);
        keyguard=context.getSystemService(KeyguardManager.class);
        this.allowed=allowed;
    }

    synchronized int apply(int command){
        if(closed)return AwakeProtocol.UNAVAILABLE;
        if(!allowed.getAsBoolean()){release();return AwakeProtocol.OPT_IN;}
        if(command==AwakeProtocol.DISABLE){release();return AwakeProtocol.OFF;}
        boolean interactive=power.isInteractive()&&(keyguard==null||!keyguard.isKeyguardLocked());
        if(!interactive || SystemClock.elapsedRealtime()>=expiresAt)release();
        if(command==AwakeProtocol.ENABLE){
            if(!interactive)return AwakeProtocol.SCREEN_OFF;
            if(lock==null){
                try{
                    if(!power.isWakeLockLevelSupported(PowerManager.SCREEN_DIM_WAKE_LOCK))
                        return AwakeProtocol.UNAVAILABLE;
                    // Keep an already-interactive display on while another app has focus.
                    // Deliberately omit ACQUIRE_CAUSES_WAKEUP and ON_AFTER_RELEASE.
                    lock=power.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK,"TournamentBattery:StayAwake");
                    lock.setReferenceCounted(false);
                    lock.acquire(MAX_HOLD_MS);
                    expiresAt=SystemClock.elapsedRealtime()+MAX_HOLD_MS;
                }catch(RuntimeException e){release();return AwakeProtocol.UNAVAILABLE;}
            }
        }
        return lock!=null&&lock.isHeld()?AwakeProtocol.ON:AwakeProtocol.OFF;
    }

    synchronized void release(){
        if(lock!=null){
            try {if(lock.isHeld())lock.release();} catch(RuntimeException ignored){}
            finally{lock=null;expiresAt=0;}
        }
    }

    synchronized void close(){closed=true;release();}
}
