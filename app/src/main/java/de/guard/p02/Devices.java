package de.guard.p02;
import android.content.*;
import java.util.*;
final class Devices {
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("guard",0);}
 static Map<String,String> all(Context c){TreeMap<String,String> m=new TreeMap<>(); SharedPreferences p=prefs(c);String old=p.getString("mac","");if(!old.isEmpty()){if(!p.contains("dev."+old))p.edit().putString("dev."+old,"Battery-Guard").remove("mac").apply();else p.edit().remove("mac").apply();}for(Map.Entry<String,?> e:p.getAll().entrySet())if(e.getKey().startsWith("dev.")&&e.getValue() instanceof String)m.put(e.getKey().substring(4),(String)e.getValue());return m;}
 static void put(Context c,String mac,String name){prefs(c).edit().putString("dev."+mac,name).apply();}
 static void remove(Context c,String mac){prefs(c).edit().remove("dev."+mac).apply();}
}