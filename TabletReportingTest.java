package com.evan.batterydirect;

public final class TabletReportingTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        String token=Protocol.newKey(),event=Protocol.newKey();
        check(TabletReporting.configured(true,1,true,token,""),"previously configured QR tablet");
        check(TabletReporting.configured(true,16,false,"",event),"pre-QR event-code tablet");
        check(!TabletReporting.configured(false,1,true,token,event),"dashboard never reports");
        check(!TabletReporting.configured(true,0,true,token,event),"role alone does not configure a tablet");
        check(!TabletReporting.configured(true,17,false,token,event),"invalid slot");
        check(!TabletReporting.configured(true,3,true,"",event),"QR configuration needs a QR token");
        check(!TabletReporting.configured(true,3,false,token,""),"manual configuration needs an event code");
        check(TabletNames.display(3,"").equals("Tablet 3"),"default is generated from current slot");
        check(TabletNames.display(3,"Skills").equals("Skills"),"only explicit dashboard nickname overrides default");
        System.out.println("Tablet reporting eligibility and naming tests passed");
    }
}
