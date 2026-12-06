package com.evan.batterydirect;

public final class DashboardAwakePolicyTest {
    private static void check(boolean condition,String phase){
        if(!condition)throw new AssertionError(phase);
    }
    public static void main(String[] args){
        int[] states={AwakeProtocol.UNSUPPORTED,AwakeProtocol.OPT_IN,AwakeProtocol.OFF,
            AwakeProtocol.ON,AwakeProtocol.SCREEN_OFF,AwakeProtocol.UNAVAILABLE};
        for(int state:states){
            boolean supported=state!=AwakeProtocol.UNSUPPORTED&&state!=AwakeProtocol.OPT_IN;
            check(DashboardAwakePolicy.showSwitch(false,state)==supported,"battery switch "+state);
            check(DashboardAwakePolicy.allowRequest(false,state,true)==supported,"battery enable "+state);
            check(DashboardAwakePolicy.allowRequest(false,state,false)==supported,"battery disable "+state);
            check(DashboardAwakePolicy.showSwitch(true,state)==(state==AwakeProtocol.ON),"power switch "+state);
            check(!DashboardAwakePolicy.allowRequest(true,state,true),"power must never enable "+state);
            check(DashboardAwakePolicy.allowRequest(true,state,false)==(state==AwakeProtocol.ON),"power disable "+state);
        }
        System.out.println("Dashboard awake policy passed");
    }
}
