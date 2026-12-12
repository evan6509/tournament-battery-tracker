package com.evan.batterydirect;

import android.app.*;
import android.content.*;
import android.net.*;
import android.net.nsd.*;
import android.os.*;
import java.net.*;
import java.util.ArrayDeque;
import java.util.concurrent.*;

public final class Reporter extends Service {
    static volatile String status="Not reporting";
    static volatile boolean qrAvailable;
    private static boolean running;
    private static final String APPLY="com.evan.batterydirect.APPLY_TABLET_SETTINGS";

    static boolean isConfigured(SharedPreferences prefs){
        return TabletReporting.configured(prefs.getBoolean("tablet",false),prefs.getInt("slot",0),
            prefs.getBoolean("qr_reporter",false),prefs.getString("tablet_qr_token",""),prefs.getString("key",""));
    }

    static void ensureRunning(Context context){launch(context,false);}
    static void applySettings(Context context){launch(context,true);}
    private static void launch(Context context,boolean apply){
        if((running&&!apply)||!isConfigured(context.getSharedPreferences("setup",MODE_PRIVATE)))return;
        try{
            Intent intent=new Intent(context,Reporter.class);
            if(apply)intent.setAction(APPLY);
            context.startForegroundService(intent);
        }catch(IllegalStateException|SecurityException e){
            // An OEM or Android policy can defer background startup. Opening the app retries.
            status="Open the app to resume tablet monitoring";
        }
    }
    static final String CHANNEL="battery_direct";
    private final Handler ui=new Handler(Looper.getMainLooper());
    private NsdManager manager;
    private Endpoint mainEndpoint,qrEndpoint;
    private ExecutorService worker;
    private final ArrayDeque<long[]> history=new ArrayDeque<>();
    private volatile Protocol.Reading reading;
    private BroadcastReceiver receiver;
    private ScreenHold screenHold;
    static volatile ScreenHold activeHold;
    private static final String ALLOW_EVENT_AWAKE="allow_event_code_remote_awake";

    static String displayStatus(){
        ScreenHold hold=activeHold;
        return status+(hold!=null&&hold.isHeld()?" • Stay awake on":"");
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
        if(running&&(i==null||!APPLY.equals(i.getAction())))return START_STICKY;
        ensureChannel(getSystemService(NotificationManager.class));
        status="Starting tablet monitoring";startForeground(42,note());
        reset();history.clear();reading=null;
        SharedPreferences p=getSharedPreferences("setup",MODE_PRIVATE);
        if(!isConfigured(p)){stopSelf();return START_NOT_STICKY;}
        String token=p.getString("tablet_qr_token","");
        SharedPreferences.Editor migration=p.edit().remove("label");
        if(!Protocol.valid(token)){token=Protocol.newKey();migration.putString("tablet_qr_token",token);}
        migration.apply();
        final boolean qr=p.getBoolean("qr_reporter",false);
        final Pairing.TabletRoute[] routes=Pairing.tabletRoutes(qr,token,
            p.getString("key",""),p.getBoolean(ALLOW_EVENT_AWAKE,false));
        final int slot=p.getInt("slot",1);
        final String name=TabletNames.defaultName(slot);
        if(routes.length==0){stopSelf();return START_NOT_STICKY;}
        try {
            manager=getSystemService(NsdManager.class);
            final ScreenHold hold=new ScreenHold(this,()->true,()->true);
            screenHold=hold;activeHold=hold;
            BroadcastReceiver batteryReceiver=new BroadcastReceiver(){
                @Override public void onReceive(Context c,Intent b){
                    if(Intent.ACTION_SCREEN_OFF.equals(b.getAction())){hold.screenOff();return;}
                    if(Intent.ACTION_SCREEN_ON.equals(b.getAction())||Intent.ACTION_USER_PRESENT.equals(b.getAction())){hold.screenOn();return;}
                    if(!Intent.ACTION_BATTERY_CHANGED.equals(b.getAction()))return;
                    int plugged=b.getIntExtra(BatteryManager.EXTRA_PLUGGED,-1);
                    hold.updatePower(plugged<0?null:plugged!=0);
                    int level=b.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=b.getIntExtra(BatteryManager.EXTRA_SCALE,-1);
                    if(level<0||scale<=0)return;
                    level=Math.max(0,Math.min(100,Math.round(level*100f/scale)));
                    long now=SystemClock.elapsedRealtime();
                    while(!history.isEmpty()&&now-history.peekFirst()[0]>3600000)history.removeFirst();
                    if(history.isEmpty()||now-history.peekLast()[0]>60000)history.addLast(new long[]{now,level});
                    int delta=now-history.peekFirst()[0]>300000?level-(int)history.peekFirst()[1]:101;
                    reading=new Protocol.Reading(slot,level,plugged>0,name,delta);
                }
            };
            IntentFilter filter=new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            if(Build.VERSION.SDK_INT>=33)registerReceiver(batteryReceiver,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(batteryReceiver,filter);
            receiver=batteryReceiver;
            worker=Executors.newFixedThreadPool(2);
            final String idSuffix=p.getString("id","000000");
            mainEndpoint=new Endpoint(routes[0],slot,idSuffix,true,hold);
            mainEndpoint.start();
            running=true;
            // An existing event-code connection stays up. The inline QR adds its own
            // authenticated discovery route and never reveals the shared event key.
            if(routes.length==2){
                try{
                    qrEndpoint=new Endpoint(routes[1],slot,idSuffix,false,hold);
                    qrEndpoint.start();
                }catch(Exception ignored){
                    if(qrEndpoint!=null){qrEndpoint.close();qrEndpoint=null;}
                }
            }
        }catch(Exception e){
            reset();status="Could not start: "+e.getMessage();getSystemService(NotificationManager.class).notify(42,note());
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }
    @SuppressWarnings("deprecation") // A local-only Ethernet link need not be Android's default network.
    private int transportFor(InetAddress local){
        try{
            ConnectivityManager connectivity=getSystemService(ConnectivityManager.class);
            if(connectivity==null)return AwakeProtocol.UNKNOWN;
            int found=AwakeProtocol.UNKNOWN;
            // Identify the interface carrying this socket, not an unrelated default
            // route on a tablet with both Ethernet and Wi-Fi connected.
            for(Network network:connectivity.getAllNetworks()){
                LinkProperties link=connectivity.getLinkProperties(network);
                NetworkCapabilities caps=connectivity.getNetworkCapabilities(network);
                if(link==null||caps==null||caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))continue;
                if(!link.getLinkAddresses().stream().anyMatch(address->local.equals(address.getAddress())))continue;
                boolean wifi=caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                boolean ethernet=caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
                if(wifi==ethernet)continue;
                int type=wifi?AwakeProtocol.WIFI:AwakeProtocol.ETHERNET;
                if(found!=AwakeProtocol.UNKNOWN&&found!=type)return AwakeProtocol.UNKNOWN;
                found=type;
            }
            return found;
        }catch(SecurityException ignored){return AwakeProtocol.UNKNOWN;}
    }
    private final class Endpoint implements NsdManager.RegistrationListener {
        private final ServerSocket socket=new ServerSocket(0,16);
        private final String key,id;
        private final int slot;
        private final boolean qr,primary,control;
        private final ScreenHold hold;

        Endpoint(Pairing.TabletRoute route,int slot,String id,boolean primary,ScreenHold hold) throws java.io.IOException{
            key=route.key;qr=route.qr;control=route.control;
            this.slot=slot;this.id=id;this.primary=primary;this.hold=hold;
        }
        void start(){
            worker.execute(()->{while(!socket.isClosed()){
                try(Socket client=socket.accept()){
                    Protocol.Reading r=reading;
                    if(r!=null)AwakeProtocol.serve(client,key,r,cmd->control?hold.apply(cmd):AwakeProtocol.OPT_IN,
                        ()->transportFor(client.getLocalAddress()));
                }catch(Exception e){if(socket.isClosed())break;}
            }});
            NsdServiceInfo info=new NsdServiceInfo();
            info.setServiceName(Protocol.group(key)+slot+"-"+id);
            info.setServiceType(Protocol.TYPE);info.setPort(socket.getLocalPort());
            manager.registerService(info,NsdManager.PROTOCOL_DNS_SD,this);
        }
        @Override public void onServiceRegistered(NsdServiceInfo ignored){ui.post(()->{
            if(socket.isClosed())return;
            if(qr)qrAvailable=true;
            if(primary){
                status="Reporting on the local network";
                getSystemService(NotificationManager.class).notify(42,note());
            }
        });}
        @Override public void onRegistrationFailed(NsdServiceInfo ignored,int code){ui.post(()->{
            if(socket.isClosed())return;
            if(qr)qrAvailable=false;
            if(primary){
                running=false;
                status="Discovery failed ("+code+"). Check Wi-Fi and use Retry reporting.";
                getSystemService(NotificationManager.class).notify(42,note());
            }
            close();
        });}
        @Override public void onServiceUnregistered(NsdServiceInfo ignored){}
        @Override public void onUnregistrationFailed(NsdServiceInfo ignored,int code){}
        void close(){
            try{socket.close();}catch(Exception ignored){}
            try{manager.unregisterService(this);}catch(RuntimeException ignored){}
        }
    }
    private void reset(){
        running=false;
        if(mainEndpoint!=null){mainEndpoint.close();mainEndpoint=null;}
        if(qrEndpoint!=null){qrEndpoint.close();qrEndpoint=null;}
        qrAvailable=false;
        if(screenHold!=null){screenHold.close();if(activeHold==screenHold)activeHold=null;screenHold=null;}
        if(worker!=null){worker.shutdownNow();worker=null;}
        if(receiver!=null){unregisterReceiver(receiver);receiver=null;}
    }
    @Override public void onDestroy(){reset();status="Not reporting";stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
    @Override public IBinder onBind(Intent i){return null;}
}
