package io.newman.atlas;
import java.net.URI;
import java.util.Locale;
/** Pure Java validation for user-entered web links. No arbitrary intent-URI or shell execution. */
final class IntentRules {
    static boolean validWeb(String value){
        try { URI u=new URI(value);String s=u.getScheme();return s!=null&&(s.equalsIgnoreCase("https")||s.equalsIgnoreCase("http"))&&u.getHost()!=null&&u.getUserInfo()==null; } catch(Exception e){return false;}
    }
    static int columns(int n){return Math.max(3,Math.min(6,n));}
    static String query(String s){return s.trim().toLowerCase(Locale.ROOT);}
}
