package com.evan.batterydirect;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Compact line icons, drawn at a common optical weight on a 24-unit grid. */
final class FieldIcon extends Drawable {
    static final int HISTORY=1, BACK=2, TABLET=3, LINK=4, COPY=5, RETRY=6, SETTINGS=7,
        PALETTE=8, EDIT=9, KEY=10, ALERT=11, NOTIFICATIONS=12, CHEVRON=13, BATTERY=14,
        WIFI=15, ETHERNET=16, PLUS=17, LOCK=18, CLOSE=19, MOON=20;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int type;
    FieldIcon(int type,int color){
        this.type=type;paint.setColor(color);paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeWidth(1.85f);
    }
    private void line(Canvas c,float... xy){
        Path p=new Path();p.moveTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2)p.lineTo(xy[i],xy[i+1]);
        c.drawPath(p,paint);
    }
    @Override public void draw(Canvas c){
        Rect b=getBounds();float size=Math.min(b.width(),b.height());
        c.save();c.translate(b.exactCenterX()-size/2,b.exactCenterY()-size/2);c.scale(size/24,size/24);
        switch(type){
            case HISTORY: line(c,3,4,3,20,21,20);line(c,6,15,11,10,15,13,21,6);break;
            case BACK: line(c,20,12,4,12);line(c,11,5,4,12,11,19);break;
            case TABLET: c.drawRoundRect(5,2,19,22,3,3,paint);line(c,11,18,13,18);break;
            case LINK:
                c.rotate(-45,12,12);c.drawRoundRect(1,8,11,16,4,4,paint);
                c.drawRoundRect(13,8,23,16,4,4,paint);line(c,8,12,16,12);break;
            case COPY: c.drawRoundRect(3,4,15,14,2,2,paint);c.drawRoundRect(9,10,21,20,2,2,paint);break;
            case RETRY: c.drawArc(4,4,20,20,205,293,false,paint);line(c,4,3,4,9,10,9);break;
            case SETTINGS:
                line(c,3,7,6,7);c.drawCircle(9,7,3,paint);line(c,12,7,21,7);
                line(c,3,17,12,17);c.drawCircle(15,17,3,paint);line(c,18,17,21,17);break;
            case MOON:
                Path moon=new Path();moon.moveTo(20.5f,15);
                moon.cubicTo(17,22,7,22.5f,3.8f,15.5f);
                moon.cubicTo(.8f,9,5.3f,3,12,3);
                moon.cubicTo(8.9f,8.3f,12.7f,16.2f,20.5f,15);
                moon.close();c.drawPath(moon,paint);break;
            case PALETTE:
                c.drawCircle(12,12,9,paint);c.drawCircle(9,9,1,paint);
                c.drawCircle(15,9,1,paint);c.drawCircle(12,15,1,paint);break;
            case EDIT: line(c,4,20,5,15,17,3,21,7,9,19,4,20);line(c,14,6,18,10);break;
            case KEY: c.drawCircle(8,14,5,paint);line(c,12,10,19,3,22,6);line(c,16,6,19,9);break;
            case ALERT: c.drawCircle(12,12,9,paint);line(c,12,7,12,13);c.drawPoint(12,17,paint);break;
            case NOTIFICATIONS:
                c.drawArc(6,4,18,16,180,180,false,paint);line(c,6,10,6,14,4,17,20,17,18,14,18,10);
                line(c,10,20,14,20);break;
            case CHEVRON: line(c,9,6,15,12,9,18);break;
            case BATTERY:
                c.drawRoundRect(2,6,19,18,2,2,paint);line(c,22,10,22,14);line(c,6,10,6,14);line(c,10,10,10,14);break;
            case WIFI:
                c.drawArc(-2,5,26,33,226,88,false,paint);c.drawArc(3,10,21,28,226,88,false,paint);
                c.drawArc(8,15,16,23,226,88,false,paint);c.drawPoint(12,19,paint);break;
            case ETHERNET:
                line(c,4,4,20,4,20,15,16,15,16,19,8,19,8,15,4,15,4,4);
                for(int x=8;x<=16;x+=4)line(c,x,5,x,9);break;
            case PLUS: line(c,5,12,19,12);line(c,12,5,12,19);break;
            case LOCK: c.drawRoundRect(5,10,19,21,2,2,paint);c.drawArc(8,2,16,11,180,180,false,paint);
                line(c,8,6,8,10);line(c,16,6,16,10);line(c,12,14,12,17);break;
            case CLOSE: line(c,6,6,18,18);line(c,6,18,18,6);break;
        }
        c.restore();
    }
    @Override public void setAlpha(int value){paint.setAlpha(value);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
