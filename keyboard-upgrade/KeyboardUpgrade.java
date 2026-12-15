package com.ben.devkeyboard.ui;

import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.lang.reflect.*;
import java.util.*;

public final class KeyboardUpgrade {
  private static final WeakHashMap<InputMethodService, State> states = new WeakHashMap<>();
  private static class State {
    final ArrayList<String> recent = new ArrayList<>();
    final LinkedHashSet<String> pins = new LinkedHashSet<>();
    LinearLayout bar;
    ClipboardManager clipboard;
    ClipboardManager.OnPrimaryClipChangedListener listener;
    PopupWindow popup;
  }
  private static Object field(Object o,String n) throws Exception {
    Field f=o.getClass().getDeclaredField(n); f.setAccessible(true); return f.get(o);
  }
  private static Object call(Object o,String n,Class<?>[] types,Object... args) throws Exception {
    Method m=o.getClass().getDeclaredMethod(n,types);m.setAccessible(true);return m.invoke(o,args);
  }
  private static boolean sensitive(InputMethodService s) {
    EditorInfo e=s.getCurrentInputEditorInfo();
    if(e==null)return true;
    int t=e.inputType, c=t&InputType.TYPE_MASK_CLASS, v=t&InputType.TYPE_MASK_VARIATION;
    return (e.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0 ||
      (c==InputType.TYPE_CLASS_TEXT&&(v==InputType.TYPE_TEXT_VARIATION_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
      (c==InputType.TYPE_CLASS_NUMBER&&v==InputType.TYPE_NUMBER_VARIATION_PASSWORD);
  }
  private static void capture(InputMethodService s,State st) {
    if(sensitive(s))return;
    try {
      ClipData c=st.clipboard.getPrimaryClip();
      if(c==null||c.getItemCount()==0)return;
      if(android.os.Build.VERSION.SDK_INT>=33 && c.getDescription().getExtras()!=null && c.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE"))return;
      CharSequence cs=c.getItemAt(0).getText(); if(cs==null)return;
      String t=cs.toString();if(t.isEmpty()||t.length()>16000)return;
      st.recent.remove(t);st.recent.add(0,t);
      while(st.recent.size()>25)st.recent.remove(st.recent.size()-1);
    }catch(RuntimeException ignored){}
  }
  private static int dp(Context c,int v){return Math.round(v*c.getResources().getDisplayMetrics().density);}
  private static Button button(Context c,String title,Runnable r) {
    Button b=new Button(c);b.setText(title);b.setAllCaps(false);b.setOnClickListener(v->r.run());return b;
  }
  private static void panel(InputMethodService s,State st) {
    if(sensitive(s))return;
    capture(s,st);
    if(st.popup!=null)st.popup.dismiss();
    LinearLayout list=new LinearLayout(s);list.setOrientation(1);list.setPadding(dp(s,8),dp(s,8),dp(s,8),dp(s,8));
    list.setBackgroundColor(0xffeeeeee);
    LinkedHashSet<String> entries=new LinkedHashSet<>(st.pins);entries.addAll(st.recent);
    if(entries.isEmpty()){TextView t=new TextView(s);t.setText("Clipboard is empty");list.addView(t);}
    for(String value:entries){
      LinearLayout row=new LinearLayout(s);
      String preview=value.replace('\n',' ');if(preview.length()>65)preview=preview.substring(0,65)+"…";
      Button paste=button(s,preview,()->{if(!sensitive(s)){InputConnection ic=s.getCurrentInputConnection();if(ic!=null)ic.commitText(value,1);}st.popup.dismiss();});
      row.addView(paste,new LinearLayout.LayoutParams(0,dp(s,48),1));
      row.addView(button(s,st.pins.contains(value)?"Unpin":"Pin",()->{if(!st.pins.remove(value)&&st.pins.size()<25)st.pins.add(value);panel(s,st);}));
      row.addView(button(s,"×",()->{st.pins.remove(value);st.recent.remove(value);panel(s,st);}));
      list.addView(row);
    }
    list.addView(button(s,"Clear history",()->{st.recent.clear();panel(s,st);}));
    ScrollView scroll=new ScrollView(s);scroll.addView(list);
    st.popup=new PopupWindow(scroll,Math.min(s.getResources().getDisplayMetrics().widthPixels,dp(s,420)),dp(s,240),false);
    st.popup.setOutsideTouchable(true);st.popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xffeeeeee));st.popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
    st.popup.showAtLocation(st.bar,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL,0,dp(s,55));
  }
  public static void attach(InputMethodService s) {
    try {
      FrameLayout root=(FrameLayout)field(s,"root");
      View keyboard=(View)field(s,"keyboard");
      if(root==null||keyboard==null)return;
      State st=states.get(s);if(st==null){st=new State();states.put(s,st);}
      final State state=st;
      if(st.bar!=null&&st.bar.getParent()==root)return;
      LinearLayout bar=new LinearLayout(s);bar.setOrientation(0);bar.setGravity(Gravity.END);
      bar.addView(button(s,"Clipboard",()->panel(s,state)));
      bar.addView(button(s,"Dock / Float",()->{
        try{Object p=field(s,"prefs");boolean f=(Boolean)call(p,"getFloating",new Class<?>[0]);call(p,"setFloating",new Class<?>[]{boolean.class},!f);call(s,"applyGeometry",new Class<?>[0]);}catch(Exception ex){android.util.Log.e("KeyboardUpgrade","Mode switch",ex);}
      }));
      st.bar=bar;
      FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(-2,dp(s,44),Gravity.TOP|Gravity.END);
      root.addView(bar,bp);
      bar.bringToFront();
      st.clipboard=(ClipboardManager)s.getSystemService(Context.CLIPBOARD_SERVICE);
    }catch(Exception ex){android.util.Log.e("KeyboardUpgrade","Attach failed",ex);}
  }
  public static void start(InputMethodService s) {
    attach(s);
    State st=states.get(s);if(st==null)return;
    if(st.popup!=null)st.popup.dismiss();
    if(st.listener==null&&st.clipboard!=null){st.listener=()->capture(s,st);st.clipboard.addPrimaryClipChangedListener(st.listener);}
    if(st.bar!=null)st.bar.setVisibility(sensitive(s)?View.GONE:View.VISIBLE);
    capture(s,st);
    try{View k=(View)field(s,"keyboard"); if(k!=null){k.setVisibility(View.VISIBLE);k.requestLayout();k.invalidate();}}catch(Exception ex){android.util.Log.e("KeyboardUpgrade","Refresh failed",ex);}
  }
  public static void finish(InputMethodService s) {
    State st=states.get(s);if(st==null)return;
    if(st.popup!=null)st.popup.dismiss();
    if(st.listener!=null&&st.clipboard!=null){st.clipboard.removePrimaryClipChangedListener(st.listener);st.listener=null;}
  }
}
