package com.evan.batterydirect;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.*;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Typeface;
import android.view.inputmethod.InputMethodManager;
import com.google.zxing.common.BitMatrix;
import android.net.nsd.*;
import android.os.*;
import android.net.Uri;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

@SuppressWarnings("deprecation")
public final class Main extends Activity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService updates=Executors.newSingleThreadExecutor();
    private final ExecutorService io=Executors.newFixedThreadPool(8);
    private SharedPreferences p,historyPrefs;
    private BatteryHistory batteryHistory;
    private NsdManager nsd;
    private NsdManager.DiscoveryListener discovery;
    private NsdManager.ResolveListener resolve;
    private final TreeMap<String,Peer> peers=new TreeMap<>();
    private RadioButton dash,tab;
    private EditText key,slot,label;
    private CheckBox autoAwake,allowAwake,allowEventAwake;
    private TextView status;
    private static final int SURFACE=0xfff3f6fb, INK=0xff14243a, SUBTLE=0xff40556a, ACCENT=0xff126a73;
    private static final long[] RANGES={60*BatteryHistory.MINUTE,360*BatteryHistory.MINUTE,BatteryHistory.DAY};
    private LinearLayout root,rows,historyRows;
    private ScrollView dashboardScroll,historyScroll;
    private View historyBar;
    private boolean showingHistory,historyDirty,historyScheduled;
    private int historyRange=1;
    private long nextHistoryRefreshAt;
    private android.window.OnBackInvokedCallback historyBack;
    private Button generate,picker,updateButton,scan,pairings,showQr,notificationSettings;
    private static final int SCAN = 20;
    private Pairing.Routes routes = new Pairing.Routes("", new String[17]);
    private boolean watch,visible;
    private String code="";
    private String discoveryStatus="";
    private int epoch,selection=Selection.ALL;
    private final List<AgeLabel> ageLabels = new ArrayList<>();
    private long nextStaleAt = Long.MAX_VALUE;

    private static final class AgeLabel {
        final TextView view;
        final long receivedAt;
        final String beforeAge, afterAge;
        AgeLabel(TextView view, long receivedAt, String beforeAge, String afterAge) {
            this.view=view;this.receivedAt=receivedAt;this.beforeAge=beforeAge;this.afterAge=afterAge;
        }
        void update(long now) {
            String line=beforeAge+ReadingAge.label(now,receivedAt)+afterAge;
            if(!android.text.TextUtils.equals(view.getText(),line))view.setText(line);
        }
    }

    private static final class Peer {
        final NsdServiceInfo info;
        final int slot;
        InetAddress address;
        int port;
        boolean busy, present=true;
        long seen,resolveAfter;
        Protocol.Reading data;
        int awakeState=AwakeProtocol.UNSUPPORTED, pendingAwake=AwakeProtocol.QUERY;
        boolean legacy,awakeSending;
        Peer(NsdServiceInfo i,int s){info=i;slot=s;}
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(INK);return v;}
    private EditText field(String hint,String value,int type,int limit){EditText v=new EditText(this);v.setHint(hint);v.setSingleLine(true);v.setInputType(type);v.setText(value);v.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(limit)});root.addView(v);return v;}
    private Button button(LinearLayout bar,String name,Runnable task){Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setOnClickListener(v->task.run());bar.addView(b,new LinearLayout.LayoutParams(0,-2,1));return b;}
    private TextView heading(String value,int size){
        TextView v=text(value,size);v.setTypeface(null,Typeface.BOLD);if(Build.VERSION.SDK_INT>=28)v.setAccessibilityHeading(true);return v;
    }
    private GradientDrawable surface(int color,int outline,int radius){
        GradientDrawable bg=new GradientDrawable();bg.setColor(color);bg.setCornerRadius(dp(radius));
        if(outline!=0)bg.setStroke(dp(1),outline);
        return bg;
    }
    private ScrollView pageScroll(){ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);return scroll;}
    private LinearLayout pageContent(){
        LinearLayout content=new LinearLayout(this);content.setOrientation(1);
        content.setPadding(dp(16),dp(12),dp(16),dp(20));return content;
    }
    private void configureBars(FrameLayout frame){
        Window window=getWindow();
        window.setStatusBarColor(Build.VERSION.SDK_INT>=30?Color.TRANSPARENT:SURFACE);
        window.setNavigationBarColor(Build.VERSION.SDK_INT>=30?Color.TRANSPARENT:SURFACE);
        if(Build.VERSION.SDK_INT>=30){
            window.setDecorFitsSystemWindows(false);
            WindowInsetsController controller=window.getInsetsController();
            if(controller!=null){
                int light=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(light,light);
            }
            frame.setOnApplyWindowInsetsListener((v,in)->{
                android.graphics.Insets bars=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                int keyboard=in.getInsets(WindowInsets.Type.ime()).bottom;
                v.setPadding(bars.left,bars.top,bars.right,Math.max(bars.bottom,keyboard));
                return in;
            });
            frame.requestApplyInsets();
        }else{
            View decor=window.getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility()|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);p=getSharedPreferences("setup",MODE_PRIVATE);nsd=getSystemService(NsdManager.class);
        if(!p.contains("id"))p.edit().putString("id",UUID.randomUUID().toString().substring(0,8)).apply();
        if(state!=null)historyRange=Math.max(0,Math.min(RANGES.length-1,state.getInt("historyRange",1)));
        historyPrefs=getSharedPreferences("battery_history",MODE_PRIVATE);
        batteryHistory=BatteryHistory.load(historyPrefs.getString("samples",""),System.currentTimeMillis());
        FrameLayout frame=new FrameLayout(this);frame.setBackgroundColor(SURFACE);
        dashboardScroll=pageScroll();root=pageContent();dashboardScroll.addView(root);
        historyScroll=pageScroll();historyScroll.setVisibility(View.GONE);buildHistoryPage();
        frame.addView(dashboardScroll,new FrameLayout.LayoutParams(-1,-1));
        frame.addView(historyScroll,new FrameLayout.LayoutParams(-1,-1));
        setContentView(frame);configureBars(frame);
        TextView eyebrow=text("TOURNAMENT TOOLS",12);eyebrow.setTextColor(ACCENT);
        eyebrow.setTypeface(null,Typeface.BOLD);eyebrow.setLetterSpacing(.12f);root.addView(eyebrow);
        root.addView(heading("Tournament Battery Direct",25));
        RadioGroup role=new RadioGroup(this);role.setOrientation(RadioGroup.HORIZONTAL);root.addView(role);
        dash=new RadioButton(this);dash.setId(View.generateViewId());dash.setText("Dashboard");role.addView(dash);
        tab=new RadioButton(this);tab.setId(View.generateViewId());tab.setText("Tablet");role.addView(tab);
        key=field("Manual event code (optional for QR)",p.getString("key",""),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,16);
        if(p.getBoolean("tablet",false)&&p.getBoolean("qr_reporter",false))key.setText("");
        slot=field("Tablet number (1–16)",String.valueOf(p.getInt("slot",1)),InputType.TYPE_CLASS_NUMBER,2);
        label=field("Optional label (e.g. Skills 2)",p.getString("label",""),InputType.TYPE_CLASS_TEXT,48);
        autoAwake=new CheckBox(this);
        autoAwake.setText("Keep screen awake on battery while reporting");
        autoAwake.setChecked(p.getBoolean(Reporter.AUTO_AWAKE,true));
        autoAwake.setOnCheckedChangeListener((v,on)->p.edit().putBoolean(Reporter.AUTO_AWAKE,on).apply());
        root.addView(autoAwake);
        allowAwake=new CheckBox(this);
        allowAwake.setText("Allow Stay awake from the QR-paired phone");
        allowAwake.setChecked(p.getBoolean(Reporter.ALLOW_AWAKE,false));
        allowAwake.setOnCheckedChangeListener((v,on)->p.edit().putBoolean(Reporter.ALLOW_AWAKE,on).apply());
        root.addView(allowAwake);
        allowEventAwake=new CheckBox(this);
        allowEventAwake.setText("Allow Stay awake from devices with the event code");
        allowEventAwake.setChecked(p.getBoolean(Reporter.ALLOW_EVENT_AWAKE,false));
        allowEventAwake.setOnCheckedChangeListener((v,on)->p.edit().putBoolean(Reporter.ALLOW_EVENT_AWAKE,on).apply());
        root.addView(allowEventAwake);
        LinearLayout bar=new LinearLayout(this);root.addView(bar);
        button(bar,"Start",this::start);
        generate=button(bar,"New code",()->{if(watch)stopWatch();key.setText(Protocol.newKey());status.setText("Enter this same code on all tablets, then tap Start.");});
        button(bar,"Stop",()->{stopWatch();stopService(new Intent(this,Reporter.class));status.setText("Stopped");});
        LinearLayout selectBar=new LinearLayout(this);root.addView(selectBar);
        picker=button(selectBar,"Choose tablets",this::chooseTablets);
        notificationSettings=button(selectBar,"Notification settings",this::openNotificationSettings);
        updateButton=button(selectBar,"Check for updates",this::checkUpdates);
        LinearLayout qrBar=new LinearLayout(this);root.addView(qrBar);
        scan=button(qrBar,"Scan tablet QR",()->startActivityForResult(new Intent(this,PairScanner.class),SCAN));
        pairings=button(qrBar,"Manage pairings",this::managePairings);
        showQr=button(qrBar,"Show pairing QR",this::showPairing);
        LinearLayout toolsBar=new LinearLayout(this);historyBar=toolsBar;root.addView(toolsBar);
        Button historyButton=button(toolsBar,"Battery history",this::openHistory);
        historyButton.setTextColor(ACCENT);historyButton.setTypeface(null,Typeface.BOLD);
        status=text("",15);status.setPadding(dp(12),dp(10),dp(12),dp(10));status.setTextColor(INK);
        status.setBackground(surface(0xffe2eff3,0,12));
        LinearLayout.LayoutParams statusParams=new LinearLayout.LayoutParams(-1,-2);
        statusParams.setMargins(0,dp(8),0,dp(10));root.addView(status,statusParams);
        rows=new LinearLayout(this);rows.setOrientation(1);root.addView(rows);
        role.setOnCheckedChangeListener((g,id)->{boolean t=id==tab.getId();if(t)stopWatch();slot.setVisibility(t?0:8);label.setVisibility(t?0:8);autoAwake.setVisibility(t?0:8);allowAwake.setVisibility(t?0:8);allowEventAwake.setVisibility(t?0:8);generate.setVisibility(t?8:0);picker.setVisibility(t?8:0);notificationSettings.setVisibility(t?0:8);scan.setVisibility(t?8:0);pairings.setVisibility(t?8:0);showQr.setVisibility(t?0:8);rows.setVisibility(t?8:0);historyBar.setVisibility(t?8:0);status.setText(t?Reporter.displayStatus():"Scan a tablet QR, or use an event code.");});
        role.check(p.getBoolean("tablet",false)?tab.getId():dash.getId());
        if(state!=null&&dash.isChecked()){
            if(state.getBoolean("watchDashboard"))startDashboard(p.getString("key",""));
            if(state.getBoolean("showingHistory"))openHistory();
        }
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        state.putBoolean("watchDashboard",watch);
        state.putBoolean("showingHistory",showingHistory);
        state.putInt("historyRange",historyRange);
    }
    void start(){
        String k=key.getText().toString().trim();
        if(tab.isChecked()){
            if(!Protocol.valid(k)){
                // Restart a QR-paired tablet after force-stop or reboot without an event code.
                if(k.isEmpty() && p.getBoolean("qr_reporter",false) && Protocol.valid(p.getString("tablet_qr_token",""))) {
                    int i=tabletSlot();
                    if(i!=0) startTablet(i,true,k);
                } else message("For QR pairing, tap Show pairing QR. For manual pairing, enter the event code.");
                return;
            }
            int i=tabletSlot();
            if(i!=0) startTablet(i,false,k);
        }else startDashboard(k);
    }
    private void message(String value){Toast.makeText(this,value,Toast.LENGTH_LONG).show();}
    private int tabletSlot(){
        int i=0;
        try{i=Integer.parseInt(slot.getText().toString());}catch(NumberFormatException ignored){}
        if(Selection.bit(i)==0){message("Choose a tablet number from 1 to 16.");return 0;}
        return i;
    }
    private void startTablet(int i, boolean qr, String k){
        String l=label.getText().toString().trim();
        if(l.isEmpty())l="Tablet "+i;
        SharedPreferences.Editor settings=p.edit().putBoolean("tablet",true).putBoolean("qr_reporter",qr)
            .putInt("slot",i).putString("label",l);
        if(!qr)settings.putString("key",k);
        settings.apply();
        startForegroundService(new Intent(this,Reporter.class));
        status.setText("Starting monitoring…");
    }
    private void openNotificationSettings(){
        Reporter.ensureChannel(getSystemService(NotificationManager.class));
        Intent appSettings=new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName());
        // On Android 13+ the app-level switch controls notification permission.
        // Older versions can expose a blocking switch on the monitoring category.
        Intent preferred=Build.VERSION.SDK_INT>=33?appSettings:
            new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName())
                .putExtra(Settings.EXTRA_CHANNEL_ID,Reporter.CHANNEL);
        try{startActivity(preferred);}
        catch(ActivityNotFoundException | SecurityException e){
            try{startActivity(appSettings);}
            catch(ActivityNotFoundException | SecurityException fallback){
                message("Open Android Settings → Apps → Tournament Battery Direct → Notifications.");
            }
        }
    }
    private void showPairing(){
        int i=tabletSlot();
        if(i==0)return;
        String token=p.getString("tablet_qr_token","");
        if(!Protocol.valid(token)){
            token=Protocol.newKey();
            p.edit().putString("tablet_qr_token",token).apply();
        }
        Bitmap bmp;
        try {
            int size=348;
            BitMatrix matrix=PairQr.image(Pairing.encode(i,token),size);
            int[] pixels=new int[size*size];
            for(int y=0;y<size;y++)for(int x=0;x<size;x++)
                pixels[y*size+x]=matrix.get(x,y)?Color.BLACK:Color.WHITE;
            bmp=Bitmap.createBitmap(pixels,size,size,Bitmap.Config.ARGB_8888);
        } catch (com.google.zxing.WriterException e) {
            message("Could not make the QR code. Try again or use the event code.");
            return;
        }
        boolean restart=!p.getBoolean("qr_reporter",false)||p.getInt("slot",0)!=i||
            Reporter.status.equals("Not reporting")||Reporter.status.startsWith("Discovery failed")||
            Reporter.status.startsWith("Could not start");
        String l=label.getText().toString().trim();
        if(!p.getString("label","").equals(l.isEmpty()?"Tablet "+i:l))restart=true;
        key.setText("");
        if(restart)startTablet(i,true,"");
        LinearLayout content=new LinearLayout(this);
        content.setOrientation(1);
        content.setPadding(dp(16),dp(8),dp(16),dp(8));
        TextView tip=text("On the dashboard phone, tap Scan tablet QR. Keep this code private.",15);
        content.addView(tip);
        ImageView picture=new ImageView(this);
        BitmapDrawable drawable=new BitmapDrawable(getResources(),bmp);
        drawable.setFilterBitmap(false);
        picture.setImageDrawable(drawable);
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        picture.setContentDescription("Tablet "+i+" pairing QR code");
        content.addView(picture,new LinearLayout.LayoutParams(-1,dp(240)));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Pair tablet #"+i).setView(content)
            .setPositiveButton("Done",null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        dialog.show();
    }
    private String[] savedPairings(){
        String[] tokens=new String[17];
        for(int i=1;i<=16;i++){
            String token=p.getString("qr_slot_"+i,"");
            if(Protocol.valid(token))tokens[i]=token;
        }
        return tokens;
    }
    private String selectionKey(String key){return Protocol.valid(key)?Selection.storageKey(key):"qr_selection";}
    private void startDashboard(String k){
        String[] tokens=savedPairings();
        boolean paired=false;
        for(String token:tokens)if(token!=null)paired=true;
        if(!Protocol.valid(k)&&!paired){message("Scan a tablet QR or enter an event code first.");return;}
        if(!k.isEmpty()&&!Protocol.valid(k)){message("The event code must be 16 characters, or leave it blank for QR pairing.");return;}
        stopService(new Intent(this,Reporter.class));
        stopWatch();peers.clear();code=k;watch=true;routes=new Pairing.Routes(k,tokens);
        int eligible=Protocol.valid(k)?Selection.ALL:pairingMask(tokens);
        selection=p.getInt(selectionKey(k),eligible)&eligible;
        p.edit().putBoolean("tablet",false).putString("key",k).apply();
        begin();show();
    }
    private int pairingMask(String[] tokens){
        int mask=0;
        for(int i=1;i<=16;i++)if(tokens[i]!=null)mask|=Selection.bit(i);
        return mask;
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=SCAN||data==null||!dash.isChecked())return;
        if(result!=RESULT_OK){
            String error=data.getStringExtra(PairScanner.ERROR);
            if(error!=null)message(error);
            return;
        }
        Pairing pair=Pairing.decode(data.getStringExtra(PairScanner.RESULT));
        if(pair==null){message("That isn’t a valid tablet pairing QR.");return;}
        String[] old=savedPairings();
        if(old[pair.slot]!=null&&!old[pair.slot].equals(pair.token)){
            new AlertDialog.Builder(this).setTitle("Replace tablet #"+pair.slot+"?")
                .setMessage("A different tablet is already paired to this number.")
                .setNegativeButton("Cancel",null).setPositiveButton("Replace",(d,w)->savePairing(pair)).show();
        }else{
            for(int i=1;i<=16;i++)if(i!=pair.slot&&pair.token.equals(old[i])){
                final int previous=i;
                new AlertDialog.Builder(this).setTitle("Move tablet #"+previous+" to #"+pair.slot+"?")
                    .setNegativeButton("Cancel",null).setPositiveButton("Move",(d,w)->savePairing(pair)).show();
                return;
            }
            savePairing(pair);
        }
    }
    private void savePairing(Pairing pair){
        // Keep the running dashboard's manual event, or the last valid saved one.
        String candidate=key.getText().toString().trim();
        String k=watch?code:Protocol.valid(candidate)?candidate:p.getString("key","");
        if(!Protocol.valid(k))k="";
        final String scope=selectionKey(k);
        String[] old=savedPairings();
        int mask=p.getInt(scope,Protocol.valid(k)?Selection.ALL:pairingMask(old));
        SharedPreferences.Editor edit=p.edit();
        for(int i=1;i<=16;i++)if(i!=pair.slot&&pair.token.equals(old[i])){
            edit.remove("qr_slot_"+i).remove(scope+"_label_"+i);
            if(k.isEmpty())mask&=~Selection.bit(i);
        }
        if(!pair.token.equals(old[pair.slot]))edit.remove(scope+"_label_"+pair.slot);
        edit.putString("qr_slot_"+pair.slot,pair.token).putInt(scope,mask|Selection.bit(pair.slot)).apply();
        key.setText(k);
        startDashboard(k);
        message("Tablet #"+pair.slot+" paired. Waiting for its battery reading.");
    }
    private void managePairings(){
        String[] tokens=savedPairings();
        ArrayList<Integer> ids=new ArrayList<>();
        ArrayList<String> names=new ArrayList<>();
        String scope=selectionKey(watch?code:p.getString("key",""));
        for(int i=1;i<=16;i++)if(tokens[i]!=null){
            ids.add(i);names.add("#"+i+"  "+p.getString(scope+"_label_"+i,"Tablet "+i));
        }
        if(ids.isEmpty()){message("No QR tablets paired yet.");return;}
        new AlertDialog.Builder(this).setTitle("Manage QR pairings")
            .setItems(names.toArray(new String[0]),(dialog,which)->{
                int i=ids.get(which);
                new AlertDialog.Builder(this).setTitle("Forget tablet #"+i+"?")
                    .setNegativeButton("Cancel",null).setPositiveButton("Forget",(d,w)->{
                        SharedPreferences.Editor edit=p.edit().remove("qr_slot_"+i).remove(scope+"_label_"+i);
                        edit.putInt("qr_selection",p.getInt("qr_selection",pairingMask(tokens))&~Selection.bit(i)).apply();
                        if(watch){
                            if(!Protocol.valid(code)&&pairingMask(savedPairings())==0){
                                stopWatch();peers.clear();rows.removeAllViews();status.setText("No QR tablets paired.");
                            }else startDashboard(code);
                        }
                    }).show();
            }).setNegativeButton("Done",null).show();
    }
    private void begin(){
        if(!watch||!visible||discovery!=null)return;
        final Pairing.Routes activeRoutes=routes;
        discoveryStatus="Looking for tablets on this Wi‑Fi";
        discovery=new NsdManager.DiscoveryListener(){
            public void onDiscoveryStarted(String type){}
            public void onDiscoveryStopped(String type){}
            public void onStartDiscoveryFailed(String type,int n){ui.post(()->{if(discovery==this){discovery=null;discoveryStatus="Discovery failed ("+n+"). Check Wi‑Fi.";show();}});}
            public void onStopDiscoveryFailed(String type,int n){}
            public void onServiceFound(NsdServiceInfo i){ui.post(()->{
                if(discovery!=this)return;
                int slot=activeRoutes.slotOf(i.getServiceName());
                if(slot==0)return;
                Peer known=peers.get(i.getServiceName());
                if(known==null&&peers.size()<64)peers.put(i.getServiceName(),new Peer(i,slot));
                else if(known!=null){known.present=true;known.address=null;known.resolveAfter=0;known.legacy=false;}
                nextResolve();
            });}
            public void onServiceLost(NsdServiceInfo i){ui.post(()->{
                if(discovery!=this)return;Peer peer=peers.get(i.getServiceName());
                if(peer!=null){peer.present=false;peer.address=null;peer.pendingAwake=AwakeProtocol.QUERY;peer.awakeSending=false;}
            });}
        };
        try{nsd.discoverServices(Protocol.TYPE,NsdManager.PROTOCOL_DNS_SD,discovery);}
        catch(RuntimeException ex){discovery=null;discoveryStatus="Could not start discovery. Check Wi‑Fi.";}
    }
    private void stopDiscovery(){
        epoch++;
        if(discovery!=null){NsdManager.DiscoveryListener old=discovery;discovery=null;try{nsd.stopServiceDiscovery(old);}catch(RuntimeException ignored){}}
        for(Peer peer:peers.values()){peer.busy=false;peer.present=false;peer.address=null;peer.resolveAfter=0;peer.pendingAwake=AwakeProtocol.QUERY;peer.awakeSending=false;}
    }
    private void stopWatch(){watch=false;stopDiscovery();}
    void nextResolve(){
        if(resolve!=null||!visible||!watch)return;
        long now=SystemClock.elapsedRealtime();
        for(Peer peer:peers.values()){
            if(!Selection.picked(selection,peer.slot)||!peer.present||peer.address!=null||peer.resolveAfter>now)continue;
            final int marker=epoch;
            resolve=new NsdManager.ResolveListener(){
                public void onResolveFailed(NsdServiceInfo i,int err){complete(null);}
                public void onServiceResolved(NsdServiceInfo i){complete(i);}
                void complete(NsdServiceInfo i){ui.post(()->{
                    if(resolve!=this)return;resolve=null;
                    if(marker==epoch&&peer.present){
                        if(i==null||i.getHost()==null)peer.resolveAfter=SystemClock.elapsedRealtime()+10000;
                        else{peer.address=i.getHost();peer.port=i.getPort();poll(peer);}
                    }
                    nextResolve();
                });}
            };
            try{nsd.resolveService(peer.info,resolve);}catch(RuntimeException e){resolve=null;peer.resolveAfter=now+10000;}
            return;
        }
    }
    private void poll(Peer peer){
        if(!Selection.picked(selection,peer.slot)||peer.address==null||peer.busy||!peer.present)return;
        int mark=epoch,port=peer.port,command=peer.pendingAwake;
        InetAddress address=peer.address;
        String token=routes.token(peer.slot);
        boolean legacy=peer.legacy;
        peer.pendingAwake=AwakeProtocol.QUERY;peer.busy=true;
        io.execute(()->{
            AwakeProtocol.Result packet=null;
            try {
                if(!legacy){
                    try {packet=AwakeProtocol.request(address,port,token,peer.slot,command);}
                    catch(java.io.EOFException|SocketException oldPeer){
                        if(command==AwakeProtocol.QUERY)
                            packet=new AwakeProtocol.Result(Protocol.read(address,port,token),AwakeProtocol.UNSUPPORTED);
                    }
                }else if(command==AwakeProtocol.QUERY)
                    packet=new AwakeProtocol.Result(Protocol.read(address,port,token),AwakeProtocol.UNSUPPORTED);
            }catch(Exception ignored){}
            final AwakeProtocol.Result result=packet;
            final long receivedAt=SystemClock.elapsedRealtime();
            ui.post(()->{
                if(mark!=epoch)return;
                peer.busy=false;
                if(command!=AwakeProtocol.QUERY)peer.awakeSending=false;
                if(!Selection.picked(selection,peer.slot)){
                    peer.pendingAwake=AwakeProtocol.QUERY;peer.awakeSending=false;return;
                }
                if(result!=null && peer.present && result.reading.slot==peer.slot){
                    peer.data=result.reading;peer.seen=receivedAt;peer.awakeState=result.state;
                    peer.legacy=result.state==AwakeProtocol.UNSUPPORTED;
                    long wallTime=System.currentTimeMillis();
                    if(batteryHistory.record(selectionKey(code),peer.info.getServiceName(),peer.slot,
                        peer.data.label,wallTime,peer.data.level)){
                        historyDirty=true;
                        if(!historyScheduled){historyScheduled=true;ui.postDelayed(historyFlush,5000);}
                    }
                    String pref=selectionKey(code)+"_label_"+peer.slot;
                    if(!peer.data.label.equals(p.getString(pref,"")))p.edit().putString(pref,peer.data.label).apply();
                    if(command!=AwakeProtocol.QUERY){
                        if(result.state==AwakeProtocol.SCREEN_OFF)message("Turn on and unlock tablet #"+peer.slot+" before enabling Stay awake.");
                        else if(result.state==AwakeProtocol.OPT_IN)message("Enable remote Stay awake on the tablet first.");
                        else if(result.state==AwakeProtocol.UNAVAILABLE)message("Tablet #"+peer.slot+" couldn’t hold its screen awake.");
                    }
                }
                else {
                    peer.address=null;peer.resolveAfter=SystemClock.elapsedRealtime()+7500;peer.legacy=false;
                    if(command!=AwakeProtocol.QUERY||peer.pendingAwake!=AwakeProtocol.QUERY)
                        message("Tablet #"+peer.slot+" didn’t confirm the change. Check its connection.");
                    peer.pendingAwake=AwakeProtocol.QUERY;peer.awakeSending=false;
                }
                if(visible&&watch){
                    if(peer.pendingAwake!=AwakeProtocol.QUERY)poll(peer);
                    show();
                }
            });
        });
    }
    private void requestAwake(Peer peer,int copies,boolean on){
        if(!watch||copies!=1||peer.address==null||!peer.present||
            !ReadingAge.fresh(SystemClock.elapsedRealtime(),peer.seen)||peer.awakeSending)return;
        if(peer.data==null)return;
        if(peer.awakeState==AwakeProtocol.OPT_IN){message("Enable Stay awake and remote control on the tablet first.");return;}
        if(!DashboardAwakePolicy.allowRequest(peer.data.plugged,peer.awakeState,on))return;
        peer.pendingAwake=on?AwakeProtocol.ENABLE:AwakeProtocol.DISABLE;
        peer.awakeSending=true;poll(peer);show();
    }
    @Override public void onStart(){
        super.onStart();visible=true;begin();nextHistoryRefreshAt=0;ui.post(pollTick);ui.post(displayTick);
    }
    @Override public void onStop(){
        visible=false;ui.removeCallbacks(pollTick);ui.removeCallbacks(displayTick);ui.removeCallbacks(historyFlush);
        historyScheduled=false;saveHistory();stopDiscovery();super.onStop();
    }
    @Override public void onDestroy(){
        if(Build.VERSION.SDK_INT>=33&&historyBack!=null)getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(historyBack);
        io.shutdownNow();updates.shutdownNow();super.onDestroy();
    }
    @Override public void onBackPressed(){if(showingHistory)closeHistory();else super.onBackPressed();}

    private void buildHistoryPage(){
        LinearLayout page=pageContent();historyScroll.addView(page);
        LinearLayout buttons=new LinearLayout(this);page.addView(buttons);
        button(buttons,"‹ Dashboard",this::closeHistory);
        page.addView(heading("Battery history",26));
        TextView caption=text("Battery percentage over time for selected tablets.",15);
        caption.setTextColor(SUBTLE);caption.setPadding(0,dp(4),0,dp(8));page.addView(caption);
        LinearLayout ranges=new LinearLayout(this);page.addView(ranges);
        Button[] rangeButtons=new Button[3];
        String[] labels={"1 hour","6 hours","24 hours"};
        for(int i=0;i<labels.length;i++){
            final int range=i;
            rangeButtons[i]=button(ranges,labels[i],()->{
                historyRange=range;
                updateRangeButtons(rangeButtons);
                renderHistory();
            });
        }
        updateRangeButtons(rangeButtons);
        historyRows=new LinearLayout(this);historyRows.setOrientation(1);page.addView(historyRows);
    }

    private void updateRangeButtons(Button[] buttons){
        for(int i=0;i<buttons.length;i++){
            boolean active=i==historyRange;
            buttons[i].setEnabled(!active);
            buttons[i].setSelected(active);
            buttons[i].setTextColor(active?ACCENT:INK);
            buttons[i].setTypeface(null,active?Typeface.BOLD:Typeface.NORMAL);
        }
    }

    private void openHistory(){
        if(showingHistory)return;
        InputMethodManager ime=getSystemService(InputMethodManager.class);
        if(ime!=null)ime.hideSoftInputFromWindow(root.getWindowToken(),0);
        root.clearFocus();showingHistory=true;
        dashboardScroll.setVisibility(View.GONE);historyScroll.setVisibility(View.VISIBLE);
        historyScroll.scrollTo(0,0);renderHistory();
        if(Build.VERSION.SDK_INT>=33){
            historyBack=this::closeHistory;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,historyBack);
        }
    }

    private void closeHistory(){
        if(!showingHistory)return;
        showingHistory=false;historyScroll.setVisibility(View.GONE);dashboardScroll.setVisibility(View.VISIBLE);
        if(Build.VERSION.SDK_INT>=33&&historyBack!=null){
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(historyBack);historyBack=null;
        }
        show();
    }

    private void saveHistory(){
        if(!historyDirty)return;
        historyDirty=false;
        historyPrefs.edit().putString("samples",batteryHistory.save(System.currentTimeMillis())).apply();
    }

    private final Runnable historyFlush=()->{
        historyScheduled=false;saveHistory();
        if(showingHistory)renderHistory();
    };

    private void renderHistory(){
        nextHistoryRefreshAt=SystemClock.elapsedRealtime()+30_000;
        long end=System.currentTimeMillis(),start=end-RANGES[historyRange];
        String historyCode=watch?code:p.getString("key","");
        String scope=selectionKey(historyCode);
        int eligible=Protocol.valid(historyCode)?Selection.ALL:pairingMask(savedPairings());
        int mask=watch?selection:p.getInt(scope,eligible)&eligible;
        historyRows.removeAllViews();
        java.text.DateFormat clock=android.text.format.DateFormat.getTimeFormat(this);
        List<BatteryHistory.Series> all=batteryHistory.series(scope,mask,end);
        int[] copies=new int[17];for(BatteryHistory.Series series:all)copies[series.slot]++;
        for(BatteryHistory.Series series:all){
            List<BatteryHistory.Point> points=series.pointsBetween(start,end);
            if(points.isEmpty())continue;
            LinearLayout card=new LinearLayout(this);card.setOrientation(1);
            card.setPadding(dp(14),dp(12),dp(14),dp(10));
            card.setBackground(surface(Color.WHITE,0xffd9e3eb,14));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
            lp.topMargin=dp(10);historyRows.addView(card,lp);
            String title=(series.label.isEmpty()?"Tablet "+series.slot:series.label+"  ·  #"+series.slot);
            if(copies[series.slot]>1)title+="  ·  …"+series.device.substring(Math.max(0,series.device.length()-4));
            card.addView(heading(title,17));
            BatteryHistory.Point last=points.get(points.size()-1);
            TextView reading=text(last.percent+"% last recorded at "+clock.format(new Date(last.time)),14);
            reading.setTextColor(SUBTLE);card.addView(reading);
            card.addView(new BatteryPlot(this,points,start,end),new LinearLayout.LayoutParams(-1,dp(148)));
        }
        if(historyRows.getChildCount()==0){
            TextView empty=text(mask==0?"No tablets selected. Choose tablets on the dashboard first.":
                "No readings in this time range. Start the dashboard and leave it open to collect readings.",15);
            empty.setPadding(dp(14),dp(14),dp(14),dp(14));
            empty.setBackground(surface(Color.WHITE,0xffd9e3eb,14));historyRows.addView(empty);
        }else{
            TextView footer=text("Stored on this phone. Gaps mean no recent readings.",13);
            footer.setTextColor(SUBTLE);footer.setPadding(0,dp(12),0,0);historyRows.addView(footer);
        }
    }
    private final Runnable pollTick=new Runnable(){public void run(){
        if(!visible)return;
        if(watch){nextResolve();for(Peer peer:peers.values())poll(peer);}
        ui.postDelayed(this,8000);
    }};
    private final Runnable displayTick=new Runnable(){public void run(){
        if(!visible)return;
        if(tab.isChecked())status.setText(Reporter.displayStatus());
        else if(showingHistory){
            // Advance the time window even in an outage, without waiting for a reading.
            if(SystemClock.elapsedRealtime()>=nextHistoryRefreshAt)renderHistory();
        }else if(watch){
            long now=SystemClock.elapsedRealtime();
            if(now>=nextStaleAt)show();
            else for(AgeLabel age:ageLabels)age.update(now);
        }
        ui.postDelayed(this,1000);
    }};
    private void checkUpdates(){
        String pending=p.getString("pending_update","");
        if(!pending.isEmpty()&&Updates.staged(this).isFile()){
            new AlertDialog.Builder(this).setTitle("Downloaded update "+pending)
                .setMessage("Install the verified download or check GitHub for a newer version.")
                .setPositiveButton("Install",(d,w)->installUpdate(pending))
                .setNeutralButton("Check again",(d,w)->lookupUpdate()).setNegativeButton("Later",null).show();
        }else lookupUpdate();
    }
    private void lookupUpdate(){
        updateButton.setEnabled(false);
        updates.execute(()->{try{
            Updates.Release latest=Updates.latest();String installed=Updates.installed(this);
            ui.post(()->{
                if(isDestroyed())return;updateButton.setEnabled(true);
                if(!ReleaseRules.newer(latest.tag,installed)){
                    new AlertDialog.Builder(this).setMessage("You're up to date ("+installed+").").setPositiveButton("OK",null).show();
                    return;
                }
                new AlertDialog.Builder(this).setTitle("Update "+latest.tag+" available")
                    .setMessage(latest.notes.isEmpty()?"Download the new version from GitHub?":latest.notes)
                    .setPositiveButton("Download",(d,w)->downloadUpdate(latest)).setNegativeButton("Later",null).show();
            });
        }catch(Exception e){updateError(e);}});
    }
    private void downloadUpdate(Updates.Release r){
        updateButton.setEnabled(false);updateButton.setText("Downloading…");
        updates.execute(()->{try{
            Updates.download(this,r);
            p.edit().putString("pending_update",r.tag).apply();
            ui.post(()->{
                if(isDestroyed())return;
                updateButton.setEnabled(true);updateButton.setText("Check for updates");
                new AlertDialog.Builder(this).setTitle("Update verified")
                    .setMessage("Install "+r.tag+" now? Android will ask you to confirm.")
                    .setPositiveButton("Install",(d,w)->installUpdate(r.tag)).setNegativeButton("Later",null).show();
            });
        }catch(Exception e){updateError(e);}});
    }
    private void updateError(Exception e){
        ui.post(()->{
            if(isDestroyed())return;updateButton.setEnabled(true);updateButton.setText("Check for updates");
            String detail=e instanceof java.net.UnknownHostException||e instanceof java.net.SocketTimeoutException?"Couldn't reach GitHub. You can still monitor tablets offline.":e.getMessage();
            new AlertDialog.Builder(this).setTitle("Update unavailable").setMessage(detail==null?"Try again when online.":detail).setPositiveButton("OK",null).show();
        });
    }
    private void installUpdate(String tag){
        if(!getPackageManager().canRequestPackageInstalls()){
            new AlertDialog.Builder(this).setTitle("Allow app updates")
                .setMessage("In Android settings, allow Tournament Battery Direct to install unknown apps. Then return here and tap Check for updates → Install.")
                .setPositiveButton("Open settings",(d,w)->{
                    try{startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}
                    catch(RuntimeException e){updateError(e);}
                }).setNegativeButton("Later",null).show();
            return;
        }
        updates.execute(()->{try{
            String installed=Updates.installed(this);
            if(!ReleaseRules.newer(tag,installed)){
                p.edit().remove("pending_update").apply();Updates.staged(this).delete();
                ui.post(()->{if(!isDestroyed())lookupUpdate();});return;
            }
            Updates.verify(this,Updates.staged(this),tag);
            ui.post(()->{
                if(isDestroyed())return;
                Uri apk=Uri.parse("content://"+getPackageName()+".update/"+Updates.FILE);
                Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(apk,"application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try{startActivity(intent);}catch(RuntimeException e){updateError(e);}
            });
        }catch(Exception e){updateError(e);}});
    }
    private void chooseTablets(){
        String k=key.getText().toString().trim();
        if(watch)k=code;
        final String active=k;
        int eligible=Protocol.valid(k)?Selection.ALL:pairingMask(savedPairings());
        if(eligible==0){message("Scan a tablet QR or enter an event code first.");return;}
        final String store=selectionKey(k);
        final int[] draft={p.getInt(store,eligible)&eligible};
        int[] options=new int[Integer.bitCount(eligible)];
        for(int i=1,j=0;i<=16;i++)if(Selection.picked(eligible,i))options[j++]=i;
        String[] names=new String[options.length];boolean[] checked=new boolean[options.length];
        for(int j=0;j<options.length;j++){
            int i=options[j];
            String label=p.getString(store+"_label_"+i,"Tablet "+i);
            boolean discovered=false;
            if(k.equals(code))for(Peer peer:peers.values())if(peer.slot==i&&peer.present){discovered=true;break;}
            names[j]="#"+i+"  "+label+(discovered?"  •  Discovered":"");
            checked[j]=Selection.picked(draft[0],i);
        }
        AlertDialog dialog=new AlertDialog.Builder(this)
            .setTitle("Choose tablets to monitor")
            .setMultiChoiceItems(names,checked,(d,index,on)->{
                int bit=Selection.bit(options[index]);if(on)draft[0]|=bit;else draft[0]&=~bit;
            })
            .setNeutralButton("Clear all",null)
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Save picks",(d,w)->{
                p.edit().putInt(store,draft[0]).apply();
                if(active.equals(code)&&watch){
                    int changed=selection^draft[0];selection=draft[0];
                    for(Peer peer:peers.values())if(Selection.picked(changed,peer.slot)){
                        peer.data=null;peer.seen=0;peer.resolveAfter=0;
                    }
                    nextResolve();for(Peer peer:peers.values())poll(peer);show();
                }else status.setText("Picks saved. Tap Start to open the dashboard.");
            }).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
            boolean clear=draft[0]!=0;draft[0]=clear?0:eligible;
            for(int i=0;i<options.length;i++)dialog.getListView().setItemChecked(i,!clear);
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setText(clear?"Select all":"Clear all");
        }));
        dialog.show();
        if(draft[0]==0)dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setText("Select all");
    }
    private void show(){
        if(!watch||showingHistory)return;
        long now=SystemClock.elapsedRealtime();
        ageLabels.clear();nextStaleAt=Long.MAX_VALUE;
        Peer[] selected=new Peer[17];int[] copies=new int[17];
        for(Peer peer:peers.values())if(peer.data!=null){
            int i=peer.data.slot;
            if(!Selection.picked(selection,i))continue;
            if(ReadingAge.fresh(now,peer.seen)){
                copies[i]++;
                nextStaleAt=Math.min(nextStaleAt,peer.seen+ReadingAge.STALE_AFTER_MS);
            }
            if(selected[i]==null||peer.seen>selected[i].seen)selected[i]=peer;
        }
        List<Integer> slots=new ArrayList<>();int online=0,low=0;
        for(int i=1;i<=16;i++){if(!Selection.picked(selection,i))continue;slots.add(i);if(copies[i]>0){online++;if(selected[i].data.level<=20&&!selected[i].data.plugged)low++;}}
        status.setText(slots.isEmpty()?"No tablets selected":online+" / "+slots.size()+" selected reachable • "+low+" low"+(online==0?"\n"+discoveryStatus:""));
        slots.sort(Comparator.comparingInt((Integer i)->copies[i]>1?0:selected[i]==null?4:copies[i]==0?1:selected[i].data.level<=20&&!selected[i].data.plugged?2:3).thenComparingInt(i->i));
        rows.removeAllViews();
        for(int i:slots){
            Peer peer=selected[i];
            String title=peer==null?"Tablet "+i:peer.data.label+"  •  #"+i;
            LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(dp(14),dp(6),dp(14),0);
            TextView name=heading(title,17);
            header.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            TextView level=text(peer==null?"—":peer.data.level+"%",24);
            level.setTypeface(null,Typeface.BOLD);
            level.setTextColor(peer!=null&&copies[i]==1&&peer.data.level<=20&&!peer.data.plugged?0xff9b3416:
                copies[i]==1?ACCENT:SUBTLE);
            level.setPadding(dp(8),0,0,0);header.addView(level);
            TextView detail=text("Not seen",14);detail.setTextColor(SUBTLE);
            detail.setPadding(dp(14),0,dp(14),dp(8));
            if(peer!=null){
                Protocol.Reading d=peer.data;
                String prefix=(copies[i]>1?"DUPLICATE SLOT • ":copies[i]==0?"STALE • ":"")+(d.plugged?"Plugged in":"On battery")+" • ";
                String suffix=d.delta==101?"":" • "+(d.delta>0?"+":"")+d.delta+" pts (recent)";
                AgeLabel age=new AgeLabel(detail,peer.seen,prefix,suffix);
                ageLabels.add(age);age.update(now);
            }
            if(peer!=null&&(copies[i]!=1||(peer.data.level<=20&&!peer.data.plugged)))detail.setTextColor(0xff9b3416);
            LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setBackground(surface(Color.WHITE,0xffd9e3eb,14));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);
            rows.addView(card,lp);card.addView(header);card.addView(detail);
            if(peer!=null&&peer.awakeState!=AwakeProtocol.UNSUPPORTED){
                if(!DashboardAwakePolicy.showSwitch(peer.data.plugged,peer.awakeState)){
                    TextView awakeInfo=text(peer.data.plugged?"Screen timeout managed by Android on power":
                        "Stay awake: allow remote control on tablet",14);
                    awakeInfo.setPadding(dp(12),0,dp(12),dp(8));
                    card.addView(awakeInfo);
                    continue;
                }
                Switch awake=new Switch(this);
                awake.setText(peer.awakeSending?"Stay awake (waiting for tablet)":"Stay awake");
                awake.setChecked(peer.awakeState==AwakeProtocol.ON);
                awake.setEnabled(copies[i]==1&&peer.present&&peer.address!=null&&!peer.awakeSending);
                awake.setContentDescription("Tablet "+i+": "+awake.getText());
                awake.setPadding(dp(12),0,dp(12),0);
                awake.setMinHeight(dp(48));
                awake.setOnCheckedChangeListener((v,on)->requestAwake(peer,copies[i],on));
                card.addView(awake);
            }
        }
    }
}
