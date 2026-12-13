package com.evan.batterydirect;

final class TabletReporting {
    private TabletReporting(){}

    static boolean configured(boolean tablet,int slot,boolean qr,String token,String event){
        if(!tablet||Selection.bit(slot)==0)return false;
        return qr?Protocol.valid(token):Protocol.validEvent(event);
    }
}
