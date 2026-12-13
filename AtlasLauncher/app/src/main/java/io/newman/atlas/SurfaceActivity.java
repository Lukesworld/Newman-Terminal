package io.newman.atlas;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.speech.*;
import android.text.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.util.*;

public final class SurfaceActivity extends Activity implements RecognitionListener {
    private AtlasUI ui;private LinearLayout sheet,body;private FrameLayout root;
    private TextView status;private EditText command;
    private SpeechRecognizer speech;private boolean voice=false,requested=false,started=false;
    private final Handler handler=new Handler(Looper.getMainLooper());
    @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(Color.TRANSPARENT);getWindow().setNavigationBarColor(Color.TRANSPARENT);getWindow().setBackgroundDrawableResource(android.R.color.transparent);render(getIntent().getStringExtra("mode"));}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);render(i.getStringExtra("mode"));if(voice)handler.postDelayed(()->begin(),200);}
    @Override protected void onResume(){super.onResume();AtlasAccessibility.surface(true);if(voice&&!requested&&!started)handler.postDelayed(()->begin(),250);}
    @Override protected void onPause(){stopSpeech();AtlasAccessibility.surface(false);super.onPause();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);stopSpeech();super.onDestroy();}
    private void stopSpeech(){if(speech!=null){try{speech.cancel();speech.destroy();}catch(RuntimeException ignored){}speech=null;}started=false;}
    private void render(String mode){
        stopSpeech();voice="voice".equals(mode);ui=new AtlasUI(this);root=new FrameLayout(this);root.setBackgroundColor(0x24000000);root.setOnClickListener(v->finish());
        sheet=ui.column();sheet.setClickable(true);sheet.setBackground(ui.shape(0xEE171C23,30));sheet.setPadding(ui.dp(18),ui.dp(14),ui.dp(18),ui.dp(14));
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);lp.setMargins(ui.dp(8),ui.dp(8),ui.dp(8),ui.dp(8));root.addView(sheet,lp);
        root.setOnApplyWindowInsetsListener((v,i)->{root.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
        LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);TextView title=ui.heading(voice?"Atlas voice":"Atlas",25);head.addView(title,new LinearLayout.LayoutParams(0,-2,1));head.addView(ui.button("Close",()->finish()),new LinearLayout.LayoutParams(ui.dp(72),-2));sheet.addView(head);
        setContentView(root);
        if(voice)voiceView();else panel();
    }
    private void panel(){
        ui.note(sheet,"Command centre");ui.row(sheet,new String[]{"Actions","Apps","APIs"},new Runnable[]{()->actions(),()->apps(),()->apis()});
        ScrollView sc=new ScrollView(this);sc.setFillViewport(false);body=ui.column();sc.addView(body);sheet.addView(sc,new LinearLayout.LayoutParams(-1,ui.dp(Math.min(380,getResources().getConfiguration().screenHeightDp/2))));
        actions();
    }
    private void run(String s){finish();new Handler(Looper.getMainLooper()).postDelayed(()->AtlasCommands.execute(getApplicationContext(),s),180);}
    private void launch(Intent i){finish();new Handler(Looper.getMainLooper()).postDelayed(()->AtlasCommands.open(getApplicationContext(),i),150);}
    private void actions(){
        body.removeAllViews();ui.label(body,"NAVIGATION");
        ui.row(body,new String[]{"Back","Home","Recents"},new Runnable[]{()->run("back"),()->run("home"),()->run("recents")});
        ui.row(body,new String[]{"Notifications","Quick settings"},new Runnable[]{()->run("notifications"),()->run("quick settings")});
        ui.row(body,new String[]{"Assistant","Screenshot","Lock"},new Runnable[]{()->run("assistant"),()->run("screenshot"),()->run("lock screen")});
        ui.label(body,"DEVICE");
        AudioManager a=getSystemService(AudioManager.class);
        if(a!=null){slider("Media volume",a.getStreamMaxVolume(AudioManager.STREAM_MUSIC),a.getStreamVolume(AudioManager.STREAM_MUSIC),n->a.setStreamVolume(AudioManager.STREAM_MUSIC,n,0));}
        slider("Brightness",255,Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,128),n->{if(Settings.System.canWrite(this))Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,Math.max(5,n));else AtlasCommands.toast(this,"Grant write settings in Atlas");});
        ui.row(body,new String[]{"Voice","Customize"},new Runnable[]{()->{render("voice");begin();},()->launch(new Intent(this,MainActivity.class))});
        ui.row(body,new String[]{"Split screen","Power menu"},new Runnable[]{()->run("split screen"),()->run("power menu")});
    }
    interface Change{void set(int n);}
    private void slider(String label,int max,int value,Change change){body.addView(ui.text(label,14,ui.ink));SeekBar s=new SeekBar(this);s.setMax(max);s.setProgress(value);body.addView(s);s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar v){}public void onStopTrackingTouch(SeekBar v){try{change.set(v.getProgress());}catch(RuntimeException e){AtlasCommands.toast(SurfaceActivity.this,"Permission required");}}public void onProgressChanged(SeekBar v,int n,boolean user){}});}
    private void apps(){
        body.removeAllViews();EditText search=ui.input("Find an app");body.addView(search);LinearLayout list=ui.column();body.addView(list);
        List<ResolveInfo> installed=AtlasCommands.apps(this);Runnable refresh=()->{list.removeAllViews();String q=AtlasCommands.norm(search.getText().toString());
            for(ResolveInfo r:installed){String label=r.loadLabel(getPackageManager()).toString();if(!AtlasCommands.norm(label+" "+r.activityInfo.packageName).contains(q))continue;
                LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(ui.dp(10),ui.dp(8),ui.dp(10),ui.dp(8));ImageView icon=new ImageView(this);icon.setImageDrawable(r.loadIcon(getPackageManager()));row.addView(icon,new LinearLayout.LayoutParams(ui.dp(36),ui.dp(36)));
                TextView t=ui.text("   "+label,15,ui.ink);row.addView(t,new LinearLayout.LayoutParams(0,-2,1));row.setBackground(ui.shape(ui.tile,14));
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=ui.dp(4);list.addView(row,p);row.setOnClickListener(v->{finish();new Handler(Looper.getMainLooper()).postDelayed(()->AtlasCommands.launch(getApplicationContext(),r),150);});
            }};
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){refresh.run();}public void afterTextChanged(Editable e){}});refresh.run();
    }
    private void apis(){
        body.removeAllViews();ui.label(body,"SUPPORTED SYSTEM ACTIONS");
        ui.note(body,"Actions reported by this device. Android permission checks still apply.");
        for(AccessibilityNodeInfo.AccessibilityAction a:AtlasAccessibility.actions()){
            final int id=a.getId();String label=a.getLabel()==null?"Action "+id:a.getLabel().toString();
            ui.action(body,label,()->{finish();new Handler(Looper.getMainLooper()).postDelayed(()->AtlasCommands.global(getApplicationContext(),id),180);});
        }
        ui.label(body,"SETTINGS & PUBLIC INTENTS");
        for(String[] item:AtlasCommands.SETTINGS){String name=item[0],action=item[1];ui.action(body,name,()->{Intent i=new Intent(action);if(action.equals(Settings.ACTION_APP_NOTIFICATION_SETTINGS))i.putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName());launch(i);});}
        ui.label(body,"INTENT CONSOLE");ui.note(body,"Open a public Android settings action or a web, map or dial link. No privileged or private APIs.");
        EditText field=ui.input("android.settings.SETTINGS or https://…");body.addView(field);
        ui.action(body,"Review intent",()->{
            String s=field.getText().toString().trim();Intent i;
            if(s.matches("android\\.settings\\.[A-Z0-9_]+"))i=new Intent(s);
            else if(s.startsWith("https://")||s.startsWith("http://")||s.startsWith("geo:"))i=new Intent(Intent.ACTION_VIEW,Uri.parse(s));
            else if(s.startsWith("tel:"))i=new Intent(Intent.ACTION_DIAL,Uri.parse(s));
            else{AtlasCommands.toast(this,"Unsupported action or URI");return;}
            new AlertDialog.Builder(this).setTitle("Open intent?").setMessage(s).setPositiveButton("Open",(d,w)->launch(i)).setNegativeButton("Cancel",null).show();
        });
        ui.label(body,"DEVICE CAPABILITIES");ui.note(body,"Android "+Build.VERSION.RELEASE+" · SDK "+Build.VERSION.SDK_INT+" · "+Build.MODEL+"\nAccessibility: "+AtlasAccessibility.connected()+" · Write settings: "+Settings.System.canWrite(this));
    }
    private void voiceView(){
        status=ui.text("Ready to listen",17,ui.accent);sheet.addView(status);ui.note(sheet,"Try “open Chrome”, “go back”, “volume 40 percent”, “open Wi-Fi” or “search for weather”.");
        command=ui.input("Type a command instead");sheet.addView(command);
        ui.row(sheet,new String[]{"Listen","Run command"},new Runnable[]{()->begin(),()->{String s=command.getText().toString().trim();if(!s.isEmpty())run(s);}});
    }
    private void begin(){
        if(!voice||isFinishing()||started)return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){if(!requested){requested=true;requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},12);}return;}
        Prefs p=new Prefs(this);
        try{
            boolean local=Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(this);
            if(!local&&!p.bool("voice_network",false)){status.setText("Offline recognizer unavailable. Enable optional system speech fallback in Atlas settings.");return;}
            if(!local&&!SpeechRecognizer.isRecognitionAvailable(this)){status.setText("No speech recognizer installed");return;}
            stopSpeech();speech=local?SpeechRecognizer.createOnDeviceSpeechRecognizer(this):SpeechRecognizer.createSpeechRecognizer(this);
            speech.setRecognitionListener(this);Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,3).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true);
            if(local)i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            started=true;status.setText(local?"Listening on-device…":"Listening via system speech…");speech.startListening(i);
        }catch(RuntimeException e){stopSpeech();status.setText("Speech service unavailable. Type a command or retry.");}
    }
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==12){requested=false;if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)handler.postDelayed(()->begin(),200);else if(status!=null)status.setText("Microphone permission denied. Type a command.");}}
    @Override public void onReadyForSpeech(Bundle b){}
    @Override public void onBeginningOfSpeech(){status.setText("Listening…");}
    @Override public void onRmsChanged(float rms){}
    @Override public void onBufferReceived(byte[] b){}
    @Override public void onEndOfSpeech(){status.setText("Recognising…");}
    @Override public void onError(int e){started=false;if(status!=null)status.setText("No command received. Tap Listen to retry ("+e+").");}
    @Override public void onResults(Bundle b){started=false;ArrayList<String> r=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);if(r!=null&&!r.isEmpty()){command.setText(r.get(0));run(r.get(0));}else status.setText("No command received");}
    @Override public void onPartialResults(Bundle b){ArrayList<String> r=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);if(r!=null&&!r.isEmpty())command.setText(r.get(0));}
    @Override public void onEvent(int t,Bundle b){}
}
