package com.evan.batterydirect;

import java.util.ArrayDeque;

/** In-memory discharge trend for one peer, using elapsed (not wall-clock) time. */
final class BatteryRuntime {
    private static final long MINUTE=60_000L, WINDOW=60*MINUTE, MIN_SPAN=15*MINUTE;
    private static final long MAX_GAP=3*MINUTE;
    private static final int MIN_DROP=3, MAX_MINUTES=24*60;
    private static final class Sample {
        final long at;
        final int percent;
        Sample(long at,int percent){this.at=at;this.percent=percent;}
    }

    private final ArrayDeque<Sample> samples=new ArrayDeque<>();
    private long lastReport=-1;
    private int level,baseline;
    private boolean plugged,sawUnplug;

    private boolean usable(long now,boolean freshAndUnique){
        return freshAndUnique&&lastReport>=0&&!plugged&&now>=lastReport&&now-lastReport<=MAX_GAP;
    }

    String changeLabel(long now,boolean freshAndUnique){
        if(!usable(now,freshAndUnique))
            return "";
        String since=sawUnplug?" since unplugging":" since first reading";
        return baseline==level?"No change"+since:baseline+"% → "+level+"%"+since;
    }

    void reset(){samples.clear();lastReport=-1;plugged=false;sawUnplug=false;}

    void record(long at,int percent,boolean plugged){
        if(at<0||percent<0||percent>100||(lastReport>=0&&at<=lastReport))return;
        boolean continuous=lastReport>=0&&at-lastReport<=MAX_GAP;
        if(plugged||!continuous||this.plugged||percent>level)samples.clear();
        if(!plugged&&(!continuous||this.plugged)){
            baseline=percent;
            sawUnplug=continuous&&this.plugged;
        }
        lastReport=at;level=percent;this.plugged=plugged;
        if(plugged)return;
        while(!samples.isEmpty()&&at-samples.peekFirst().at>WINDOW)samples.removeFirst();
        if(samples.isEmpty()||at-samples.peekLast().at>=MINUTE)
            samples.addLast(new Sample(at,percent));
    }

    int minutesLeft(long now,boolean freshAndUnique){
        if(!usable(now,freshAndUnique)||samples.isEmpty()||level<=0)return -1;
        Sample first=samples.peekFirst(),last=samples.peekLast();
        if(last.at-first.at<MIN_SPAN||first.percent-last.percent<MIN_DROP)return -1;

        // Least squares over minute-spaced samples. R² filters noisy or abrupt changes.
        double x=0,y=0,xx=0,yy=0,xy=0;
        for(Sample point:samples){
            double t=(point.at-first.at)/(double)MINUTE, p=point.percent-first.percent;
            x+=t;y+=p;xx+=t*t;yy+=p*p;xy+=t*p;
        }
        int n=samples.size();
        double varianceX=xx-x*x/n, varianceY=yy-y*y/n, covariance=xy-x*y/n;
        if(varianceX<=0||varianceY<=0||covariance>=0||
            covariance*covariance<0.70*varianceX*varianceY)return -1;
        double minutes=level*varianceX/(-covariance);
        return minutes<=MAX_MINUTES?(int)Math.floor(minutes):-1;
    }

    static String label(int minutes){
        if(minutes<0)return "";
        if(minutes<5)return "Est. under 5 min left";
        int rounded=minutes<60?minutes/5*5:minutes/15*15;
        int hours=rounded/60, remainder=rounded%60;
        return "Est. "+(hours==0?"":hours+" h"+(remainder==0?"":" "))+
            (remainder==0?"":remainder+" min")+" left";
    }
}
