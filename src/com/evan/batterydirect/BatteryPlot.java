package com.evan.batterydirect;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/** Draw an honest 0–100% timeline; never interpolate across missing reports. */
final class BatteryPlot extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<BatteryHistory.Point> points;
    private final long start,end;
    private final float density,labelSize;
    private final String[] ticks=new String[3];

    BatteryPlot(Context c,List<BatteryHistory.Point> samples,long start,long end){
        super(c);
        points=new ArrayList<>(samples);
        this.start=start;this.end=end;
        density=getResources().getDisplayMetrics().density;
        labelSize=TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,11,getResources().getDisplayMetrics());
        java.text.DateFormat clock=DateFormat.getTimeFormat(c);
        for(int i=0;i<3;i++)ticks[i]=clock.format(new java.util.Date(start+(end-start)*i/2));
        BatteryHistory.Point first=points.get(0),last=points.get(points.size()-1);
        int low=100,high=0;
        for(BatteryHistory.Point point:points){low=Math.min(low,point.percent);high=Math.max(high,point.percent);}
        setContentDescription("Battery history: "+first.percent+" percent at the first reading, "+
            last.percent+" percent at the last reading, range "+low+" to "+high+" percent.");
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        paint.setTextSize(labelSize);paint.setStrokeWidth(density);
        float left=paint.measureText("100%")+10*density,right=getWidth()-10*density;
        float top=labelSize,bottom=getHeight()-labelSize-13*density;
        if(right<=left||bottom<=top)return;
        float span=right-left,height=bottom-top;
        for(int percent=0;percent<=100;percent+=25){
            float y=bottom-height*percent/100f;
            paint.setColor(0xffd9e3eb);canvas.drawLine(left,y,right,y,paint);
            if(percent%50==0){
                paint.setColor(0xff40556a);paint.setTextAlign(Paint.Align.LEFT);
                canvas.drawText(percent+"%",0,y+labelSize/3,paint);
            }
        }
        paint.setColor(0xff40556a);
        float tickY=bottom+labelSize+7*density;
        for(int i=0;i<3;i++){
            paint.setTextAlign(i==0?Paint.Align.LEFT:i==2?Paint.Align.RIGHT:Paint.Align.CENTER);
            if(i!=1||(paint.measureText(ticks[0])+paint.measureText(ticks[1])+paint.measureText(ticks[2])+20*density<span))
                canvas.drawText(ticks[i],left+span*i/2,tickY,paint);
        }
        paint.setColor(0xff126a73);paint.setStrokeWidth(2.6f*density);paint.setStrokeCap(Paint.Cap.ROUND);
        BatteryHistory.Point previous=null;
        float lastX=0,lastY=0;
        for(BatteryHistory.Point p:points){
            float x=left+span*(p.time-start)/(end-start);
            float y=bottom-height*p.percent/100f;
            if(previous!=null&&BatteryHistory.joins(previous,p))
                canvas.drawLine(lastX,lastY,x,y,paint);
            else canvas.drawCircle(x,y,2.7f*density,paint);
            previous=p;lastX=x;lastY=y;
        }
        if(previous!=null)canvas.drawCircle(lastX,lastY,3.3f*density,paint);
    }
}
