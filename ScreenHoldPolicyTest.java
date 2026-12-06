package com.evan.batterydirect;

public final class ScreenHoldPolicyTest {
    private static void check(boolean condition,String phase){
        if(!condition)throw new AssertionError(phase);
    }
    public static void main(String[] args){
        ScreenHoldPolicy p=new ScreenHoldPolicy();
        check(!p.shouldHold(true,true),"no hold until power state is known");
        p.setPower(false);
        check(p.shouldHold(true,true),"automatic on battery");
        check(!p.shouldHold(false,true),"tablet can opt out");
        p.setPower(true);
        check(!p.shouldHold(true,true),"release on external power");
        p.setPower(false);
        check(p.shouldHold(true,true),"resume unplugged");
        p.screenOff();
        check(!p.shouldHold(true,true),"power button wins even before OS interactivity updates");
        p.setPower(true);p.setPower(false);
        check(!p.shouldHold(true,false),"unplugging never wakes screen");
        p.screenOn();
        check(!p.shouldHold(true,false),"locked screen does not get held");
        check(p.shouldHold(true,true),"resume after user unlock");
        p.pause(true);
        p.setPower(true);p.setPower(false);
        check(!p.shouldHold(true,true),"manual pause survives charger cycling");
        p.pause(false);
        check(p.shouldHold(true,true),"manual resume");
        p.setPower(null);
        check(!p.shouldHold(true,true),"missing power state is fail-safe");
        check(!new ScreenHoldPolicy().shouldHold(true,true),"closed session state is not reused");
        System.out.println("Screen hold power policy passed");
    }
}
