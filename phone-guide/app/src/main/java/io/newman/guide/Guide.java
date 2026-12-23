package io.newman.guide;

import android.accessibilityservice.AccessibilityService;
import android.content.*;
import android.graphics.*;
import android.hardware.HardwareBuffer;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public final class Guide extends AccessibilityService {
    static final String[] GOALS={"Battery","Display","Apps","Security & privacy"};
    static final String[] PAGES={"android.intent.action.POWER_USAGE_SUMMARY",Settings.ACTION_DISPLAY_SETTINGS,
        Settings.ACTION_APPLICATION_SETTINGS,Settings.ACTION_SECURITY_SETTINGS};
    static final String SETTINGS="com.android.settings";
    static Guide instance;
    static String message="Ready";
    final Handler handler=new Handler(Looper.getMainLooper());
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    Button cancel;
    String pin,goal;
    int session,steps;
    long deadline;
    volatile HttpURLConnection active;
    @Override protected void onServiceConnected(){instance=this;message="Ready";}
    @Override public void onInterrupt(){stop("Session interrupted");}
    @Override public void onDestroy(){
        stop("Accessibility off");instance=null;worker.shutdownNow();super.onDestroy();
    }
    private WindowManager wm(){return getSystemService(WindowManager.class);}
    void begin(String code,String destination){
        if(cancel!=null)return;
        pin=code;goal=destination;steps=0;session++;
        deadline=SystemClock.elapsedRealtime()+180000;
        cancel=new Button(this);cancel.setText("STOP   •   "+goal);
        cancel.setBackgroundColor(0xff8d1835);cancel.setTextColor(Color.WHITE);
        cancel.setOnClickListener(v->stop("Stopped by user"));
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(-2,-2,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.END;
        try{
            wm().addView(cancel,p);
            message="Running";
            handler.postDelayed(()->stop("Time limit reached"),180000);
            startActivity(new Intent(Settings.ACTION_SETTINGS).setPackage(SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            handler.postDelayed(this::step,1500);
        }catch(RuntimeException e){stop("Unable to start Settings");}
    }
    void stop(String reason){
        session++;message=reason;pin=null;
        handler.removeCallbacksAndMessages(null);
        if(cancel!=null){
            if(cancel.isAttachedToWindow())wm().removeView(cancel);
            cancel=null;
            Toast.makeText(this,reason,Toast.LENGTH_LONG).show();
        }
        HttpURLConnection c=active;
        if(c!=null)new Thread(c::disconnect).start();
    }
    boolean live(int id){
        if(cancel==null||session!=id)return false;
        if(SystemClock.elapsedRealtime()>=deadline||getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()){
            stop("Screen locked or time limit reached");return false;
        }
        return true;
    }
    AccessibilityNodeInfo root(){
        AccessibilityNodeInfo r=getRootInActiveWindow();
        return r!=null&&SETTINGS.contentEquals(String.valueOf(r.getPackageName()))?r:null;
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        if(cancel!=null&&e.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
          &&steps>0&&root()==null)stop("Left Settings");
    }
    // Only exact, non-editable navigation labels can contribute pixels.
    void labels(AccessibilityNodeInfo n,Map<String,Rect> found,int depth){
        if(n==null||depth>24)return;
        if(n.isVisibleToUser()&&!n.isEditable()&&!n.isPassword()&&n.getText()!=null
                &&SETTINGS.equals(String.valueOf(n.getPackageName()))){
            for(String name:GOALS)if(name.contentEquals(n.getText())){
                Rect r=new Rect();n.getBoundsInWindow(r);
                int h=r.height();
                if(h>0&&h<=160&&r.width()>0){
                    r.right=Math.min(r.right,r.left+Math.round(h*name.length()*.68f));
                    found.put(name,r);
                }
            }
        }
        for(int i=0;i<n.getChildCount();i++)labels(n.getChild(i),found,depth+1);
    }
    Map<String,Rect> options(AccessibilityNodeInfo r){
        Map<String,Rect> result=new LinkedHashMap<>();labels(r,result,0);return result;
    }
    boolean scroll(AccessibilityNodeInfo n,int depth){
        if(n==null||depth>24)return false;
        if(n.isVisibleToUser()&&n.isScrollable()&&!n.isEditable()&&n.getRangeInfo()==null&&n.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))return true;
        for(int i=0;i<n.getChildCount();i++)if(scroll(n.getChild(i),depth+1))return true;
        return false;
    }
    void step(){
        int id=session;
        if(!live(id))return;
        AccessibilityNodeInfo r=root();
        if(r==null){stop("Settings is not active");return;}
        if(++steps>6){stop("Step limit reached");return;}
        int window=r.getWindowId();
        Map<String,Rect> found=options(r);
        cancel.setText("STOP   •   "+steps+"/6");
        if(found.isEmpty()){stop("No recognized English navigation labels");return;}
        takeScreenshotOfWindow(window,getMainExecutor(),new TakeScreenshotCallback(){
            public void onFailure(int error){if(live(id))stop("Snapshot unavailable ("+error+")");}
            public void onSuccess(ScreenshotResult result){
                try(HardwareBuffer buffer=result.getHardwareBuffer()){
                    if(!live(id))return;
                    AccessibilityNodeInfo now=root();
                    if(now==null||now.getWindowId()!=window||!found.equals(options(now))){
                        stop("Screen changed during capture");return;
                    }
                    Bitmap src=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                    if(src==null){stop("Snapshot unavailable");return;}
                    Bitmap copy=src.copy(Bitmap.Config.ARGB_8888,false);src.recycle();
                    Bitmap masked=Bitmap.createBitmap(640,found.size()*100,Bitmap.Config.ARGB_8888);
                    Canvas canvas=new Canvas(masked);canvas.drawColor(Color.GRAY);
                    int y=0;
                    for(Rect rect:found.values()){
                        if(!new Rect(0,0,copy.getWidth(),copy.getHeight()).contains(rect)){
                            copy.recycle();masked.recycle();stop("Unsupported window layout");return;
                        }
                        float scale=Math.min(600f/rect.width(),80f/rect.height());
                        Rect dest=new Rect(10,y+10,10+Math.round(rect.width()*scale),y+10+Math.round(rect.height()*scale));
                        canvas.drawBitmap(copy,rect,dest,null);y+=100;
                    }
                    copy.recycle();
                    ByteArrayOutputStream image=new ByteArrayOutputStream();
                    masked.compress(Bitmap.CompressFormat.PNG,100,image);masked.recycle();
                    String code=pin,selected=goal;
                    worker.execute(()->{
                        String answer=request(code,selected,found.containsKey(selected),image.toByteArray());
                        handler.post(()->advance(id,window,found,answer));
                    });
                }catch(RuntimeException e){if(live(id))stop("Capture stopped");}
            }
        });
    }
    String request(String code,String selected,boolean visible,byte[] image){
        HttpURLConnection c=null;
        try{
            c=(HttpURLConnection)new URL("http://127.0.0.1:18764/choose").openConnection(Proxy.NO_PROXY);
            active=c;
            c.setConnectTimeout(3000);c.setReadTimeout(55000);c.setInstanceFollowRedirects(false);
            c.setRequestMethod("POST");c.setDoOutput(true);c.setFixedLengthStreamingMode(image.length);
            c.setRequestProperty("Authorization","Bearer "+code);
            c.setRequestProperty("Content-Type","image/png");
            c.setRequestProperty("X-Goal",selected);
            c.setRequestProperty("X-Visible",visible?"yes":"no");
            try(OutputStream body=c.getOutputStream()){body.write(image);}
            if(c.getResponseCode()!=200)return "error";
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(c.getInputStream()))){
                return reader.readLine();
            }
        }catch(IOException e){return "error";}
        finally{if(c!=null)c.disconnect();active=null;}
    }
    void advance(int id,int window,Map<String,Rect> found,String answer){
        if(!live(id))return;
        AccessibilityNodeInfo r=root();
        if(r==null||r.getWindowId()!=window||!found.equals(options(r))){stop("Screen changed. Start again.");return;}
        if("scroll".equals(answer)&&!found.containsKey(goal)){
            if(scroll(r,0))handler.postDelayed(this::step,950);
            else stop("No more Settings rows");
        }else if("open".equals(answer)&&found.containsKey(goal)){
            int index=Arrays.asList(GOALS).indexOf(goal);
            String action=PAGES[index];
            try{
                startActivity(new Intent(action).setPackage(SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                handler.postDelayed(()->{
                    if(!live(id))return;
                    AccessibilityNodeInfo page=root();
                    boolean changed=page!=null && (page.getWindowId()!=window || !options(page).equals(found));
                    String title=index==0?"Battery":index==2?"Apps":goal;
                    boolean matched=changed && !page.findAccessibilityNodeInfosByText(title).isEmpty();
                    stop(matched?"Found "+title+". Review the page.":"Could not verify the destination. Please check.");
                },1400);
            }catch(ActivityNotFoundException e){stop("Destination unavailable");}
        }else stop("error".equals(answer)?"Check Termux and your session code":"Guide stopped");
    }
}
