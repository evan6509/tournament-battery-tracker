package com.evan.batterydirect;

final class TabletNames {
    private TabletNames(){}

    static String key(String event,String qr,int slot){
        if(qr!=null&&Protocol.valid(qr))return "dashboard_name_qr_"+Protocol.group(qr);
        return "dashboard_name_event_"+Selection.storageKey(event)+"_"+slot;
    }

    static String display(int slot,String reported,String override){
        if(!override.trim().isEmpty())return override.trim();
        if(!reported.trim().isEmpty())return reported.trim();
        return "Tablet "+slot;
    }

    static String withSlot(int slot,String name){
        return name.equals("Tablet "+slot)?name:name+"  •  #"+slot;
    }
}
