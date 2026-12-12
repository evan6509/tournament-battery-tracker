package com.evan.batterydirect;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Shared layout and control styles. No AndroidX dependency on the older event tablets. */
final class FieldUi {
    static final int SURFACE=0xfff4f6f9, INK=0xff142235, SUBTLE=0xff526479;
    static final int BORDER=0xffdce3eb, RAIL=0xffe6ebf1, ALERT=0xffac3027;
    private final Context context;
    private final float density;

    FieldUi(Context context){
        this.context=context;
        density=context.getResources().getDisplayMetrics().density;
    }
    int dp(int n){return Math.round(n*density);}
    LinearLayout row(){
        LinearLayout row=new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBaselineAligned(false);
        return row;
    }
    LinearLayout column(){
        LinearLayout view=new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }
    LinearLayout.LayoutParams flex(){return new LinearLayout.LayoutParams(0,-2,1);}
    LinearLayout.LayoutParams gap(int top,int bottom){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.setMargins(0,dp(top),0,dp(bottom));return lp;
    }
    GradientDrawable shape(int fill,int outline,int radius){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(fill);bg.setCornerRadius(dp(radius));
        if(outline!=0)bg.setStroke(dp(1),outline);
        return bg;
    }
    RippleDrawable touch(int fill,int outline,int radius,AccentPalette accent){
        return new RippleDrawable(ColorStateList.valueOf(accent.ripple),
            shape(fill,outline,radius),shape(Color.WHITE,0,radius));
    }
    TextView label(String value,int size,int color){
        TextView view=new TextView(context);
        view.setText(value);view.setTextSize(size);view.setTextColor(color);
        view.setIncludeFontPadding(false);
        view.setLineSpacing(0,1.09f);
        return view;
    }
    TextView heading(String value,int size){
        TextView title=label(value,size,INK);title.setTypeface(null,Typeface.BOLD);
        title.setLetterSpacing(-0.018f);
        if(Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        return title;
    }
    TextView metric(LinearLayout bar,String name){
        LinearLayout col=column();col.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView value=heading("0",25);
        value.setGravity(Gravity.CENTER);
        if(Build.VERSION.SDK_INT>=28)value.setAccessibilityHeading(false);
        value.setFontFeatureSettings("tnum");
        TextView caption=label(name,13,SUBTLE);
        caption.setGravity(Gravity.CENTER);caption.setPadding(dp(2),dp(3),dp(2),0);
        col.addView(value);col.addView(caption);bar.addView(col,flex());
        return value;
    }
    void separator(LinearLayout parent,boolean vertical){
        View rule=new View(context);rule.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        rule.setBackgroundColor(BORDER);
        parent.addView(rule,new LinearLayout.LayoutParams(vertical?dp(1):-1,vertical?dp(32):dp(1)));
    }
    void segment(TextView v,boolean selected,AccentPalette accent){
        v.setBackground(touch(selected?Color.WHITE:Color.TRANSPARENT,0,12,accent));
        v.setTextColor(selected?accent.foreground:SUBTLE);
        v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        v.setGravity(Gravity.CENTER);v.setTextSize(15);v.setMinWidth(0);
        v.setPadding(dp(5),dp(8),dp(5),dp(8));v.setMinHeight(dp(48));
        v.setElevation(selected?dp(1):0);
    }
    void rail(LinearLayout group){
        group.setBackground(shape(RAIL,0,16));
        group.setPadding(dp(4),dp(4),dp(4),dp(4));
    }
    void button(Button button,int fill,int text,int stroke,AccentPalette accent){
        button.setStateListAnimator(null);
        button.setBackgroundTintList(null);
        button.setBackground(touch(fill,stroke,13,accent));
        button.setAllCaps(false);button.setTextColor(text);button.setTextSize(15);
        button.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        button.setMinHeight(dp(48));button.setMinWidth(0);
        button.setPadding(dp(14),dp(9),dp(14),dp(9));
    }
    void toggle(Switch toggle,AccentPalette accent){
        int[][] states={{-android.R.attr.state_enabled},{android.R.attr.state_checked},{}};
        toggle.setThumbTintList(new ColorStateList(states,new int[]{0xffa9b5c0,accent.foreground,Color.WHITE}));
        toggle.setTrackTintList(new ColorStateList(states,new int[]{0xffbdc8d1,0x78000000|(accent.foreground & 0xffffff),0xff8492a3}));
        toggle.setMinHeight(dp(48));toggle.setTextColor(INK);toggle.setTextSize(14);
        toggle.setSwitchPadding(dp(8));
    }
    void field(EditText field,AccentPalette accent){
        field.setMinHeight(dp(48));field.setTextSize(16);
        field.setBackground(shape(SURFACE,BORDER,12));
        field.setPadding(dp(13),dp(10),dp(13),dp(10));
        field.setHighlightColor(0x45000000|(accent.foreground&0xffffff));
        field.setTextColor(INK);field.setHintTextColor(SUBTLE);
    }
    void card(LinearLayout panel){
        panel.setPadding(dp(16),dp(13),dp(16),dp(13));
        panel.setBackground(shape(Color.WHITE,BORDER,17));
    }
    void glyph(TextView v,int type,int color,int size){
        FieldIcon icon=new FieldIcon(type,color);
        icon.setBounds(0,0,dp(size),dp(size));
        v.setCompoundDrawablesRelative(icon,null,null,null);
        v.setCompoundDrawablePadding(dp(7));
    }
}
