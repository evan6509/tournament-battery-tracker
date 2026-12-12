package com.evan.batterydirect;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.View;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Draw a 0–100% timeline, using dashed lines where readings are missing. */
final class BatteryPlot extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<BatteryHistory.Point> points;
    private final long start,end;
    private final float density,labelSize;
    private final String[] ticks=new String[3];
    private final TextView reading;
    private final String lastReading;
    private final java.text.DateFormat clock;
    private final int touchSlop,accent;
    private float plotLeft,plotRight,downX,downY;
    private long cursorTime;
    private BatteryHistory.Point cursorPoint;
    private boolean touching,horizontal,active;

    BatteryPlot(Context c,List<BatteryHistory.Point> samples,long start,long end,TextView reading,int accent){
        super(c);this.accent=accent;
        points=new ArrayList<>(samples);
        this.start=start;this.end=end;
        density=getResources().getDisplayMetrics().density;
        labelSize=TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,11,getResources().getDisplayMetrics());
        this.reading=reading;lastReading=reading.getText().toString();
        clock=DateFormat.getTimeFormat(c);
        touchSlop=ViewConfiguration.get(c).getScaledTouchSlop();
        setClickable(true);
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
        plotLeft=left;plotRight=right;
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
        paint.setColor(accent);paint.setStrokeWidth(2.6f*density);paint.setStrokeCap(Paint.Cap.ROUND);
        BatteryHistory.Point previous=null;
        float lastX=0,lastY=0;
        for(BatteryHistory.Point p:points){
            float x=left+span*(p.time-start)/(end-start);
            float y=bottom-height*p.percent/100f;
            if(previous==null){
                canvas.drawCircle(x,y,2.7f*density,paint);
            }else{
                switch(BatteryHistory.segmentBetween(previous,p)){
                    case SOLID:
                        canvas.drawLine(lastX,lastY,x,y,paint);
                        break;
                    case DASHED:
                        drawGap(canvas,lastX,lastY,x,y);
                        canvas.drawCircle(lastX,lastY,2.7f*density,paint);
                        canvas.drawCircle(x,y,2.7f*density,paint);
                        break;
                    case NONE:
                        canvas.drawCircle(x,y,2.7f*density,paint);
                        break;
                }
            }
            previous=p;lastX=x;lastY=y;
        }
        if(previous!=null)canvas.drawCircle(lastX,lastY,3.3f*density,paint);
        if(active){
            float x=left+span*(cursorTime-start)/(end-start);
            paint.setStrokeWidth(1.3f*density);paint.setColor(0xff40556a);
            canvas.drawLine(x,top,x,bottom,paint);
            if(cursorPoint!=null){
                float y=bottom-height*cursorPoint.percent/100f;
                paint.setColor(0xffffffff);canvas.drawCircle(x,y,6*density,paint);
                paint.setColor(accent);canvas.drawCircle(x,y,4*density,paint);
            }
        }
    }
    boolean isScrubbing(){return touching;}

    private void moveCursor(float x){
        float fraction=Math.max(0,Math.min(1,(x-plotLeft)/(plotRight-plotLeft)));
        long requested=start+Math.round((end-start)*(double)fraction);
        cursorPoint=BatteryHistory.nearestForScrub(points,requested);
        cursorTime=cursorPoint==null?requested:cursorPoint.time;
        String time=clock.format(new java.util.Date(cursorTime));
        reading.setText(cursorPoint==null?"No reading at "+time:cursorPoint.percent+"% at "+time);
        active=true;invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent event){
        if(plotRight<=plotLeft)return super.onTouchEvent(event);
        float x=event.getX(),y=event.getY();
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                touching=true;horizontal=false;downX=x;downY=y;
                return true;
            case MotionEvent.ACTION_MOVE:
                if(!touching)return false;
                if(!horizontal){
                    float dx=Math.abs(x-downX),dy=Math.abs(y-downY);
                    if(dx<touchSlop||dx<=dy)return true;
                    horizontal=true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                moveCursor(x);return true;
            case MotionEvent.ACTION_UP:
                touching=false;
                if(!horizontal)performClick();
                moveCursor(x);
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            case MotionEvent.ACTION_CANCEL:
                touching=false;horizontal=false;active=false;
                reading.setText(lastReading);invalidate();
                return true;
            default:return true;
        }
    }

    @Override public boolean performClick(){super.performClick();return true;}

    private void drawGap(Canvas canvas,float x1,float y1,float x2,float y2){
        // Use ordinary line segments so dashes also draw on hardware canvases before API 28.
        float dx=x2-x1,dy=y2-y1,length=(float)Math.hypot(dx,dy);
        if(length==0)return;
        int count=Math.max(1,(int)Math.ceil(length/(9*density)));
        paint.setColor(accent);
        paint.setStrokeCap(Paint.Cap.BUTT);
        for(int i=0;i<count;i++){
            float from=(i+0.2f)/count,to=(i+0.8f)/count;
            canvas.drawLine(x1+dx*from,y1+dy*from,x1+dx*to,y1+dy*to,paint);
        }
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(accent);
    }
}
