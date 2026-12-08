package com.evan.batterydirect;

final class TabletNames {
    private TabletNames(){}

    static String key(String event,String qr,int slot){
        if(qr!=null&&Protocol.valid(qr))return "dashboard_name_qr_"+Protocol.group(qr);
        return "dashboard_name_event_"+Selection.storageKey(event)+"_"+slot;
    }

    static String defaultName(int slot){return "Tablet "+slot;}

    static String display(int slot,String override){
        return override.trim().isEmpty()?defaultName(slot):override.trim();
    }

    static String withSlot(int slot,String name){
        return name.equals(defaultName(slot))?name:name+"  •  #"+slot;
    }
}
