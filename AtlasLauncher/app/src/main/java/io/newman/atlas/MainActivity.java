package io.newman.atlas;

import android.app.*;
import android.app.admin.DevicePolicyManager;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

public final class MainActivity extends Activity {
    private Prefs p;private AtlasUI ui;private LinearLayout body;
    @Override public void onCreate(Bundle state){super.onCreate(state);p=new Prefs(this);}
    @Override public void onResume(){super.onResume();render();}
    private void open(String a){AtlasCommands.open(this,new Intent(a));}
    private void appSettings(String a){AtlasCommands.open(this,new Intent(a,Uri.parse("package:"+getPackageName())));}
    private void surface(String mode){startActivity(new Intent(this,SurfaceActivity.class).putExtra("mode",mode));}
    private void render(){
        ui=new AtlasUI(this);LinearLayout root=ui.column();root.setBackgroundColor(0xFF101215);
        root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(ui.dp(22)+i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop()+ui.dp(12),ui.dp(22)+i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom()+ui.dp(12));return i;});
        TextView brand=ui.text("A T L A S",12,ui.accent);root.addView(brand);root.addView(ui.heading("Your phone,\nyour gestures.",34));
        ui.note(root,"A quiet control layer for your existing launcher.");
        ScrollView sc=new ScrollView(this);sc.setFillViewport(true);body=ui.column();sc.addView(body);root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
        ui.label(body,"STATUS");
        ui.note(body,AtlasAccessibility.connected()?"Navigation service connected":"Enable the Atlas accessibility service to show the handle.");
        ui.action(body,"Accessibility settings",()->open(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        ui.row(body,new String[]{"Command centre","Try voice"},new Runnable[]{()->surface("panel"),()->surface("voice")});
        ui.action(body,"Choose your original home launcher",()->open(Settings.ACTION_HOME_SETTINGS));
        ui.label(body,"GESTURE HANDLE");
        toggle("Enable bottom handle","bar_enabled",true);toggle("Haptic feedback","bar_haptics",true);
        slider("Idle visibility (%)","bar_opacity",0,100,20);slider("Touch width (dp)","bar_width",64,320,168);
        slider("Touch height (dp)","bar_height",24,56,32);slider("Bottom offset (dp)","bar_offset",0,100,8);
        ui.note(body,"0% visibility hides the mark, not its touch region. Native navigation stays available beneath or beside it.");
        ui.label(body,"GESTURE MAPPING");
        mapping("Single tap","bar_tap","voice");mapping("Double tap","bar_double","panel");mapping("Long press","bar_hold","assistant");
        mapping("Swipe left","bar_left","back");mapping("Swipe right","bar_right","recents");mapping("Swipe up","bar_up","home");
        mapping("Swipe up slowly","bar_up_hold","recents");mapping("Swipe down","bar_down","notifications");
        ui.label(body,"APPEARANCE");
        ui.row(body,new String[]{"Mint","Ice","Lilac"},new Runnable[]{()->color(0xFFA8DCCF),()->color(0xFFA8C7FA),()->color(0xFFD7B6F4)});
        ui.label(body,"VOICE & PERMISSIONS");
        toggle("Allow system speech service if offline recognition is unavailable","voice_network",false);
        ui.note(body,"Atlas only listens when requested. The system recognizer may process speech online if this fallback is enabled.");
        ui.action(body,"Atlas app permissions",()->appSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS));
        ui.action(body,"Grant brightness control",()->appSettings(Settings.ACTION_MANAGE_WRITE_SETTINGS));
        DevicePolicyManager d=getSystemService(DevicePolicyManager.class);ComponentName admin=new ComponentName(this,AtlasAdmin.class);
        ui.note(body,"Device administrator: "+(d!=null&&d.isAdminActive(admin)?"active":"not active")+" · Owner: "+(d!=null&&d.isDeviceOwnerApp(getPackageName())?"provisioned":"not provisioned"));
        ui.action(body,"Enable optional device lock administrator",()->AtlasCommands.open(this,new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN,admin)));
        ui.action(body,"Remove Atlas administrator",()->{try{if(d!=null&&d.isAdminActive(admin))d.removeActiveAdmin(admin);}catch(SecurityException e){AtlasCommands.toast(this,"Restricted by policy");}render();});
        ui.note(body,"Atlas 2.0 • Public Android APIs only. Android retains the system navigation bar and permission controls.");
    }
    private void color(int c){p.put("accent",c);render();}
    private void toggle(String title,String key,boolean def){Switch s=new Switch(this);s.setText(title);s.setTextColor(ui.ink);s.setChecked(p.bool(key,def));s.setMinHeight(ui.dp(48));s.setOnCheckedChangeListener((v,b)->p.put(key,b));body.addView(s);}
    private void slider(String title,String key,int min,int max,int def){
        TextView t=ui.text(getString(R.string.slider_value,title,p.integer(key,def)),14,ui.ink);body.addView(t);SeekBar s=new SeekBar(this);s.setMax(max-min);s.setProgress(p.integer(key,def)-min);body.addView(s);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar v){}public void onProgressChanged(SeekBar v,int n,boolean user){t.setText(getString(R.string.slider_value,title,n+min));}public void onStopTrackingTouch(SeekBar v){p.put(key,v.getProgress()+min);}});
    }
    private void mapping(String title,String key,String def){
        ui.action(body,title+"  ·  "+p.str(key,def),()->{String[] opts={"voice","panel","assistant","home","back","recents","notifications","quick settings","screenshot","lock screen","volume up","volume down","split screen"};
            new AlertDialog.Builder(this).setTitle(title).setItems(opts,(d,i)->{p.put(key,opts[i]);render();}).setNegativeButton("Cancel",null).show();});
    }
}
