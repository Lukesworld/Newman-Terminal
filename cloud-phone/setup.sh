#!/usr/bin/env bash
# NewmanAndroid client + optional provisioning. No secrets in source.
set -euo pipefail
SDK="${NEWMAN_ANDROID_SDK:-$HOME/android-sdk}"
SERIAL="${NEWMAN_SERIAL:-emulator-5556}"
DEST="${NEWMAN_OUTPUT:-$HOME/newman-cloud-phone}"
mkdir -p "$DEST"
ADB="$SDK/platform-tools/adb"
[[ -x "$ADB" ]] || ADB="$(command -v adb)"
BT="$(find "$SDK/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)"
JAR="$SDK/platforms/android-35/android.jar"
[[ -s "$JAR" && -x "$BT/aapt2" && -x "$BT/d8" && -x "$BT/apksigner" ]] || { echo "Need Android SDK platform 35 and build tools in $SDK"; exit 1; }
build_client() (
  set -euo pipefail
  W="$(mktemp -d /tmp/newman-client.XXXXXX)"
  trap 'rm -rf "$W"' EXIT
  mkdir -p "$W/src/io/newman/cloudphone" "$W/classes" "$W/dex" "$W/res/drawable"
  cat > "$W/AndroidManifest.xml" <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="io.newman.cloudphone" android:versionCode="1" android:versionName="1.0">
  <uses-permission android:name="android.permission.INTERNET"/>
  <application android:label="NewmanAndroid" android:icon="@drawable/ic_newman" android:allowBackup="false" android:usesCleartextTraffic="false" android:hardwareAccelerated="true" android:theme="@android:style/Theme.Material.NoActionBar">
    <activity android:name=".MainActivity" android:exported="true" android:configChanges="orientation|screenSize|keyboardHidden|screenLayout|smallestScreenSize" android:enableOnBackInvokedCallback="false">
      <intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter>
    </activity>
  </application>
</manifest>
XML
  cat > "$W/res/drawable/ic_newman.xml" <<'XML'
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
<path android:fillColor="#101C2B" android:pathData="M0,0H108V108H0Z"/>
<path android:strokeColor="#A4E9D7" android:strokeWidth="6" android:strokeLineJoin="round" android:strokeLineCap="round" android:pathData="M29,76V32L79,76V32" android:fillColor="#00000000"/>
</vector>
XML
  cat > "$W/src/io/newman/cloudphone/MainActivity.java" <<'JAVA'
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
JAVA
  "$BT/aapt2" compile --dir "$W/res" -o "$W/resources.zip"
  "$BT/aapt2" link -I "$JAR" --manifest "$W/AndroidManifest.xml" --min-sdk-version 26 --target-sdk-version 35 -o "$W/unsigned.apk" "$W/resources.zip"
  javac --release 8 -classpath "$JAR" -d "$W/classes" "$W/src/io/newman/cloudphone/MainActivity.java"
  mapfile -t CLASSFILES < <(find "$W/classes" -name '*.class')
  "$BT/d8" --lib "$JAR" --min-api 26 --output "$W/dex" "${CLASSFILES[@]}"
  (cd "$W/dex"; zip -q -j "$W/unsigned.apk" classes.dex)
  "$BT/zipalign" -f 4 "$W/unsigned.apk" "$W/aligned.apk"
  KEYDIR="$HOME/.config/newman-client"
  mkdir -p "$KEYDIR"; chmod 700 "$KEYDIR"
  if [[ ! -s "$KEYDIR/signing.p12" ]]; then
    (umask 077; openssl rand -hex 24 > "$KEYDIR/password")
    keytool -genkeypair -storetype PKCS12 -keystore "$KEYDIR/signing.p12" -alias newman -storepass:file "$KEYDIR/password" -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=NewmanAndroid"
  fi
  "$BT/apksigner" sign --ks "$KEYDIR/signing.p12" --ks-key-alias newman --ks-pass "file:$KEYDIR/password" --out "$DEST/NewmanAndroid.apk" "$W/aligned.apk"
  "$BT/apksigner" verify --verbose "$DEST/NewmanAndroid.apk"
  "$BT/zipalign" -c 4 "$DEST/NewmanAndroid.apk"
  sha256sum "$DEST/NewmanAndroid.apk"
)
provision() (
  set -euo pipefail
  "$ADB" -s "$SERIAL" wait-for-device
  echo "== Device identity =="
  "$ADB" -s "$SERIAL" shell 'getprop ro.product.model; getprop ro.build.version.release; getprop ro.build.type; getprop ro.product.cpu.abi'
  [[ "$("$ADB" -s "$SERIAL" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || { echo "Refusing: target is not an emulator"; exit 1; }
  [[ "$("$ADB" -s "$SERIAL" shell getprop ro.build.version.sdk | tr -d '\r')" == 35 ]] || { echo "Refusing: target is not Android 15"; exit 1; }
  echo "== Root ADB (may briefly disconnect streaming) =="
  "$ADB" -s "$SERIAL" root || true
  timeout 60 "$ADB" -s "$SERIAL" wait-for-device
  ROOT_ID="$("$ADB" -s "$SERIAL" shell id | tr -d '\r')"
  echo "$ROOT_ID"
  [[ "$ROOT_ID" == uid=0* ]] || echo "WARNING: ADB root not confirmed. No system image changes attempted."
  W="$(mktemp -d /tmp/newman-apps.XXXXXX)"; trap 'rm -rf "$W"' EXIT
  install_apk() {
    local apk="$1" pkg="$2"
    "$BT/apksigner" verify "$apk" || return 1
    "$BT/aapt2" dump badging "$apk" | grep -F "package: name='$pkg'" >/dev/null || return 1
    "$ADB" -s "$SERIAL" install --no-incremental -r "$apk"
  }
  fdroid_install() {
    local pkg="$1" v
    if "$ADB" -s "$SERIAL" shell pm path "$pkg" | grep -q '^package:'; then echo "Already present: $pkg"; return 0; fi
    v="$(curl -fsSL --retry 2 "https://f-droid.org/api/v1/packages/$pkg" | jq -er '.suggestedVersionCode|numbers')" || return 1
    curl -fsSL --retry 2 "https://f-droid.org/repo/${pkg}_${v}.apk" -o "$W/$pkg.apk" || return 1
    install_apk "$W/$pkg.apk" "$pkg"
  }
  echo "== Classic applications =="
  for pkg in org.fdroid.fdroid com.termux org.fossify.filemanager org.mozilla.fennec_fdroid; do
    if ! fdroid_install "$pkg"; then echo "WARNING: install failed for $pkg; existing apps untouched"; fi
  done
  echo "== Pixel-style launcher (Lawnchair 15) =="
  if curl -fsSL --retry 2 'https://api.github.com/repos/LawnchairLauncher/lawnchair/releases?per_page=50' -o "$W/releases.json"; then
    URL="$(jq -r '[.[]|select(.draft==false and (.tag_name|test("^(v|lawnchair-)?15([.\\\\-]|$)";"i")))|.assets[]|select(.name|test("\\\.apk$";"i"))|select(.name|test("quick|arm64|debug";"i")|not)|.browser_download_url][0] // empty' "$W/releases.json")"
    if [[ -n "$URL" ]] && curl -fsSL --retry 2 "$URL" -o "$W/lawnchair.apk" && "$BT/apksigner" verify "$W/lawnchair.apk"; then
      PKG="$("$BT/aapt2" dump badging "$W/lawnchair.apk" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -1)"
      if [[ "$PKG" == app.lawnchair* || "$PKG" == ch.deletescape.lawnchair* ]] && install_apk "$W/lawnchair.apk" "$PKG"; then
        echo "Lawnchair installed. Select it in Default apps > Home app."
        "$ADB" -s "$SERIAL" shell am start -a android.settings.HOME_SETTINGS || true
      else echo "WARNING: Lawnchair install not confirmed"; fi
    else echo "No compatible official Lawnchair 15 asset found; keeping existing launcher."; fi
  fi
  echo "== Final verification =="
  "$ADB" -s "$SERIAL" shell 'id; getprop ro.product.model; getprop ro.build.version.release; grep MemTotal /proc/meminfo; grep -c "^processor" /proc/cpuinfo; wm size; pm list packages' | grep -E 'uid=|MemTotal|^[0-9]+$|size:|Android|package:(com.termux|org.fdroid.fdroid|org.fossify.filemanager|org.mozilla.fennec_fdroid|app.lawnchair|ch.deletescape.lawnchair)' || true
)
case "${1:-all}" in
  build) build_client ;;
  provision) provision ;;
  all) build_client; provision ;;
  *) echo "Usage: bash $0 [build|provision|all]"; exit 2 ;;
esac
