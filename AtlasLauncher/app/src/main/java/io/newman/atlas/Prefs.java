package io.newman.atlas;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;
final class Prefs {
    final SharedPreferences p;
    Prefs(Context c) { p=c.getSharedPreferences("atlas", Context.MODE_PRIVATE); }
    boolean bool(String key, boolean def){return p.getBoolean(key,def);}
    int integer(String key,int def){return p.getInt(key,def);}
    String str(String key,String def){return p.getString(key,def);}
    void put(String k,boolean v){p.edit().putBoolean(k,v).apply();}
    void put(String k,int v){p.edit().putInt(k,v).apply();}
    void put(String k,String v){p.edit().putString(k,v).apply();}
    Set<String> favorites(){return new LinkedHashSet<>(p.getStringSet("favorites",Collections.emptySet()));}
    void toggle(String id){Set<String> s=favorites();if(!s.add(id))s.remove(id);p.edit().putStringSet("favorites",s).apply();}
}
