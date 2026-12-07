package com.evan.batterydirect;

public final class TabletNamesTest {
    private static void check(boolean ok){if(!ok)throw new AssertionError("Unexpected tablet name or scope");}

    public static void main(String[] args){
        String a=Protocol.newKey(),b=Protocol.newKey(),qr=Protocol.newKey(),replacement=Protocol.newKey();
        check(TabletNames.display(3,"","").equals("Tablet 3"));
        check(TabletNames.display(3,"Old name","").equals("Old name"));
        check(TabletNames.display(3,"Old name"," Skills ").equals("Skills"));
        check(TabletNames.withSlot(3,"Tablet 3").equals("Tablet 3"));
        check(TabletNames.withSlot(3,"Skills").equals("Skills  •  #3"));
        check(!TabletNames.key(a,null,3).equals(TabletNames.key(b,null,3)));
        check(!TabletNames.key(a,null,3).equals(TabletNames.key(a,null,4)));
        check(TabletNames.key(a,qr,3).equals(TabletNames.key(b,qr,4)));
        check(!TabletNames.key(a,qr,3).equals(TabletNames.key(a,replacement,3)));
        System.out.println("Tablet name tests passed");
    }
}
