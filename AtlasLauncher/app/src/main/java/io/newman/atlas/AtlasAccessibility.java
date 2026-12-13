package io.newman.atlas;
import android.accessibilityservice.AccessibilityService;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.*;

public final class AtlasAccessibility extends AccessibilityService implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static AtlasAccessibility instance;
    private WindowManager wm;
    private LinearLayout bubble;
    private Prefs prefs;
    public static boolean connected(){return instance!=null;}
    public static boolean action(int id){return instance!=null && instance.performGlobalAction(id);}
    @Override protected void onServiceConnected(){super.onServiceConnected(); instance=this; prefs=new Prefs(this); prefs.p.registerOnSharedPreferenceChangeListener(this); wm=getSystemService(WindowManager.class); refresh();}
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { /* No content collection. */ }
    @Override public void onInterrupt() {}
    @Override public void onSharedPreferenceChanged(SharedPreferences p,String key){if("bubble".equals(key)||"bubble_side".equals(key))refresh();}
    private int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private void remove(){if(bubble!=null){try{wm.removeView(bubble);}catch(RuntimeException ignored){}bubble=null;}}
    private void refresh(){remove();if(prefs==null||!prefs.bool("bubble",false)||wm==null)return;
        bubble=new LinearLayout(this);bubble.setOrientation(LinearLayout.VERTICAL);bubble.setPadding(dp(4),dp(4),dp(4),dp(4));
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xEC17242C);bg.setCornerRadius(dp(24));bubble.setBackground(bg);
        Button b=button("A","Open Atlas navigation controls");bubble.addView(b);b.setOnClickListener(v->expand());
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.CENTER_VERTICAL|(prefs.bool("bubble_side",false)?Gravity.LEFT:Gravity.RIGHT);lp.x=dp(8);
        try{wm.addView(bubble,lp);}catch(RuntimeException e){bubble=null;}
    }
    private Button button(String text,String desc){Button b=new Button(this);b.setText(text);b.setTextColor(0xFF9DE7D3);b.setTextSize(16);b.setAllCaps(false);b.setContentDescription(desc);b.setMinWidth(dp(48));b.setMinimumWidth(dp(48));b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));return b;}
    private void expand(){if(bubble==null)return;if(bubble.getChildCount()>1){while(bubble.getChildCount()>1)bubble.removeViewAt(1);return;}
        String[] labels={"Back","Home","Recents","Alerts","Quick settings","Hide"};int[] ids={GLOBAL_ACTION_BACK,GLOBAL_ACTION_HOME,GLOBAL_ACTION_RECENTS,GLOBAL_ACTION_NOTIFICATIONS,GLOBAL_ACTION_QUICK_SETTINGS,0};
        for(int i=0;i<labels.length;i++){final int id=ids[i];Button b=button(labels[i],labels[i]);bubble.addView(b);b.setOnClickListener(v->{if(id==0)prefs.put("bubble",false);else{performGlobalAction(id);while(bubble!=null&&bubble.getChildCount()>1)bubble.removeViewAt(1);}});}
    }
    @Override public void onDestroy(){remove();if(prefs!=null)prefs.p.unregisterOnSharedPreferenceChangeListener(this);if(instance==this)instance=null;super.onDestroy();}
}
