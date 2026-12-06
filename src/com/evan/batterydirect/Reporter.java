package com.evan.batterydirect;

import android.app.*;
import android.content.*;
import android.net.nsd.*;
import android.os.*;
import java.net.*;
import java.util.ArrayDeque;
import java.util.concurrent.*;

public final class Reporter extends Service {
    static volatile String status="Not reporting";
    static final String CHANNEL="battery_direct";
    private NsdManager manager;
    private NsdManager.RegistrationListener registration;
    private ServerSocket listener;
    private ExecutorService worker;
    private final ArrayDeque<long[]> history=new ArrayDeque<>();
    private volatile Protocol.Reading reading;
    private BroadcastReceiver receiver;
    private ScreenHold screenHold;
    private SharedPreferences settings;
    private SharedPreferences.OnSharedPreferenceChangeListener awakePreferenceChange;
    static volatile ScreenHold activeHold;
    static final String ALLOW_AWAKE="allow_remote_awake";
    static String displayStatus(){
        ScreenHold hold=activeHold;
        return status+(hold!=null&&hold.apply(AwakeProtocol.QUERY)==AwakeProtocol.ON?" • Stay awake on":"");
    }
    private Notification note(){
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,Main.class),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Tournament Battery Direct")
            .setContentText(status).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).build();
    }
    static void ensureChannel(NotificationManager manager){
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Tablet monitoring",NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Shows when battery reporting is running in the background.");
        manager.createNotificationChannel(channel);
    }
    @Override public int onStartCommand(Intent i,int f,int id){
        ensureChannel(getSystemService(NotificationManager.class));
        status="Starting tablet monitoring"; startForeground(42,note());
        reset();history.clear();reading=null;
        SharedPreferences p=getSharedPreferences("setup",MODE_PRIVATE);
        final boolean qr=p.getBoolean("qr_reporter",false);
        final String key=p.getString(qr?"tablet_qr_token":"key","");
        final int slot=p.getInt("slot",1);
        final String name=p.getString("label","Tablet "+slot);
        if(!Protocol.valid(key)){status="Enter the event code";stopSelf();return START_NOT_STICKY;}
        try {
            manager=getSystemService(NsdManager.class);
            final ServerSocket server=new ServerSocket(0,16);listener=server;
            final ScreenHold hold=new ScreenHold(this,()->qr&&p.getBoolean(ALLOW_AWAKE,false));
            screenHold=hold;activeHold=hold;settings=p;
            awakePreferenceChange=(prefs,changed)->{
                if(ALLOW_AWAKE.equals(changed)&&!prefs.getBoolean(ALLOW_AWAKE,false))hold.release();
            };
            settings.registerOnSharedPreferenceChangeListener(awakePreferenceChange);
            receiver=new BroadcastReceiver(){
                @Override public void onReceive(Context c,Intent b){
                    if(Intent.ACTION_SCREEN_OFF.equals(b.getAction())){hold.release();return;}
                    if(!Intent.ACTION_BATTERY_CHANGED.equals(b.getAction()))return;
                    int level=b.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=b.getIntExtra(BatteryManager.EXTRA_SCALE,-1);
                    if(level<0||scale<=0)return;
                    level=Math.max(0,Math.min(100,Math.round(level*100f/scale)));
                    long now=SystemClock.elapsedRealtime();
                    while(!history.isEmpty()&&now-history.peekFirst()[0]>3600000)history.removeFirst();
                    if(history.isEmpty()||now-history.peekLast()[0]>60000)history.addLast(new long[]{now,level});
                    int delta=now-history.peekFirst()[0]>300000?level-(int)history.peekFirst()[1]:101;
                    reading=new Protocol.Reading(slot,level,b.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)!=0,name,delta);
                }
            };
            IntentFilter filter=new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(receiver,filter);
            worker=Executors.newSingleThreadExecutor();
            worker.execute(()->{while(!server.isClosed()){
                try(Socket client=server.accept()){Protocol.Reading r=reading;if(r!=null)AwakeProtocol.serve(client,key,r,hold::apply);}
                catch(Exception e){if(server.isClosed())break;}
            }});
            NsdServiceInfo info=new NsdServiceInfo();
            info.setServiceName(Protocol.group(key)+slot+"-"+p.getString("id","000000"));
            info.setServiceType(Protocol.TYPE);info.setPort(server.getLocalPort());
            registration=new NsdManager.RegistrationListener(){
                @Override public void onServiceRegistered(NsdServiceInfo x){if(registration!=this)return;status="Tablet "+slot+" is visible on the LAN";getSystemService(NotificationManager.class).notify(42,note());}
                @Override public void onRegistrationFailed(NsdServiceInfo x,int code){if(registration!=this)return;status="Discovery failed ("+code+"). Check Wi-Fi and restart monitoring.";getSystemService(NotificationManager.class).notify(42,note());}
                @Override public void onServiceUnregistered(NsdServiceInfo x){}
                @Override public void onUnregistrationFailed(NsdServiceInfo x,int code){}
            };
            manager.registerService(info,NsdManager.PROTOCOL_DNS_SD,registration);
        }catch(Exception e){status="Could not start: "+e.getMessage();getSystemService(NotificationManager.class).notify(42,note());}
        return START_NOT_STICKY;
    }
    private void reset(){
        if(screenHold!=null){screenHold.close();if(activeHold==screenHold)activeHold=null;screenHold=null;}
        if(settings!=null){settings.unregisterOnSharedPreferenceChangeListener(awakePreferenceChange);settings=null;awakePreferenceChange=null;}
        if(registration!=null){try{manager.unregisterService(registration);}catch(RuntimeException ignored){}registration=null;}
        if(listener!=null){try{listener.close();}catch(Exception ignored){}listener=null;}
        if(worker!=null){worker.shutdownNow();worker=null;}
        if(receiver!=null){unregisterReceiver(receiver);receiver=null;}
    }
    @Override public void onDestroy(){reset();status="Not reporting";stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
    @Override public IBinder onBind(Intent i){return null;}
}
