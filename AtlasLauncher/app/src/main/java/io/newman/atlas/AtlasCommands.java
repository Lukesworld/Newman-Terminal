package io.newman.atlas;

import android.accessibilityservice.AccessibilityService;
import android.app.admin.DevicePolicyManager;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.provider.Settings;
import android.view.KeyEvent;
import android.widget.Toast;
import java.util.*;
import java.util.regex.*;

final class AtlasCommands {
    static final String[][] SETTINGS={
        {"Settings",Settings.ACTION_SETTINGS},{"Wi-Fi",Settings.ACTION_WIFI_SETTINGS},{"Bluetooth",Settings.ACTION_BLUETOOTH_SETTINGS},
        {"Internet",Settings.ACTION_WIRELESS_SETTINGS},{"Mobile network",Settings.ACTION_DATA_ROAMING_SETTINGS},{"Airplane mode",Settings.ACTION_AIRPLANE_MODE_SETTINGS},
        {"Battery",Settings.ACTION_BATTERY_SAVER_SETTINGS},{"Display",Settings.ACTION_DISPLAY_SETTINGS},{"Sound",Settings.ACTION_SOUND_SETTINGS},
        {"Storage",Settings.ACTION_INTERNAL_STORAGE_SETTINGS},{"Apps",Settings.ACTION_APPLICATION_SETTINGS},{"Accessibility",Settings.ACTION_ACCESSIBILITY_SETTINGS},
        {"Notifications",Settings.ACTION_APP_NOTIFICATION_SETTINGS},{"Privacy",Settings.ACTION_PRIVACY_SETTINGS},{"Security",Settings.ACTION_SECURITY_SETTINGS},
        {"Location",Settings.ACTION_LOCATION_SOURCE_SETTINGS},{"Default apps",Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS},{"Home app",Settings.ACTION_HOME_SETTINGS},
        {"Developer options",Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS},{"Date and time",Settings.ACTION_DATE_SETTINGS},
        {"Language",Settings.ACTION_LOCALE_SETTINGS},{"Keyboard",Settings.ACTION_INPUT_METHOD_SETTINGS},{"About phone",Settings.ACTION_DEVICE_INFO_SETTINGS},
        {"VPN",Settings.ACTION_VPN_SETTINGS},{"NFC",Settings.ACTION_NFC_SETTINGS},{"Accounts",Settings.ACTION_SYNC_SETTINGS},
        {"Do not disturb access",Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS},{"Notification access",Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS},
        {"Overlay permission",Settings.ACTION_MANAGE_OVERLAY_PERMISSION},{"Write settings",Settings.ACTION_MANAGE_WRITE_SETTINGS}
    };
    static String norm(String s){return s==null?"":s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");}
    static void toast(Context c,String s){Toast.makeText(c,s,Toast.LENGTH_SHORT).show();}
    static boolean open(Context c,Intent i){
        try{c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));return true;}
        catch(RuntimeException e){toast(c,"Unavailable or restricted by Android");return false;}
    }
    static List<ResolveInfo> apps(Context c){
        List<ResolveInfo> list=new ArrayList<>(c.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0));
        list.sort(Comparator.comparing(a->a.loadLabel(c.getPackageManager()).toString(),String.CASE_INSENSITIVE_ORDER));return list;
    }
    static boolean launch(Context c,ResolveInfo r){
        return open(c,new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(new ComponentName(r.activityInfo.packageName,r.activityInfo.name)));
    }
    static boolean global(Context c,int id){
        if(AtlasAccessibility.action(id))return true;
        toast(c,"Action unavailable: check Atlas accessibility or system support");return false;
    }
    static boolean execute(Context c,String input){
        String q=norm(input);if(q.startsWith("please "))q=q.substring(7);if(q.startsWith("atlas "))q=q.substring(6);
        AudioManager audio=c.getSystemService(AudioManager.class);
        try{
            switch(q){
                case "home":case "go home":return global(c,AccessibilityService.GLOBAL_ACTION_HOME);
                case "back":case "go back":return global(c,AccessibilityService.GLOBAL_ACTION_BACK);
                case "recents":case "recent apps":case "switch apps":return global(c,AccessibilityService.GLOBAL_ACTION_RECENTS);
                case "notifications":case "show notifications":return global(c,AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
                case "quick settings":return global(c,AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS);
                case "screenshot":case "take a screenshot":return global(c,AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT);
                case "power menu":return global(c,AccessibilityService.GLOBAL_ACTION_POWER_DIALOG);
                case "lock":case "lock screen":return global(c,AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN);
                case "split screen":return global(c,AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN);
                case "assistant":case "google assistant":case "gemini":return open(c,new Intent(Intent.ACTION_ASSIST));
                case "volume up":audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_RAISE,AudioManager.FLAG_SHOW_UI);return true;
                case "volume down":audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_LOWER,AudioManager.FLAG_SHOW_UI);return true;
                case "mute":audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_MUTE,AudioManager.FLAG_SHOW_UI);return true;
                case "unmute":audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_UNMUTE,AudioManager.FLAG_SHOW_UI);return true;
                case "play":case "pause":case "next track":case "previous track":
                    int code=q.equals("play")?KeyEvent.KEYCODE_MEDIA_PLAY:q.equals("pause")?KeyEvent.KEYCODE_MEDIA_PAUSE:q.equals("next track")?KeyEvent.KEYCODE_MEDIA_NEXT:KeyEvent.KEYCODE_MEDIA_PREVIOUS;
                    audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));return true;
            }
            Matcher percent=Pattern.compile("^(?:set )?(volume|brightness)(?: to)? (\\d{1,3})(?: ?(?:percent|%))?$").matcher(q);
            if(percent.matches()){
                int n=Math.max(0,Math.min(100,Integer.parseInt(percent.group(2))));
                if(percent.group(1).equals("volume"))audio.setStreamVolume(AudioManager.STREAM_MUSIC,Math.round(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)*n/100f),AudioManager.FLAG_SHOW_UI);
                else if(Settings.System.canWrite(c))Settings.System.putInt(c.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,Math.max(5,Math.round(n*255/100f)));
                else{toast(c,"Grant write system settings for brightness control");return false;}return true;
            }
            if(q.startsWith("search for ")||q.startsWith("search ")){
                String s=q.substring(q.startsWith("search for ")?11:7);
                return open(c,new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com/search?q="+Uri.encode(s))));
            }
            if(q.startsWith("dial ")&&q.substring(5).matches("[+0-9 ()-]{2,30}"))return open(c,new Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",q.substring(5),null)));
            String target=q.startsWith("open ")?q.substring(5):q.startsWith("launch ")?q.substring(7):q;
            for(String[] item:SETTINGS)if(norm(item[0]).equals(target)|| (norm(item[0])+" settings").equals(target)){
                Intent i=new Intent(item[1]);if(item[1].equals(Settings.ACTION_APP_NOTIFICATION_SETTINGS))i.putExtra(Settings.EXTRA_APP_PACKAGE,c.getPackageName());return open(c,i);
            }
            if(q.startsWith("open ")||q.startsWith("launch ")){
                List<ResolveInfo> matching=new ArrayList<>();for(ResolveInfo r:apps(c)){String label=norm(r.loadLabel(c.getPackageManager()).toString());if(label.equals(target)||r.activityInfo.packageName.equals(target))matching.add(r);}
                if(matching.size()==1)return launch(c,matching.get(0));
                if(matching.size()>1){toast(c,"Multiple matching apps; choose from the Apps tab");return false;}
            }
        }catch(RuntimeException e){toast(c,"Command unavailable or permission required");return false;}
        toast(c,"Command not recognised. Open Atlas for available actions.");return false;
    }
}
