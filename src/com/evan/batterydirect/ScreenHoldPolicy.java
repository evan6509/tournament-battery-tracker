package com.evan.batterydirect;

/** A session's manual pause survives power transitions, but not a new reporting session. */
final class ScreenHoldPolicy {
    private boolean onBattery;
    private boolean paused;
    private boolean screenOff;

    void setPower(Boolean plugged){onBattery=Boolean.FALSE.equals(plugged);}
    void screenOff(){screenOff=true;}
    void screenOn(){screenOff=false;}
    void pause(boolean value){paused=value;}

    boolean shouldHold(boolean enabled,boolean interactive){
        return enabled&&onBattery&&!paused&&!screenOff&&interactive;
    }
}
