package de.guard.p02;
import android.app.*; import android.content.*; import android.os.*; import android.bluetooth.*; import android.bluetooth.le.*; import java.util.*;
public class Monitor extends Service {
 static final String STOP="stop", SEARCH="search", SYNC="sync"; static final long PERIOD=15000;
 static boolean running=false, scanning=false; static String scanStatus="";
 static final Map<String,Integer> found=new LinkedHashMap<>();
 static final Map<String,String> states=new HashMap<>(), diagnostics=new HashMap<>();
 static final Map<String,LinkedHashMap<String,String>> candidates=new HashMap<>();
 final Map<String,Session> sessions=new HashMap<>(); final Handler h=new Handler(Looper.getMainLooper());
 BluetoothAdapter adapter; BluetoothLeScanner scanner; Store db; PowerManager.WakeLock wake;
 public IBinder onBind(Intent i){return null;}
 public void onCreate(){super.onCreate();db=new Store(this);BluetoothManager m=getSystemService(BluetoothManager.class);adapter=m==null?null:m.getAdapter();}
 public int onStartCommand(Intent i,int flags,int id){String action=i==null?null:i.getAction();if(STOP.equals(action)){stopSelf();return START_NOT_STICKY;}if(!running){NotificationManager n=getSystemService(NotificationManager.class);n.createNotificationChannel(new NotificationChannel("monitor","Batterieüberwachung",NotificationManager.IMPORTANCE_LOW));startForeground(1,notification("Überwachung aktiv"));running=true;wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"BatteryGuard:monitor");wake.setReferenceCounted(false);wake.acquire();}sync();if(SEARCH.equals(action))startScan();return START_NOT_STICKY;}
 Notification notification(String s){PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,Monitor.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);return new Notification.Builder(this,"monitor").setSmallIcon(android.R.drawable.ic_lock_idle_charging).setContentTitle("Battery Guard Multi").setContentText(s).setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"Stoppen",stop).build()).build();}
 void notifyState(){if(!running)return;int n=0;for(String s:states.values())if(s.startsWith("Verbunden"))n++;getSystemService(NotificationManager.class).notify(1,notification(n+" / "+sessions.size()+" verbunden"));}
 void sync(){Map<String,String> saved=Devices.all(this);for(String mac:new ArrayList<>(sessions.keySet()))if(!saved.containsKey(mac)){sessions.remove(mac).dispose();states.remove(mac);diagnostics.remove(mac);candidates.remove(mac);}for(Session s:sessions.values())if(!s.selected.equals(Devices.prefs(this).getString("channel."+s.mac,"")))s.connect();int i=0;for(String mac:saved.keySet())if(!sessions.containsKey(mac)){Session s=new Session(mac);sessions.put(mac,s);s.set("Warte auf Verbindung …");h.postDelayed(s.retry,800L*i++);}notifyState();}
 final Runnable endScan=()->stopScan("Suche abgeschlossen");
 void stopScan(String msg){if(scanning&&scanner!=null)try{scanner.stopScan(scanCallback);}catch(Exception ignored){}scanning=false;h.removeCallbacks(endScan);scanStatus=msg;}
 void startScan(){stopScan("");found.clear();try{if(adapter==null||!adapter.isEnabled()){scanStatus="Bluetooth bitte einschalten";return;}scanner=adapter.getBluetoothLeScanner();if(scanner==null){scanStatus="Bluetooth nicht verfügbar";return;}ScanFilter f=new ScanFilter.Builder().setDeviceName("BLE-VoltageCheck").build();scanning=true;scanStatus="Suche läuft …";scanner.startScan(Collections.singletonList(f),new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),scanCallback);h.postDelayed(endScan,15000);}catch(Exception e){stopScan("Suchfehler: "+e.getClass().getSimpleName());}}
 final ScanCallback scanCallback=new ScanCallback(){public void onScanResult(int type,ScanResult r){h.post(()->{if(scanning&&running)found.put(r.getDevice().getAddress(),r.getRssi());});}public void onScanFailed(int code){h.post(()->stopScan("Bluetooth-Suchfehler "+code));}};
 final class Session {
 final String mac; BluetoothGatt gatt; Entry voltage, current; boolean pending, disposed, probing, subscribed, subscribing; long lastStored=0; BluetoothGattDescriptor cccd;
 final UUID serviceId=UUID.fromString("00001814-0000-1000-8000-00805f9b34fb"), voltageId=UUID.fromString("00002a53-0000-1000-8000-00805f9b34fb"), cccdId=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
 String selected=""; final ArrayDeque<Entry> queue=new ArrayDeque<>(); StringBuilder report=new StringBuilder();
 final class Entry { final BluetoothGattCharacteristic c; final BluetoothGattDescriptor d; final String key; Entry(BluetoothGattCharacteristic c,BluetoothGattDescriptor d){this.c=c;this.d=d;key=c.getService().getUuid()+"/"+c.getUuid()+"/"+c.getInstanceId()+(d==null?"":"/"+d.getUuid());} String label(){return (d==null?"Merkmal ":"Deskriptor ")+(d==null?c.getUuid():d.getUuid())+" (ID 0x"+Integer.toHexString(c.getInstanceId())+")";} boolean start(){return d==null?gatt.readCharacteristic(c):gatt.readDescriptor(d);} }
 final Runnable retry=()->connect(), poll=()->read(), timeout=()->fail("Zeitüberschreitung – neuer Versuch");
 Session(String m){mac=m;}
 void set(String s){states.put(mac,s);notifyState();}
 void close(){h.removeCallbacks(retry);h.removeCallbacks(poll);h.removeCallbacks(timeout);pending=false;probing=false;subscribed=false;subscribing=false;cccd=null;voltage=null;current=null;queue.clear();if(gatt!=null){BluetoothGatt old=gatt;gatt=null;try{old.disconnect();}catch(Exception ignored){}try{old.close();}catch(Exception ignored){}}}
 void dispose(){disposed=true;close();}
 void fail(String s){close();if(running&&!disposed){set(s);h.postDelayed(retry,10000);}}
 void connect(){if(!running||disposed)return;close();selected=Devices.prefs(Monitor.this).getString("channel."+mac,"");try{if(adapter==null||!adapter.isEnabled()){fail("Bluetooth ausgeschaltet");return;}set("Verbinde …");gatt=adapter.getRemoteDevice(mac).connectGatt(Monitor.this,false,callback,BluetoothDevice.TRANSPORT_LE);if(gatt==null){fail("Verbindung nicht möglich");return;}h.postDelayed(timeout,20000);}catch(Exception e){fail("Verbindungsfehler: "+e.getClass().getSimpleName());}}
 final BluetoothGattCallback callback=new BluetoothGattCallback(){
 public void onConnectionStateChange(BluetoothGatt g,int code,int state){h.post(()->{if(g!=gatt||!running||disposed)return;if(code==0&&state==BluetoothProfile.STATE_CONNECTED){h.removeCallbacks(timeout);set("Lese Gerätedienste …");try{if(!g.discoverServices()){fail("Dienstsuche fehlgeschlagen");return;}h.postDelayed(timeout,15000);}catch(Exception e){fail("Dienstsuche fehlgeschlagen");}}else if(code!=0||state==BluetoothProfile.STATE_DISCONNECTED)fail("Nicht erreichbar – neuer Versuch");});}
 public void onServicesDiscovered(BluetoothGatt g,int code){h.post(()->{if(g!=gatt||!running||disposed)return;h.removeCallbacks(timeout);if(code!=0){fail("Dienstsuche: "+code);return;}discover(g);});}
 @Override public void onCharacteristicRead(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] value,int code){byte[] v=value==null?null:value.clone();h.post(()->received(g,c,null,v,code));}
 @Override @SuppressWarnings("deprecation") public void onCharacteristicRead(BluetoothGatt g,BluetoothGattCharacteristic c,int code){if(Build.VERSION.SDK_INT>=33)return;byte[] v=c.getValue();byte[] copy=v==null?null:v.clone();h.post(()->received(g,c,null,copy,code));}
 @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] value){byte[] v=value.clone();h.post(()->notified(g,c,v));}
 @Override @SuppressWarnings("deprecation") public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c){if(Build.VERSION.SDK_INT>=33)return;byte[] v=c.getValue();if(v!=null){byte[] copy=v.clone();h.post(()->notified(g,c,copy));}}
 @Override public void onDescriptorWrite(BluetoothGatt g,BluetoothGattDescriptor d,int code){h.post(()->{if(g!=gatt||!subscribing||d!=cccd)return;subscribing=false;h.removeCallbacks(timeout);if(code!=0){fallback("CCCD Fehler "+code);return;}subscribed=true;set("Warte auf Spannungsdaten …");h.postDelayed(timeout,30000);});}
 @Override public void onDescriptorRead(BluetoothGatt g,BluetoothGattDescriptor d,int code,byte[] value){byte[] v=value==null?null:value.clone();h.post(()->received(g,d.getCharacteristic(),d,v,code));}
 @Override @SuppressWarnings("deprecation") public void onDescriptorRead(BluetoothGatt g,BluetoothGattDescriptor d,int code){if(Build.VERSION.SDK_INT>=33)return;byte[] v=d.getValue();byte[] copy=v==null?null:v.clone();h.post(()->received(g,d.getCharacteristic(),d,copy,code));}
 };
 void discover(BluetoothGatt g){
  report=new StringBuilder();queue.clear();candidates.put(mac,new LinkedHashMap<>());Entry exact=null,chosen=null;
  for(BluetoothGattService s:g.getServices())for(BluetoothGattCharacteristic c:s.getCharacteristics()){
   Entry e=new Entry(c,null);report.append(e.key).append(" / Handle 0x").append(Integer.toHexString(c.getInstanceId())).append(" / Eigenschaften 0x").append(Integer.toHexString(c.getProperties())).append('\n');
   if(e.key.equals(selected))chosen=e;
   if(serviceId.equals(s.getUuid())&&voltageId.equals(c.getUuid()))exact=e;
   if((c.getProperties()&BluetoothGattCharacteristic.PROPERTY_READ)!=0)queue.add(e);
   for(BluetoothGattDescriptor d:c.getDescriptors()){
    Entry de=new Entry(c,d);report.append("  ").append(de.key).append('\n');
    if(de.key.equals(selected))chosen=de;
    String u=d.getUuid().toString();
    if(!u.startsWith("00002902-")&&!u.startsWith("00002903-"))queue.add(de);
   }
  }
  diagnostics.put(mac,report.toString());voltage=chosen!=null?chosen:exact;
  if(voltage!=null){probing=false;if(isPrimary()&&(voltage.c.getProperties()&BluetoothGattCharacteristic.PROPERTY_READ)==0)subscribe();else read();return;}
  probing=true;set("Suche Spannungs-Datenkanal …");nextProbe();
 }
 void append(String s){report.append(s).append('\n');diagnostics.put(mac,report.toString());}
 String hex(byte[] b){if(b==null)return "–";StringBuilder out=new StringBuilder();for(int i=0;i<Math.min(b.length,64);i++)out.append(String.format(Locale.ROOT,"%02X ",b[i]&255));return out.toString().trim();}
 void nextProbe(){if(!running||disposed||gatt==null)return;pending=false;current=null;while(!queue.isEmpty()){Entry e=queue.removeFirst();try{current=e;pending=true;if(e.start()){h.postDelayed(timeout,10000);return;}}catch(Exception ignored){}pending=false;append(e.label()+" : nicht lesbar");}current=null;probing=false;set(candidates.get(mac).isEmpty()?"Kein eindeutiger Datenkanal – Info öffnen":"Spannungskanal wählen – Info öffnen");}
 boolean isPrimary(){return voltage!=null&&voltage.d==null&&voltageId.equals(voltage.c.getUuid())&&serviceId.equals(voltage.c.getService().getUuid());}
 void fallback(String reason){append(reason);if(!selected.isEmpty()){fail("Gewählter Kanal nicht lesbar");return;}voltage=null;pending=false;subscribed=false;subscribing=false;probing=true;set("Suche alternative Datenkanäle …");nextProbe();}
 void read(){if(!running||disposed||gatt==null||voltage==null||pending||subscribed||subscribing)return;try{current=voltage;pending=true;if(!current.start()){pending=false;if(isPrimary()){subscribe();return;}fallback("Spannungsabfrage konnte nicht gestartet werden");return;}h.postDelayed(timeout,10000);}catch(Exception e){pending=false;if(isPrimary())subscribe();else fallback("Lesefehler "+e.getClass().getSimpleName());}}
 void subscribe(){if(!isPrimary())return;try{BluetoothGattCharacteristic c=voltage.c;int props=c.getProperties();cccd=c.getDescriptor(cccdId);if(cccd==null||((props&(BluetoothGattCharacteristic.PROPERTY_NOTIFY|BluetoothGattCharacteristic.PROPERTY_INDICATE))==0)){fallback("2A53: kein lesbarer Wert und kein Notify/Indicate-Kanal");return;}if(!gatt.setCharacteristicNotification(c,true)){fallback("2A53: lokale Benachrichtigung nicht aktivierbar");return;}byte[] v=(props&BluetoothGattCharacteristic.PROPERTY_NOTIFY)!=0?BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE:BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;subscribing=true;boolean ok;if(Build.VERSION.SDK_INT>=33)ok=gatt.writeDescriptor(cccd,v)==BluetoothStatusCodes.SUCCESS;else{cccd.setValue(v);ok=gatt.writeDescriptor(cccd);}if(!ok){subscribing=false;fallback("2A53: CCCD nicht beschreibbar");return;}append("2A53: Benachrichtigungen aktiviert");h.postDelayed(timeout,10000);}catch(Exception e){subscribing=false;fallback("Notify Fehler "+e.getClass().getSimpleName());}}
 void notified(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] v){if(g!=gatt||!subscribed||voltage==null||!voltage.c.getUuid().equals(c.getUuid())||!isPrimary())return;int mv=Protocol.millivolts(v);if(mv<0){if(report.length()<16000)append("2A53 Notify ungültig: "+hex(v));return;}if(report.indexOf("2A53 Notify gültig:")<0)append("2A53 Notify gültig: "+hex(v)+" = "+mv+" mV");h.removeCallbacks(timeout);h.postDelayed(timeout,45000);long now=System.currentTimeMillis();if(now-lastStored>=PERIOD||lastStored==0){db.add(now,mv,mac);lastStored=now;}set("Verbunden · Live");}

 void received(BluetoothGatt g,BluetoothGattCharacteristic c,BluetoothGattDescriptor d,byte[] value,int code){
  if(g!=gatt||!pending||current==null||!current.c.getUuid().equals(c.getUuid())||current.c.getInstanceId()!=c.getInstanceId()||(current.d==null?d!=null:d==null||!current.d.getUuid().equals(d.getUuid())))return;
  Entry e=current;pending=false;h.removeCallbacks(timeout);
  int mv=code==0?Protocol.millivolts(value):-1;
  if(probing){append(e.label()+" : "+(code==0?hex(value):"Fehler "+code));
   if(code==0&&mv>=3000&&mv<=35000){String candidate=String.format(Locale.GERMANY,"%.3f V? · %s",mv/1000.0,e.label());candidates.get(mac).put(e.key,candidate);append("  Kandidat: "+candidate);}
   h.post(()->nextProbe());return;
  }
  if(mv<0){
   append("Spannungsabfrage: "+hex(value)+" / Status "+code);
   if(isPrimary()){subscribe();return;}
   if(selected.isEmpty()){fallback("Kein gültiger Messwert");return;}
   fail("Gewählter Kanal liefert keine gültigen Daten");return;
  }
  db.add(System.currentTimeMillis(),mv,mac);if(report.indexOf("2A53 Rohdaten:")<0&&isPrimary())append("2A53 Rohdaten: "+hex(value));set("Verbunden");h.postDelayed(poll,PERIOD);
 }
 }
 public void onDestroy(){running=false;stopScan("");for(Session s:sessions.values())s.dispose();sessions.clear();states.clear();found.clear();h.removeCallbacksAndMessages(null);if(wake!=null&&wake.isHeld())wake.release();db.close();stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}