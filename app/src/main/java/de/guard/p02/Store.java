package de.guard.p02;
import android.content.*; import android.database.*; import android.database.sqlite.*; import java.util.*;
final class Store extends SQLiteOpenHelper {
 static final long DAY=86400000L;
 Store(Context c){super(c,"volt.db",null,2);}
 public void onCreate(SQLiteDatabase d){d.execSQL("CREATE TABLE readings (t INTEGER NOT NULL, mv INTEGER NOT NULL, mac TEXT NOT NULL, PRIMARY KEY(mac,t))");}
 public void onUpgrade(SQLiteDatabase d,int old,int now){if(old==1){d.execSQL("ALTER TABLE readings RENAME TO old_readings");onCreate(d);d.execSQL("INSERT INTO readings SELECT t,mv,mac FROM old_readings");d.execSQL("DROP TABLE old_readings");}}
 void add(long t,int mv,String mac){SQLiteDatabase d=getWritableDatabase();ContentValues v=new ContentValues();v.put("t",t);v.put("mv",mv);v.put("mac",mac);d.insertWithOnConflict("readings",null,v,SQLiteDatabase.CONFLICT_REPLACE);d.delete("readings","t < ?",new String[]{Long.toString(t-DAY)});}
 List<long[]> data(long now,String mac){List<long[]> r=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT t,mv FROM readings WHERE t>=? AND t<=? AND mac=? ORDER BY t",new String[]{Long.toString(now-DAY),Long.toString(now),mac})){while(c.moveToNext())r.add(new long[]{c.getLong(0),c.getLong(1)});}return r;}
}