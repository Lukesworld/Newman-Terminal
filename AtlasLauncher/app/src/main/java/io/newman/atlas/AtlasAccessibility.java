package io.newman.atlas;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import java.util.*;

public final class AtlasAccessibility extends AccessibilityService implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static AtlasAccessibility instance;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private Handle handle;
    private Prefs prefs;
    private boolean surfaceOpen=false, registered=false;
    private final BroadcastReceiver screen=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){refresh();}
    };
    public static boolean connected(){return instance!=null;}
    public static boolean action(int id){
        return instance!=null && instance.unlocked() && instance.performGlobalAction(id);
    }
    public static List<AccessibilityNodeInfo.AccessibilityAction> actions(){
        if(instance!=null && Build.VERSION.SDK_INT>=30)return instance.getSystemActions();
        return Collections.emptyList();
    }
    public static void surface(boolean open){
        if(instance!=null){instance.surfaceOpen=open;instance.refresh();}
    }
    @Override protected void onServiceConnected(){
        super.onServiceConnected();instance=this;prefs=new Prefs(this);
        prefs.p.registerOnSharedPreferenceChangeListener(this);
        wm=getSystemService(WindowManager.class);
        IntentFilter f=new IntentFilter();f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);f.addAction(Intent.ACTION_USER_PRESENT);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screen,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screen,f);
        registered=true;refresh();
    }
    private boolean unlocked(){
        KeyguardManager k=getSystemService(KeyguardManager.class);
        PowerManager p=getSystemService(PowerManager.class);
        return (k==null||!k.isKeyguardLocked())&&(p==null||p.isInteractive());
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){}
    @Override public void onInterrupt(){}
    @Override public void onSharedPreferenceChanged(SharedPreferences p,String key){if(key.startsWith("bar_")||key.equals("accent"))refresh();}
    private int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private void remove(){
        if(handle!=null){handle.cancel();try{wm.removeView(handle);}catch(RuntimeException ignored){}handle=null;}
    }
    private void refresh(){
        remove();
        if(wm==null||prefs==null||surfaceOpen||!unlocked()||!prefs.bool("bar_enabled",true))return;
        handle=new Handle();
        int w=Math.max(64,Math.min(320,prefs.integer("bar_width",168)));
        int h=Math.max(24,Math.min(56,prefs.integer("bar_height",32)));
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(dp(w),dp(h),WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;
        lp.y=dp(Math.max(0,Math.min(100,prefs.integer("bar_offset",8))));
        try{wm.addView(handle,lp);}catch(RuntimeException e){handle=null;}
    }
    private void openSurface(String mode){
        if(!unlocked())return;
        try{startActivity(new Intent(this,SurfaceActivity.class).putExtra("mode",mode).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP));}
        catch(RuntimeException e){android.widget.Toast.makeText(this,"Atlas surface unavailable",android.widget.Toast.LENGTH_SHORT).show();}
    }
    private void dispatch(String key,String fallback){
        if(!unlocked())return;
        String cmd=prefs.str(key,fallback);
        if(cmd.equals("voice")||cmd.equals("panel"))openSurface(cmd);
        else AtlasCommands.execute(this,cmd);
    }
    private final class Handle extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private float sx,sy;private long started,lastTap;
        private boolean moved,held,down;
        private Runnable single=()->{};
        private final Runnable hold=()->{if(down&&!moved){held=true;handler.removeCallbacks(single);lastTap=0;feedback();dispatch("bar_hold","assistant");}};
        Handle(){super(AtlasAccessibility.this);setClickable(true);setFocusable(true);setContentDescription("Atlas navigation. Tap for voice, double tap for command centre, hold for assistant, swipe to navigate.");setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);}
        void cancel(){handler.removeCallbacks(single);handler.removeCallbacks(hold);down=false;}
        void feedback(){if(prefs.bool("bar_haptics",true))performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);}
        @Override protected void onDraw(Canvas c){
            int opacity=Math.max(0,Math.min(100,prefs.integer("bar_opacity",20)));
            int alpha=down?180:Math.round(opacity*2.55f);
            paint.setColor((prefs.integer("accent",0xFFA8DCCF)&0x00FFFFFF)|(alpha<<24));
            float w=Math.min(getWidth()*.60f,dp(94)),h=dp(3);
            c.drawRoundRect((getWidth()-w)/2f,(getHeight()-h)/2f,(getWidth()+w)/2f,(getHeight()+h)/2f,h,h,paint);
        }
        @Override public boolean performClick(){super.performClick();dispatch("bar_tap","voice");return true;}
        @Override public boolean onTouchEvent(MotionEvent e){
            if(!unlocked()){cancel();return false;}
            float x=e.getRawX(),y=e.getRawY();
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    if(lastTap!=0)handler.removeCallbacks(single);
                    sx=x;sy=y;started=SystemClock.uptimeMillis();moved=false;held=false;down=true;
                    handler.postDelayed(hold,550);invalidate();return true;
                case MotionEvent.ACTION_MOVE:
                    if(Math.hypot(x-sx,y-sy)>dp(12)){moved=true;handler.removeCallbacks(hold);}
                    return true;
                case MotionEvent.ACTION_UP:
                    handler.removeCallbacks(hold);down=false;invalidate();
                    if(held)return true;
                    float dx=x-sx,dy=y-sy;long now=SystemClock.uptimeMillis();
                    if(Math.max(Math.abs(dx),Math.abs(dy))>=dp(34)){
                        handler.removeCallbacks(single);lastTap=0;feedback();
                        if(Math.abs(dx)>Math.abs(dy))dispatch(dx<0?"bar_left":"bar_right",dx<0?"back":"recents");
                        else if(dy<0)dispatch(now-started>450?"bar_up_hold":"bar_up",now-started>450?"recents":"home");
                        else dispatch("bar_down","notifications");
                    }else if(!moved){
                        if(lastTap!=0&&now-lastTap<330){handler.removeCallbacks(single);lastTap=0;feedback();dispatch("bar_double","panel");}
                        else{lastTap=now;handler.removeCallbacks(single);single=()->{lastTap=0;performClick();};handler.postDelayed(single,330);}
                    }else{handler.removeCallbacks(single);lastTap=0;}
                    return true;
                case MotionEvent.ACTION_CANCEL:cancel();lastTap=0;invalidate();return true;
                default:return true;
            }
        }
    }
    @Override public void onDestroy(){
        remove();handler.removeCallbacksAndMessages(null);
        if(prefs!=null)prefs.p.unregisterOnSharedPreferenceChangeListener(this);
        if(registered)try{unregisterReceiver(screen);}catch(RuntimeException ignored){}
        if(instance==this)instance=null;super.onDestroy();
    }
}
