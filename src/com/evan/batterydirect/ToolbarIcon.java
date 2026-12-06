package com.evan.batterydirect;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** A small monochrome navigation menu or QR shortcut glyph. */
final class ToolbarIcon extends Drawable {
    private final boolean qr;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);

    ToolbarIcon(boolean qr,int color){this.qr=qr;paint.setColor(color);}

    @Override public void draw(Canvas canvas){
        Rect b=getBounds();
        float size=Math.min(b.width(),b.height()),scale=size/24f;
        canvas.save();
        canvas.translate(b.exactCenterX()-size/2,b.exactCenterY()-size/2);
        canvas.scale(scale,scale);
        if(qr){
            finder(canvas,3,3);finder(canvas,14,3);finder(canvas,3,14);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRect(14,14,17,17,paint);canvas.drawRect(18,18,21,21,paint);
            canvas.drawRect(19,14,21,16,paint);canvas.drawRect(14,19,16,21,paint);
        }else{
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2);paint.setStrokeCap(Paint.Cap.ROUND);
            for(int y=6;y<=18;y+=6)canvas.drawLine(4,y,20,y,paint);
        }
        canvas.restore();
    }

    private void finder(Canvas c,float x,float y){
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.5f);
        c.drawRect(x+.75f,y+.75f,x+6.25f,y+6.25f,paint);
        paint.setStyle(Paint.Style.FILL);c.drawRect(x+2.6f,y+2.6f,x+4.4f,y+4.4f,paint);
    }
    @Override public void setAlpha(int value){paint.setAlpha(value);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
