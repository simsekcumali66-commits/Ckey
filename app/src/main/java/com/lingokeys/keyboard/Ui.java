package com.lingokeys.keyboard;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.widget.TextView;

final class Ui {
    static final int INK = Color.rgb(17,28,36), PANEL = Color.rgb(29,44,53);
    static final int KEY = Color.rgb(47,65,74), KEY_ALT = Color.rgb(65,87,96);
    static final int MINT = Color.rgb(184,242,216), WHITE=Color.rgb(242,249,247);
    static final int MUTED=Color.rgb(172,190,195), DARK_GREEN=Color.rgb(20,111,102);
    static int dp(Context c, float n) { return Math.round(n*c.getResources().getDisplayMetrics().density); }
    static GradientDrawable bg(Context c,int color,int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(c,radius)); return d;
    }
    static TextView label(Context c, String text, float sp, int color) {
        TextView t=new TextView(c); t.setText(text); t.setTextSize(sp); t.setTextColor(color); return t;
    }
    static TextView button(Context c, String text, float sp, int base, int color) {
        TextView t=label(c,text,sp,color); t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x2277BBAA),bg(c,base,10),null));
        t.setClickable(true); t.setFocusable(true); t.setPadding(dp(c,4),0,dp(c,4),0);
        return t;
    }
}
