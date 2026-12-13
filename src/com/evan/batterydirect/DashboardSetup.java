package com.evan.batterydirect;

import java.util.HashSet;

/** Local dashboard credential transfer. No history, names, or network addresses leave the phone. */
final class DashboardSetup {
    private static final String PREFIX="VEXBATD:1:";
    private static final int MAX_LENGTH=PREFIX.length()+16+1+4+16*17;
    final String event;
    final int selection;
    final int pairedCount;
    private final String[] tokens;

    DashboardSetup(String event,int selection,String[] tokens){
        if(event==null||(!event.isEmpty()&&!Protocol.validEvent(event))||tokens.length!=17||tokens[0]!=null)
            throw new IllegalArgumentException("Invalid dashboard setup");
        this.event=event;
        this.tokens=tokens.clone();
        int paired=0;
        HashSet<String> seen=new HashSet<>();
        for(int i=1;i<=16;i++){
            String token=this.tokens[i];
            if(token==null)continue;
            if(!Protocol.valid(token)||token.equals(event)||!seen.add(token))
                throw new IllegalArgumentException("Invalid dashboard pairing");
            paired|=Selection.bit(i);
        }
        int eligible=event.isEmpty()?paired:Selection.ALL;
        if(eligible==0||(selection&~eligible)!=0)throw new IllegalArgumentException("Invalid dashboard selection");
        this.selection=selection;
        pairedCount=Integer.bitCount(paired);
    }

    String token(int slot){return tokens[slot];}

    String encode(){
        StringBuilder out=new StringBuilder(PREFIX).append(event).append(':').append(Integer.toHexString(selection));
        for(int i=1;i<=16;i++)out.append(':').append(tokens[i]==null?"":tokens[i]);
        return out.toString();
    }

    static DashboardSetup decode(String text){
        if(text==null||text.length()>MAX_LENGTH||!text.startsWith(PREFIX))return null;
        String[] fields=text.substring(PREFIX.length()).split(":",-1);
        if(fields.length!=18||!fields[1].matches("[0-9a-f]{1,4}"))return null;
        String[] tokens=new String[17];
        for(int i=1;i<=16;i++)if(!fields[i+1].isEmpty())tokens[i]=fields[i+1];
        try{return new DashboardSetup(fields[0],Integer.parseInt(fields[1],16),tokens);}
        catch(IllegalArgumentException e){return null;}
    }
}
