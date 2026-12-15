package io.newman.cloudphone;
import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.view.*;
import android.webkit.*;
import android.widget.*;

public final class MainActivity extends Activity {
  private WebView web;
  private boolean controls=false, volumeLong=false;
  private String link="";
  private final String inject =
    "(function(){if(window.__newmanInstalled)return;window.__newmanInstalled=true;"+
    "window.__newmanControls=false;var s=document.createElement('style');"+
    "s.textContent='html.newman-immersive,html.newman-immersive body{margin:0!important;background:#000!important;height:100dvh!important;overflow:hidden!important}"+
    "html.newman-immersive #topbar,html.newman-immersive #kbdbar,html.newman-immersive #navbar,html.newman-immersive #status-badge:not(.error){display:none!important}"+
    "html.newman-immersive #stage-wrap{flex:1!important;min-height:0!important;margin:0!important}"+
    "html.newman-immersive #stage{margin:0!important;flex:1!important}';document.head.appendChild(s);"+
    "window.__newmanApply=function(){var v=document.querySelector('#stage video');var c=document.querySelector('#stage canvas');"+
    "var b=document.getElementById('status-badge');var ready=(v&&v.readyState>=2)||(c&&c.width>0&&b&&/fps/i.test(b.textContent));"+
    "document.documentElement.classList.toggle('newman-immersive',!!ready&&!window.__newmanControls);};"+
    "setInterval(window.__newmanApply,400);window.__newmanApply();})();";
  @Override public void onCreate(Bundle state){
    super.onCreate(state);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    if(Build.VERSION.SDK_INT>=30){
      getWindow().setDecorFitsSystemWindows(false);
      WindowManager.LayoutParams p=getWindow().getAttributes();
      p.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
      getWindow().setAttributes(p);
    }
    web=new WebView(this);
    web.setBackgroundColor(Color.BLACK);
    WebSettings s=web.getSettings();
    s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);
    s.setMediaPlaybackRequiresUserGesture(false);
    s.setAllowFileAccess(false);s.setAllowContentAccess(false);
    s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    s.setSupportMultipleWindows(false);s.setJavaScriptCanOpenWindowsAutomatically(false);
    web.setOverScrollMode(View.OVER_SCROLL_NEVER);
    web.setWebViewClient(new WebViewClient(){
      @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return r.isForMainFrame()&&!allowed(r.getUrl());}
      @Override public void onPageFinished(WebView v,String url){if(allowed(Uri.parse(url))){v.evaluateJavascript(inject,null);apply();}}
      @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){
        if(r.isForMainFrame())Toast.makeText(MainActivity.this,"Connection failed. Hold Volume Up for controls.",Toast.LENGTH_LONG).show();
      }
    });
    web.setWebChromeClient(new WebChromeClient(){
      @Override public void onPermissionRequest(PermissionRequest request){request.deny();}
    });
    setContentView(web);immersive();
    link=getPreferences(MODE_PRIVATE).getString("connection","");
    if(allowed(Uri.parse(link)))web.loadUrl(link);else connect();
  }
  private boolean allowed(Uri uri){
    return uri!=null&&"https".equalsIgnoreCase(uri.getScheme())&&"weishu.me".equalsIgnoreCase(uri.getHost())&&
      (uri.getPort()==-1||uri.getPort()==443)&&uri.getPath()!=null&&uri.getPath().startsWith("/tango-mirror");
  }
  private void immersive(){
    if(Build.VERSION.SDK_INT>=30){
      WindowInsetsController c=getWindow().getInsetsController();
      if(c!=null){c.hide(WindowInsets.Type.systemBars());c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);}
    }else getWindow().getDecorView().setSystemUiVisibility(5894);
  }
  @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)immersive();}
  private void apply(){web.evaluateJavascript("window.__newmanControls="+controls+";if(window.__newmanApply)window.__newmanApply();",null);}
  private void connect(){
    EditText input=new EditText(this);input.setSingleLine(false);input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);input.setText(link);
    AlertDialog d=new AlertDialog.Builder(this).setTitle("NewmanAndroid").setMessage("Paste the full private Tango connection URL. It stays on this phone. Hold Volume Up to open controls.").setView(input).setPositiveButton("Connect",null).setNegativeButton("Cancel",null).create();
    d.setOnShowListener(x->d.getButton(-1).setOnClickListener(v->{String u=input.getText().toString().trim();if(!allowed(Uri.parse(u))){input.setError("Use the HTTPS weishu.me/tango-mirror connection URL");return;}link=u;getPreferences(MODE_PRIVATE).edit().putString("connection",u).apply();controls=false;web.loadUrl(u);d.dismiss();}));
    d.show();
  }
  private void click(String id){web.evaluateJavascript("(function(){var e=document.getElementById('"+id+"');if(e)e.click();})();",null);}
  private void menu(){
    new AlertDialog.Builder(this).setTitle("NewmanAndroid").setItems(new String[]{controls?"Hide streaming controls":"Show streaming controls","Toggle remote sound","Reconnect","Change connection URL","Open original browser client","Exit"},(d,i)->{
      if(i==0){controls=!controls;apply();}
      if(i==1)click("btn-mute");
      if(i==2&&allowed(Uri.parse(link)))web.reload();
      if(i==3)connect();
      if(i==4&&allowed(Uri.parse(link)))startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(link)));
      if(i==5)finish();
    }).show();
  }
  @Override public boolean dispatchKeyEvent(KeyEvent e){
    if(e.getKeyCode()==KeyEvent.KEYCODE_VOLUME_UP){
      if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()>0&&!volumeLong){volumeLong=true;menu();return true;}
      if(volumeLong){if(e.getAction()==KeyEvent.ACTION_UP)volumeLong=false;return true;}
    }
    return super.dispatchKeyEvent(e);
  }
  @Override public void onBackPressed(){click("btn-back");}
  @Override protected void onDestroy(){if(web!=null){web.stopLoading();web.destroy();}super.onDestroy();}
}
