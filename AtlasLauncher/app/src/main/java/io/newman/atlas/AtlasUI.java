package io.newman.atlas;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

final class AtlasUI {
    final Context c; final int ink=0xFFF2F3F5,muted=0xFFADB2B9,accent;final int tile=0xA52E343B;
    AtlasUI(Context c){this.c=c;accent=new Prefs(c).integer("accent",0xFFA8DCCF);}
    int dp(float x){return Math.round(x*c.getResources().getDisplayMetrics().density);}
    GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    LinearLayout column(){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;}
    TextView text(String s,int sp,int color){TextView v=new TextView(c);v.setText(s);v.setTextSize(sp);v.setTextColor(color);return v;}
    TextView heading(String s,int sp){TextView v=text(s,sp,ink);v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;}
    void label(LinearLayout parent,String s){TextView t=text(s,12,muted);t.setLetterSpacing(.08f);t.setPadding(0,dp(16),0,dp(8));parent.addView(t);}
    TextView button(String title,Runnable fn){
        TextView b=text(title,14,ink);b.setGravity(Gravity.CENTER);b.setPadding(dp(10),dp(10),dp(10),dp(10));b.setMinHeight(dp(48));b.setBackground(shape(tile,16));b.setClickable(true);b.setFocusable(true);b.setOnClickListener(v->fn.run());return b;
    }
    void action(LinearLayout p,String title,Runnable fn){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(6);p.addView(button(title,fn),lp);}
    void row(LinearLayout p,String[] labels,Runnable[] calls){
        LinearLayout r=new LinearLayout(c);for(int i=0;i<labels.length;i++){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(3),dp(3),dp(3),dp(3));r.addView(button(labels[i],calls[i]),lp);}p.addView(r);
    }
    void note(LinearLayout p,String s){TextView t=text(s,13,muted);t.setPadding(0,dp(5),0,dp(8));p.addView(t);}
    EditText input(String hint){EditText e=new EditText(c);e.setSingleLine(true);e.setTextSize(15);e.setTextColor(ink);e.setHintTextColor(muted);e.setHint(hint);e.setPadding(dp(14),dp(10),dp(14),dp(10));e.setBackground(shape(0xA12A3037,14));return e;}
}
