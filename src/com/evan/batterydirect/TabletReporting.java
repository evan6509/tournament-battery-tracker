package com.evan.batterydirect;

final class TabletReporting {
    private TabletReporting(){}

    static boolean configured(boolean tablet,int slot,boolean qr,String token,String event){
        if(!tablet||Selection.bit(slot)==0)return false;
        return qr?token!=null&&Protocol.valid(token):event!=null&&Protocol.valid(event);
    }
}
