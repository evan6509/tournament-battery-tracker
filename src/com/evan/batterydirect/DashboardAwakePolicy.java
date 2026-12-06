package com.evan.batterydirect;

/** Dashboard presentation and command policy for the last reported state. */
final class DashboardAwakePolicy {
    static boolean showSwitch(boolean plugged,int state){
        return state!=AwakeProtocol.UNSUPPORTED&&state!=AwakeProtocol.OPT_IN&&
            (!plugged||state==AwakeProtocol.ON);
    }

    static boolean allowRequest(boolean plugged,int state,boolean on){
        return showSwitch(plugged,state)&&(!plugged||(!on&&state==AwakeProtocol.ON));
    }
}
