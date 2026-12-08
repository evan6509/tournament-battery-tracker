package com.evan.batterydirect;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** Bounded, local history, separated by dashboard and reporting device. */
final class BatteryHistory {
    static final long MINUTE=60_000L, DAY=24*60*MINUTE, GAP=3*MINUTE;
    private static final long INTERVAL=MINUTE;
    private static final int MAX_SERIES=48, MAX_POINTS=1441;

    static final class Point {
        final long time;
        final int percent;
        Point(long time,int percent){this.time=time;this.percent=percent;}
    }

    static final class Series {
        final String scope,device;
        int slot;
        String label;
        final ArrayDeque<Point> points=new ArrayDeque<>();
        Series(String scope,String device,int slot,String label){
            this.scope=scope;this.device=device;this.slot=slot;this.label=label;
        }
        Point last(){return points.peekLast();}
        List<Point> pointsBetween(long start,long end){
            List<Point> visible=new ArrayList<>();
            for(Point point:points)if(point.time>=start&&point.time<=end)visible.add(point);
            return visible;
        }
    }

    private final Map<String,Series> data=new HashMap<>();
    private static String key(String scope,String device){return scope+"\n"+device;}
    enum Segment { NONE, SOLID, DASHED }

    static Segment segmentBetween(Point a,Point b){
        if(b.time<=a.time)return Segment.NONE;
        return b.time-a.time<=GAP?Segment.SOLID:Segment.DASHED;
    }

    /** Snap only to a real observation within half the maximum continuous gap. */
    static Point nearestForScrub(List<Point> points,long time){
        int low=0,high=points.size();
        while(low<high){
            int mid=(low+high)>>>1;
            if(points.get(mid).time<time)low=mid+1;else high=mid;
        }
        Point before=low>0?points.get(low-1):null;
        Point after=low<points.size()?points.get(low):null;
        Point point=after==null||(before!=null&&time-before.time<=after.time-time)?before:after;
        return point!=null&&Math.abs(point.time-time)<=GAP/2?point:null;
    }

    boolean record(String scope,String device,int slot,String label,long time,int percent){
        if(slot<1||slot>16||percent<0||percent>100||time<0)return false;
        prune(time);
        String id=key(scope,device);
        Series series=data.get(id);
        if(series==null){
            series=new Series(scope,device,slot,label);
            data.put(id,series);
        }
        Point last=series.last();
        if(last!=null&&time<last.time)return false;
        boolean changed=series.slot!=slot||!label.equals(series.label);
        series.slot=slot;
        series.label=label;
        if(last==null||time-last.time>=INTERVAL){
            series.points.addLast(new Point(time,percent));
            if(series.points.size()>MAX_POINTS)series.points.removeFirst();
            changed=true;
        }
        while(data.size()>MAX_SERIES){
            String oldest=Collections.min(data.entrySet(),Comparator.comparingLong(
                e->e.getValue().last().time)).getKey();
            data.remove(oldest);
        }
        return changed;
    }

    List<Series> series(String scope,int mask,long now){
        prune(now);
        List<Series> result=new ArrayList<>();
        for(Series s:data.values())if(scope.equals(s.scope)&&Selection.picked(mask,s.slot))result.add(s);
        result.sort(Comparator.comparingInt((Series s)->s.slot).thenComparing(s->s.device));
        return result;
    }

    private void prune(long now){
        Iterator<Series> it=data.values().iterator();
        while(it.hasNext()){
            Series s=it.next();
            // Drop impossible future readings after a backwards clock correction.
            while(!s.points.isEmpty()&&s.points.peekLast().time>now)s.points.removeLast();
            while(!s.points.isEmpty()&&s.points.peekFirst().time<now-DAY)s.points.removeFirst();
            if(s.points.isEmpty())it.remove();
        }
    }

    private static String encode(String value){
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
    private static String decode(String value){
        return new String(Base64.getUrlDecoder().decode(value),StandardCharsets.UTF_8);
    }

    String save(long now){
        prune(now);
        StringBuilder out=new StringBuilder();
        for(Series s:data.values()){
            out.append(encode(s.scope)).append(',').append(encode(s.device)).append(',')
                .append(s.slot).append(',').append(encode(s.label));
            for(Point p:s.points)out.append(',').append(p.time).append(':').append(p.percent);
            out.append('\n');
        }
        return out.toString();
    }

    static BatteryHistory load(String saved,long now){
        BatteryHistory history=new BatteryHistory();
        if(saved.length()>2_000_000)return history;
        for(String line:saved.split("\n")){
            String[] fields=line.split(",",-1);
            if(fields.length<5||fields.length>MAX_POINTS+4)continue;
            try{
                String scope=decode(fields[0]),device=decode(fields[1]),label=decode(fields[3]);
                int slot=Integer.parseInt(fields[2]);
                if(slot<1||slot>16||scope.length()>128||device.length()>128||label.length()>48)continue;
                Series series=new Series(scope,device,slot,label);
                for(int i=4;i<fields.length;i++){
                    int colon=fields[i].indexOf(':');
                    if(colon<1)continue;
                    long time=Long.parseLong(fields[i].substring(0,colon));
                    int percent=Integer.parseInt(fields[i].substring(colon+1));
                    if(time>=0&&time>=now-DAY&&time<=now&&percent>=0&&percent<=100&&
                        (series.last()==null||time>series.last().time))
                        series.points.addLast(new Point(time,percent));
                }
                if(series.last()!=null&&history.data.size()<MAX_SERIES)
                    history.data.put(key(scope,device),series);
            }catch(IllegalArgumentException ignored){/* Ignore one corrupt series, not the whole file. */}
        }
        return history;
    }
}
