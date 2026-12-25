package com.evan.batterydirect;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.Typeface;
import android.view.inputmethod.InputMethodManager;
import com.google.zxing.common.BitMatrix;
import android.net.nsd.*;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.*;
import android.net.Uri;
import android.provider.Settings;
import android.text.InputType;
import android.text.InputFilter;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.widget.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

@SuppressWarnings("deprecation")
public final class Main extends Activity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService updates=Executors.newSingleThreadExecutor();
    // One thread per tablet slot in each pool, so unreachable tablets can't hold up the others
    // and an outdated remembered address can't hold up the address discovery finds.
    private final ExecutorService io=Executors.newFixedThreadPool(16),askers=Executors.newFixedThreadPool(16);
    private SharedPreferences p,historyPrefs;
    private BatteryHistory batteryHistory;
    private NsdManager nsd;
    private NsdManager.DiscoveryListener discovery;
    private NsdManager.ResolveListener resolve;
    private final TreeMap<String,Peer> peers=new TreeMap<>();
    // Tablets being asked at a remembered address. They join peers once discovered or answered.
    private final Map<String,Peer> asking=new HashMap<>();
    private KnownAddresses knownAddresses;
    private boolean tabletMode;
    private LinearLayout tabletPairing,tabletLocalIp;
    private TextView tabletLocalIpValue;
    private long nextLocalIpRefreshAt;
    private TextView tabletQrHint;
    private ImageView tabletQrImage;
    private String renderedQrToken;
    private TextView status;
    private FieldUi style;
    private UiColors colors;
    private Appearance appearance;
    private LinearLayout summary;
    private TextView onlineValue, lowValue, offlineValue;
    private ImageButton menuShortcut;
    private Button historyBackButton;
    private Button scanFirst;
    private LinearLayout emptyState;
    private AccentPalette accent;
    private Button historyButton;
    private Button[] historyRangeButtons;
    private static final long[] RANGES={60*BatteryHistory.MINUTE,360*BatteryHistory.MINUTE,BatteryHistory.DAY};
    private LinearLayout root,rows,historyRows;
    private ScrollView dashboardScroll,historyScroll;
    private View historyBar;
    private ImageButton qrShortcut;
    private boolean showingHistory,historyDirty,historyScheduled;
    private int historyRange=1;
    private long nextHistoryRefreshAt;
    private final List<BatteryPlot> historyPlots=new ArrayList<>();
    private android.window.OnBackInvokedCallback historyBack;
    private boolean updateBusy;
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
        NsdServiceInfo info;
        final int slot,wireSlot;
        final Pairing.Match route;
        boolean shadowed;
        int transport=AwakeProtocol.UNKNOWN;
        InetAddress address;
        int port;
        KnownAddresses.Entry asked; // The remembered address it is being asked at, if any.
        // advertised: currently listed by discovery. A tablet that answered at a remembered
        // address is present before discovery lists it.
        boolean busy, present=true, advertised;
        long seen,resolveAfter;
        Protocol.Reading data;
        final BatteryRuntime runtime=new BatteryRuntime();
        int awakeState=AwakeProtocol.UNSUPPORTED, pendingAwake=AwakeProtocol.QUERY;
        boolean legacy,awakeSending;
        Peer(NsdServiceInfo i,Pairing.Match m){info=i;route=m;slot=m.dashboardSlot;wireSlot=m.wireSlot;}
    }
    private int dp(int n){return style.dp(n);}
    private TextView text(String s,int size){return style.label(s,size,colors.ink);}
    private TextView heading(String s,int size){return style.heading(s,size);}
    private GradientDrawable surface(int color,int outline,int radius){return style.shape(color,outline,radius);}
    private Button action(String name,Runnable task){
        Button b=new Button(this);
        b.setText(name);b.setAllCaps(false);b.setStateListAnimator(null);
        b.setBackgroundTintList(null);b.setOnClickListener(v->task.run());
        return b;
    }
    private AlertDialog.Builder panel(){
        return new AlertDialog.Builder(this,colors.dark?R.style.ManagerDialogDark:R.style.ManagerDialog){
            @Override public AlertDialog create(){
                AlertDialog dialog=super.create();
                // Style the stock Android actions without replacing their validation or dismissal behavior.
                dialog.getWindow().getDecorView().post(()->{
                    for(int id:new int[]{AlertDialog.BUTTON_NEUTRAL,AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_POSITIVE}){
                        Button button=dialog.getButton(id);
                        if(button==null)continue;
                        button.setAllCaps(false);
                        boolean destructive="Erase app data".contentEquals(button.getText())||
                            "Forget".contentEquals(button.getText());
                        button.setTextColor(destructive?colors.alert:id==AlertDialog.BUTTON_NEGATIVE?colors.subtle:accent.foreground);
                    }
                });
                return dialog;
            }
        };
    }
    private ScrollView pageScroll(){ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);return scroll;}
    private LinearLayout pageContent(){
        LinearLayout content=new LinearLayout(this);content.setOrientation(1);
        int inset=Math.max(16,(getResources().getConfiguration().screenWidthDp-1000)/2);
        content.setPadding(dp(inset),dp(10),dp(inset),dp(20));return content;
    }
    private void configureBars(FrameLayout frame){
        Window window=getWindow();
        window.setStatusBarColor(Build.VERSION.SDK_INT>=30?Color.TRANSPARENT:colors.surface);
        window.setNavigationBarColor(Build.VERSION.SDK_INT>=30?Color.TRANSPARENT:colors.surface);
        if(Build.VERSION.SDK_INT>=30){
            window.setDecorFitsSystemWindows(false);
            WindowInsetsController controller=window.getInsetsController();
            if(controller!=null){
                int light=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(colors.dark?0:light,light);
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
            int light=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            decor.setSystemUiVisibility((decor.getSystemUiVisibility()&~light)|(colors.dark?0:light));
        }
    }
    @Override public void onCreate(Bundle state){
        p=getSharedPreferences("setup",MODE_PRIVATE);
        appearance=Appearance.saved(p.getString(Appearance.KEY,null));
        boolean systemDark=(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
            ==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        colors=appearance.isDark(systemDark)?UiColors.DARK:UiColors.LIGHT;
        setTheme(colors.dark?R.style.ManagerDark:R.style.ManagerLight);
        super.onCreate(state);style=new FieldUi(this,colors);nsd=getSystemService(NsdManager.class);
        accent=new AccentPalette(p.getInt("accent_rgb",AccentPalette.DEFAULT),colors);
        LauncherIcons.apply(this,launcherPreset(accent.selected,p.getBoolean("match_launcher_accent",true)));
        if(!p.contains("id"))p.edit().putString("id",UUID.randomUUID().toString().substring(0,8)).apply();
        if(state!=null)historyRange=Math.max(0,Math.min(RANGES.length-1,state.getInt("historyRange",1)));
        historyPrefs=getSharedPreferences("battery_history",MODE_PRIVATE);
        batteryHistory=BatteryHistory.load(historyPrefs.getString("samples",""),System.currentTimeMillis());
        knownAddresses=KnownAddresses.load(p.getString("known_addresses",""),System.currentTimeMillis());
        FrameLayout frame=new FrameLayout(this);frame.setBackgroundColor(colors.surface);
        dashboardScroll=pageScroll();root=pageContent();dashboardScroll.addView(root);
        historyScroll=pageScroll();historyScroll.setVisibility(View.GONE);buildHistoryPage();
        frame.addView(dashboardScroll,new FrameLayout.LayoutParams(-1,-1));
        frame.addView(historyScroll,new FrameLayout.LayoutParams(-1,-1));
        setContentView(frame);configureBars(frame);
        LinearLayout toolbar=style.row();root.addView(toolbar,style.gap(0,14));
        menuShortcut=toolbarIcon(false,"Open menu");
        toolbar.addView(menuShortcut,new LinearLayout.LayoutParams(dp(48),dp(48)));
        menuShortcut.setOnClickListener(v->showMenu());
        TextView title=heading(getString(R.string.app_name),22);
        title.setGravity(Gravity.CENTER);title.setPadding(dp(4),0,dp(4),0);
        toolbar.addView(title,style.flex());
        qrShortcut=toolbarIcon(true,"Scan tablet QR");
        toolbar.addView(qrShortcut,new LinearLayout.LayoutParams(dp(48),dp(48)));
        qrShortcut.setOnClickListener(v->scanTablet());

        summary=style.row();summary.setPadding(dp(5),dp(13),dp(5),dp(13));
        onlineValue=style.metric(summary,"Online");
        style.separator(summary,true);
        lowValue=style.metric(summary,"Low battery");
        style.separator(summary,true);
        offlineValue=style.metric(summary,"Offline");
        root.addView(summary);
        status=text("",15);status.setPadding(dp(16),dp(13),dp(16),dp(13));
        status.setGravity(Gravity.CENTER);root.addView(status,style.gap(0,0));

        LinearLayout toolsBar=style.row();historyBar=toolsBar;root.addView(toolsBar,style.gap(7,5));
        toolsBar.addView(heading("Tablets",20),style.flex());
        historyButton=action("History",this::openHistory);
        historyButton.setContentDescription("Battery history");
        toolsBar.addView(historyButton,new LinearLayout.LayoutParams(-2,-2));

        emptyState=style.column();style.card(emptyState);
        emptyState.setPadding(dp(20),dp(26),dp(20),dp(24));
        emptyState.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView first=heading("Pair your first tablet",20);first.setGravity(Gravity.CENTER);
        emptyState.addView(first);
        TextView how=style.label("Open Tablet Manager on the tablet, then scan its QR code here.",15,colors.subtle);
        how.setGravity(Gravity.CENTER);emptyState.addView(how,style.gap(8,19));
        scanFirst=action("Scan tablet QR",this::scanTablet);
        emptyState.addView(scanFirst);
        TextView legacy=style.label("Change device mode or enter an event code in Menu → Settings.",13,colors.subtle);
        legacy.setGravity(Gravity.CENTER);emptyState.addView(legacy,style.gap(15,0));
        root.addView(emptyState);emptyState.setVisibility(View.GONE);
        rows=style.column();root.addView(rows);

        tabletLocalIp=style.column();style.card(tabletLocalIp);
        tabletLocalIp.setPadding(dp(16),dp(12),dp(16),dp(12));
        tabletLocalIp.addView(heading("Local IP address",16));
        tabletLocalIpValue=style.label(TabletLocalAddress.NONE,14,colors.ink);
        tabletLocalIp.addView(tabletLocalIpValue,style.gap(5,0));
        root.addView(tabletLocalIp,style.gap(10,0));

        tabletPairing=style.column();style.card(tabletPairing);
        tabletPairing.setGravity(Gravity.CENTER_HORIZONTAL);
        tabletPairing.setPadding(dp(20),dp(24),dp(20),dp(22));
        TextView pairTitle=heading("Pair this tablet",22);pairTitle.setGravity(Gravity.CENTER);
        tabletPairing.addView(pairTitle);
        tabletQrHint=style.label("",15,colors.subtle);tabletQrHint.setGravity(Gravity.CENTER);
        tabletPairing.addView(tabletQrHint,style.gap(8,8));
        tabletQrImage=new ImageView(this);tabletQrImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        tabletPairing.addView(tabletQrImage,new LinearLayout.LayoutParams(-1,dp(264)));
        TextView privacy=style.label("Keep this code private",13,colors.subtle);
        style.glyph(privacy,FieldIcon.LOCK,colors.subtle,16);privacy.setGravity(Gravity.CENTER);
        tabletPairing.addView(privacy,new LinearLayout.LayoutParams(-2,-2));
        root.addView(tabletPairing,style.gap(14,0));
        addVersionFooter();
        applyAccent();
        Boolean savedMode=p.contains("tablet")?p.getBoolean("tablet",false):null;
        applyRole(DeviceMode.initialTabletMode(savedMode,getResources().getConfiguration().smallestScreenWidthDp));
        if(state!=null&&!tabletMode&&state.getBoolean("showingHistory"))openHistory();
    }

    private void scanTablet(){
        startActivityForResult(new Intent(this,PairScanner.class),SCAN);
    }

    private void addVersionFooter(){
        String version;
        try{version=Updates.installed(this);}
        catch(Exception e){return;}
        if(version==null||version.trim().isEmpty())return;
        // Fill unused space on short pages, but keep the footer after all scrollable content.
        root.addView(new Space(this),new LinearLayout.LayoutParams(-1,0,1));
        TextView footer=text("Version "+version,12);
        footer.setTextColor(colors.subtle);
        footer.setGravity(Gravity.RIGHT);
        footer.setPadding(0,dp(16),0,0);
        root.addView(footer,new LinearLayout.LayoutParams(-1,-2));
    }

    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        state.putBoolean("showingHistory",showingHistory);
        state.putInt("historyRange",historyRange);
    }

    private ImageButton toolbarIcon(boolean qr,String description){
        ImageButton icon=new ImageButton(this);
        icon.setPadding(dp(12),dp(12),dp(12),dp(12));
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        styleToolbarIcon(icon,qr);
        icon.setContentDescription(description);
        icon.setTooltipText(description);
        return icon;
    }

    private void styleToolbarIcon(ImageButton icon,boolean qr){
        icon.setImageDrawable(new ToolbarIcon(qr,qr?accent.foreground:colors.ink));
        icon.setBackground(style.touch(qr?accent.tint:colors.card,qr?0:colors.border,15,accent));
    }

    private void applyAccent(){
        style.button(historyButton,Color.TRANSPARENT,accent.foreground,0,accent);
        historyButton.setPadding(dp(10),dp(8),dp(4),dp(8));
        style.glyph(historyButton,FieldIcon.HISTORY,accent.foreground,20);
        style.button(historyBackButton,colors.card,accent.foreground,colors.border,accent);
        style.glyph(historyBackButton,FieldIcon.BACK,accent.foreground,20);
        style.button(scanFirst,accent.foreground,accent.onForeground,0,accent);
        style.glyph(scanFirst,FieldIcon.PLUS,accent.onForeground,20);
        status.setBackground(surface(accent.tint,colors.border,16));status.setTextColor(accent.foreground);
        summary.setBackground(surface(accent.tint,colors.border,17));
        onlineValue.setTextColor(accent.foreground);
        styleToolbarIcon(menuShortcut,false);styleToolbarIcon(qrShortcut,true);
        updateRangeButtons(historyRangeButtons);
    }

    private static LauncherPalette launcherPreset(int color,boolean match){
        return match?LauncherPalette.closest(color):LauncherPalette.TEAL;
    }

    private void saveAccent(int color,boolean match){
        p.edit().putInt("accent_rgb",color).putBoolean("match_launcher_accent",match).apply();
        accent=new AccentPalette(color,colors);
        applyAccent();
        if(!tabletMode)show();
        if(!LauncherIcons.apply(this,launcherPreset(color,match)))
            message("Accent saved. The launcher icon couldn’t be changed.");
    }

    private void applyRole(boolean tablet){
        tabletMode=tablet;
        p.edit().putBoolean("tablet",tablet).apply();
        tabletPairing.setVisibility(tablet?View.VISIBLE:View.GONE);
        tabletLocalIp.setVisibility(tablet?View.VISIBLE:View.GONE);
        nextLocalIpRefreshAt=0;
        for(View view:new View[]{rows,historyBar})view.setVisibility(tablet?View.GONE:View.VISIBLE);
        qrShortcut.setVisibility(tablet?View.INVISIBLE:View.VISIBLE);
        summary.setVisibility(View.GONE);status.setVisibility(View.VISIBLE);
        emptyState.setVisibility(View.GONE);
        if(tablet){
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            stopWatch();prepareTablet();if(visible)Reporter.ensureRunning(this);showReporterStatus();
        }else{
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            startDashboard(dashboardCode());
        }
    }

    private void showReporterStatus(){
        String line=Reporter.displayStatus();
        if(!android.text.TextUtils.equals(status.getText(),line))status.setText(line);
        refreshTabletQr();
        if(visible)refreshTabletLocalIp();
    }

    private void refreshTabletLocalIp(){
        long now=SystemClock.elapsedRealtime();
        if(now<nextLocalIpRefreshAt)return;
        nextLocalIpRefreshAt=now+5000;
        TabletLocalAddress addresses=new TabletLocalAddress();
        ConnectivityManager manager=getSystemService(ConnectivityManager.class);
        if(manager!=null)try{
            for(Network network:manager.getAllNetworks()){
                NetworkCapabilities caps=manager.getNetworkCapabilities(network);
                if(caps==null||caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    ||caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))continue;
                boolean ethernet=caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
                boolean wifi=caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                if(!ethernet&&!wifi)continue;
                LinkProperties link=manager.getLinkProperties(network);
                if(link==null)continue;
                for(LinkAddress address:link.getLinkAddresses()){
                    if(ethernet)addresses.add(true,address.getAddress());
                    else if(wifi)addresses.add(false,address.getAddress());
                }
            }
        }catch(SecurityException ignored){}
        String line=addresses.display();
        if(!android.text.TextUtils.equals(tabletLocalIpValue.getText(),line))tabletLocalIpValue.setText(line);
    }

    private final class ActionPanel {
        final LinearLayout list=style.column();
        final AlertDialog dialog;

        ActionPanel(String title){
            ScrollView scroll=new ScrollView(Main.this);
            scroll.addView(list);
            list.setPadding(dp(14),dp(6),dp(14),dp(4));
            dialog=panel().setTitle(title).setView(scroll).setNegativeButton("Close",null).create();
        }

        View add(int glyph,String title,String detail,Runnable action){
            boolean danger=glyph==FieldIcon.ALERT;
            int tone=danger?colors.alert:accent.foreground;
            LinearLayout row=style.row();
            row.setPadding(dp(8),dp(10),dp(8),dp(10));
            row.setMinimumHeight(dp(58));
            row.setBackground(style.touch(colors.card,0,12,accent));
            ImageView icon=new ImageView(Main.this);
            icon.setBackground(surface(danger?colors.alertTint:accent.tint,0,11));
            icon.setPadding(dp(8),dp(8),dp(8),dp(8));icon.setImageDrawable(new FieldIcon(glyph,tone));
            row.addView(icon,new LinearLayout.LayoutParams(dp(36),dp(36)));
            LinearLayout labels=style.column();labels.setPadding(dp(12),0,dp(6),0);
            TextView label=text(title,16);label.setTypeface(Typeface.create("sans-serif-medium",0));
            if(danger)label.setTextColor(colors.alert);labels.addView(label);
            if(detail!=null)labels.addView(style.label(detail,13,colors.subtle),style.gap(3,0));
            row.addView(labels,style.flex());
            if(glyph==FieldIcon.PALETTE){
                View sample=new View(Main.this);sample.setBackground(surface(accent.selected,colors.border,12));
                row.addView(sample,new LinearLayout.LayoutParams(dp(22),dp(22)));
            }else{
                ImageView arrow=new ImageView(Main.this);
                arrow.setImageDrawable(new FieldIcon(FieldIcon.CHEVRON,colors.subtle));
                row.addView(arrow,new LinearLayout.LayoutParams(dp(18),dp(18)));
            }
            row.setContentDescription(detail==null?title:title+". "+detail);
            row.setFocusable(true);row.setOnClickListener(v->{dialog.dismiss();action.run();});
            list.addView(row);
            return row;
        }

        void divide(){style.separator(list,false);}
        void show(){dialog.show();}
    }

    private void showMenu(){
        ActionPanel menu=new ActionPanel(tabletMode?"Tablet menu":"Dashboard menu");
        if(tabletMode){
            menu.add(FieldIcon.RETRY,"Retry reporting",null,()->Reporter.applySettings(this));
        }else{
            menu.add(FieldIcon.TABLET,"Choose tablets",null,this::chooseTablets);
            menu.add(FieldIcon.LINK,"Manage pairings",null,this::managePairings);
            menu.add(FieldIcon.COPY,"Add another dashboard",null,this::showDashboardSetup);
        }
        menu.divide();
        View updates=menu.add(FieldIcon.RETRY,updateBusy?"Checking or downloading…":"Check for updates",null,this::checkUpdates);
        if(updateBusy){updates.setEnabled(false);updates.setAlpha(.6f);}
        menu.add(FieldIcon.SETTINGS,"Settings",null,this::showSettings);
        menu.show();
    }

    private void showSettings(){
        ActionPanel menu=new ActionPanel("Settings");
        menu.add(FieldIcon.TABLET,"Device mode",tabletMode?"Tablet (reporting)":"Dashboard",this::confirmDeviceMode);
        menu.add(FieldIcon.MOON,"Appearance",appearance.label,this::chooseAppearance);
        menu.add(FieldIcon.PALETTE,"Accent color",AccentPalette.hex(accent.selected),this::chooseAccent);
        if(tabletMode){
            menu.add(FieldIcon.NOTIFICATIONS,"Notification settings",null,this::openNotificationSettings);
            if(usesLegacyEventCode())
                menu.add(FieldIcon.KEY,"Change legacy event code",null,()->editEventCode(true));
        }else{
            menu.add(FieldIcon.EDIT,"Rename tablets","Names on this dashboard",this::chooseTabletToRename);
            menu.add(FieldIcon.KEY,"Event code","Connect older tablets",()->editEventCode(false));
        }
        menu.divide();
        menu.add(FieldIcon.ALERT,"Reset app data","This device only",this::confirmReset);
        menu.show();
    }

    private void chooseAppearance(){
        Appearance[] modes=Appearance.values();
        String[] names=new String[modes.length];
        for(int i=0;i<modes.length;i++)names[i]=modes[i].label;
        panel().setTitle("Appearance").setSingleChoiceItems(names,appearance.ordinal(),(dialog,index)->{
            dialog.dismiss();
            if(modes[index]==appearance)return;
            if(updateBusy){message("Wait for the update check or download to finish, then change appearance.");return;}
            p.edit().putString(Appearance.KEY,modes[index].name()).apply();
            recreate();
        }).setNegativeButton("Cancel",null).show();
    }

    private void confirmDeviceMode(){
        final boolean report=!tabletMode;
        String target=report?"Tablet":"Dashboard";
        String effect=report
            ?"This device will stop monitoring other tablets and start reporting its own battery."
            :"This device will stop reporting its battery and can monitor paired tablets instead.";
        panel().setTitle("Switch to "+target+" mode?")
            .setMessage(effect+" Saved pairings and battery history are kept.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Switch to "+target,(dialog,which)->{
                saveHistory();
                applyRole(report);
            }).show();
    }

    private void chooseAccent(){
        ScrollView scroll=new ScrollView(this);
        LinearLayout content=pageContent();
        content.setPadding(dp(24),dp(8),dp(24),dp(8));scroll.addView(content);
        LinearLayout sampleRow=style.row();
        View preview=new View(this);preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        sampleRow.addView(preview,new LinearLayout.LayoutParams(dp(48),dp(48)));
        EditText hex=new EditText(this);style.field(hex,accent);
        hex.setHint("#3366FF");hex.setContentDescription("Hex color");
        hex.setSingleLine(true);hex.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hex.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
        hex.setTypeface(Typeface.MONOSPACE);hex.setText(AccentPalette.hex(accent.selected));
        LinearLayout.LayoutParams inputParams=style.flex();inputParams.setMarginStart(dp(12));
        sampleRow.addView(hex,inputParams);content.addView(sampleRow,style.gap(2,8));

        int[] quick={0xff126a73,0xff3158cb,0xff843dcd,0xffd23372,0xffdd6021,0xff374151};
        String[] swatchNames={"Teal","Blue","Purple","Pink","Orange","Graphite"};
        LinearLayout swatches=style.row();content.addView(swatches,style.gap(0,6));
        for(int i=0;i<quick.length;i++){
            final int color=quick[i];
            FrameLayout holder=new FrameLayout(this);
            holder.setBackground(style.touch(Color.TRANSPARENT,0,12,accent));
            holder.setContentDescription("Use "+swatchNames[i]+", "+AccentPalette.hex(color));
            holder.setFocusable(true);
            holder.setOnClickListener(v->hex.setText(AccentPalette.hex(color)));
            View swatch=new View(this);swatch.setBackground(surface(color,0,15));
            holder.addView(swatch,new FrameLayout.LayoutParams(dp(28),dp(28),Gravity.CENTER));
            swatches.addView(holder,new LinearLayout.LayoutParams(0,dp(48),1));
        }
        int[] shifts={16,8,0};String[] names={"Red","Green","Blue"};
        SeekBar[] sliders=new SeekBar[3];TextView[] labels=new TextView[3];
        for(int i=0;i<3;i++){
            LinearLayout channel=style.row();
            TextView label=text(names[i],14);
            channel.addView(label);
            sliders[i]=new SeekBar(this);sliders[i].setMax(255);sliders[i].setContentDescription(names[i]);
            channel.addView(sliders[i],new LinearLayout.LayoutParams(0,dp(48),1));
            labels[i]=style.label("255",13,colors.subtle);labels[i].setTypeface(Typeface.MONOSPACE);
            labels[i].setGravity(Gravity.END);labels[i].setMinEms(3);channel.addView(labels[i]);
            content.addView(channel);
        }
        style.separator(content,false);
        Switch matchIcon=new Switch(this);
        matchIcon.setText("Match launcher icon");style.toggle(matchIcon,accent);
        matchIcon.setChecked(p.getBoolean("match_launcher_accent",true));content.addView(matchIcon);
        LinearLayout iconRow=new LinearLayout(this);iconRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iconPreview=new ImageView(this);
        iconPreview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        iconRow.addView(iconPreview,new LinearLayout.LayoutParams(dp(44),dp(44)));
        TextView iconLabel=text("",15);
        iconLabel.setPadding(dp(10),0,0,0);iconRow.addView(iconLabel,new LinearLayout.LayoutParams(0,-2,1));
        iconRow.setBackground(surface(colors.surface,0,14));
        iconRow.setPadding(dp(12),dp(10),dp(12),dp(10));
        content.addView(iconRow);
        TextView iconNote=text("Some launchers may need you to add the home-screen icon again.",13);
        iconNote.setTextColor(colors.subtle);iconNote.setPadding(0,dp(10),0,0);content.addView(iconNote);
        LauncherPalette[] shownIcon={null};
        java.util.function.IntConsumer syncIcon=color->{
            LauncherPalette preset=launcherPreset(color,matchIcon.isChecked());
            if(shownIcon[0]==preset)return;
            shownIcon[0]=preset;
            iconPreview.setImageResource(LauncherIcons.icon(preset));
            iconLabel.setText(preset.label+" launcher icon");
        };
        matchIcon.setOnCheckedChangeListener((v,match)->{
            Integer entered=AccentPalette.parse(hex.getText().toString());
            syncIcon.accept(entered!=null?entered:accent.selected);
        });
        boolean[] updating={false};
        java.util.function.IntConsumer syncPreview=color->{
            updating[0]=true;
            syncIcon.accept(color);
            AccentPalette sample=new AccentPalette(color,colors);
            preview.setBackground(surface(sample.selected,colors.border,14));style.toggle(matchIcon,sample);
            ColorStateList sliderTint=ColorStateList.valueOf(sample.foreground);
            for(int i=0;i<3;i++){
                int value=(color >>> shifts[i]) & 255;
                labels[i].setText(String.valueOf(value));sliders[i].setProgress(value);
                sliders[i].setProgressTintList(sliderTint);sliders[i].setThumbTintList(sliderTint);
            }
            updating[0]=false;
        };
        syncPreview.accept(accent.selected);
        hex.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                Integer color=AccentPalette.parse(s.toString());
                if(!updating[0]&&color!=null){hex.setError(null);syncPreview.accept(color);}
            }
            public void afterTextChanged(Editable s){}
        });
        for(SeekBar slider:sliders)slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){}
            public void onProgressChanged(SeekBar bar,int value,boolean fromUser){
                if(!fromUser||updating[0])return;
                int color=0xff000000;
                for(int i=0;i<3;i++)color|=sliders[i].getProgress()<<shifts[i];
                hex.setText(AccentPalette.hex(color));
            }
        });
        content.setFocusableInTouchMode(true);content.requestFocus();
        AlertDialog dialog=panel().setTitle("Accent color").setView(scroll)
            .setNeutralButton("Default",null).setNegativeButton("Cancel",null)
            .setPositiveButton("Save",null).create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->hex.setText(AccentPalette.hex(AccentPalette.DEFAULT)));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            Integer color=AccentPalette.parse(hex.getText().toString());
            if(color==null){hex.setError("Enter six hex digits, like #3366FF.");return;}
            saveAccent(color,matchIcon.isChecked());dialog.dismiss();
        });
    }

    private void confirmReset(){
        boolean tablet=tabletMode;
        String detail="This permanently erases this device’s pairings, event code, names, battery history, and app settings. The app will close. Other devices’ data will not be erased.";
        if(tablet)detail+=" Reporting stops on this tablet, and you’ll need to set it up again and re-scan its new pairing QR on any dashboards that used it.";
        else detail+=" Set up this dashboard again when you reopen the app.";
        AlertDialog dialog=panel()
            .setTitle("Reset app data on this device?")
            .setMessage(detail)
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Erase app data",(d,w)->{
                ActivityManager manager=getSystemService(ActivityManager.class);
                try{
                    if(manager!=null&&manager.clearApplicationUserData())return;
                }catch(SecurityException ignored){}
                message("Could not reset app data. Use Android Settings → Apps → Tablet Manager → Storage.");
            }).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(colors.alert));
        dialog.show();
    }

    private String dashboardCode(){
        String saved=p.getString("dashboard_key",p.getString("key",""));
        return Protocol.validEvent(saved)?saved:"";
    }

    private boolean usesLegacyEventCode(){
        return !p.getBoolean("qr_reporter",false)&&Selection.bit(p.getInt("slot",0))!=0&&
            Protocol.validEvent(p.getString("key",""));
    }

    private void prepareTablet(){
        String token=tabletQrToken();
        // Keep an existing wire slot (manual mode and older dashboards still use it).
        // A fresh tablet can use the same wire slot as every other private QR endpoint.
        if(!Reporter.isConfigured(p))
            p.edit().putBoolean("qr_reporter",true).putInt("slot",1)
                .putString("tablet_qr_token",token).apply();
    }

    private void editEventCode(boolean tablet){
        LinearLayout content=new LinearLayout(this);content.setOrientation(1);
        content.setPadding(dp(24),dp(8),dp(24),0);
        content.addView(text(tablet?"Enter the dashboard’s event code.":
            "Use the same code on your event tablets, or leave blank for QR pairing only.",15));
        EditText input=new EditText(this);style.field(input,accent);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        // Validate on Save instead of silently truncating a longer pasted credential.
        input.setHint("6–16 characters");
        input.setText(tablet?p.getString("key",""):dashboardCode());
        content.addView(input,style.gap(12,0));
        content.addView(style.label("Use A–Z, a–z, 0–9, - or _. Codes are case-sensitive.",13,colors.subtle),style.gap(6,0));
        content.addView(style.label("Shorter codes (6–15) require updated devices and are read-only. "
            +"Pair by QR for Stay awake. Generated 16-character codes are stronger.",14,colors.subtle),style.gap(12,0));
        ScrollView scroll=new ScrollView(this);scroll.addView(content);
        AlertDialog.Builder builder=panel().setTitle("Event code").setView(scroll)
            .setNegativeButton("Cancel",null).setPositiveButton("Save",null);
        if(!tablet)builder.setNeutralButton("New code",null);
        AlertDialog dialog=builder.create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String entered=input.getText().toString();
            if(!Protocol.validEvent(entered)&&(tablet||!entered.isEmpty())){
                input.setError("Enter 6–16 letters, numbers, hyphens or underscores.");return;
            }
            if(tablet){
                if(!usesLegacyEventCode()){dialog.dismiss();return;}
                p.edit().putString("key",entered).apply();
                Reporter.applySettings(this);
            }else startDashboard(entered);
            dialog.dismiss();
        });
        if(!tablet)dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
            input.setText(Protocol.newKey());input.setSelection(input.length());
        });
    }
    private void message(String value){Toast.makeText(this,value,Toast.LENGTH_LONG).show();}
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
                message("Open Android Settings → Apps → Tablet Manager → Notifications.");
            }
        }
    }
    private String tabletQrToken(){
        String token=p.getString("tablet_qr_token","");
        if(Protocol.valid(token))return token;
        token=Protocol.newKey();
        p.edit().putString("tablet_qr_token",token).apply();
        return token;
    }

    private void refreshTabletQr(){
        boolean ready=Reporter.qrAvailable;
        tabletQrImage.setVisibility(ready?View.VISIBLE:View.GONE);
        tabletQrHint.setText(ready?"Use the QR button on your dashboard to assign this tablet its next available number.":
            "The pairing QR appears when reporting is online.");
        if(!ready)return;
        String token=tabletQrToken();
        if(token.equals(renderedQrToken))return;
        try{
            tabletQrImage.setImageDrawable(qrDrawable(Pairing.encode(token),348));
            tabletQrImage.setContentDescription("Tablet pairing QR code");
            renderedQrToken=token;
        }catch(com.google.zxing.WriterException e){
            tabletQrImage.setImageDrawable(null);renderedQrToken=null;
            tabletQrHint.setText("Could not display the pairing QR.");
        }
    }
    private BitmapDrawable qrDrawable(String payload,int size) throws com.google.zxing.WriterException{
        BitMatrix matrix=PairQr.image(payload,size);
        int[] pixels=new int[size*size];
        for(int y=0;y<size;y++)for(int x=0;x<size;x++)
            pixels[y*size+x]=matrix.get(x,y)?Color.BLACK:Color.WHITE;
        BitmapDrawable drawable=new BitmapDrawable(getResources(),
            Bitmap.createBitmap(pixels,size,size,Bitmap.Config.ARGB_8888));
        drawable.setFilterBitmap(false);
        return drawable;
    }

    private void showDashboardSetup(){
        String event=watch?code:dashboardCode();
        String[] tokens=savedPairings();
        int eligible=event.isEmpty()?pairingMask(tokens):Selection.ALL;
        if(eligible==0){message("Pair a tablet or enter an event code first.");return;}
        try{
            DashboardSetup setup=new DashboardSetup(event,p.getInt(selectionKey(event),eligible)&eligible,tokens);
            ScrollView scroll=new ScrollView(this);
            LinearLayout content=new LinearLayout(this);
            content.setPadding(dp(24),dp(8),dp(24),dp(8));
            content.setOrientation(1);
            scroll.addView(content);
            content.addView(text("On the other phone, open Dashboard and scan this code. Use the same local network for both dashboards.",15));
            ImageView qr=new ImageView(this);
            qr.setScaleType(ImageView.ScaleType.FIT_CENTER);
            qr.setImageDrawable(qrDrawable(setup.encode(),576));
            qr.setContentDescription("Private dashboard setup QR code");
            content.addView(qr,new LinearLayout.LayoutParams(-1,dp(280)));
            TextView privacy=style.label("Only share with someone you trust. This copies pairings, any event code and access to authorized Stay awake controls.",14,colors.subtle);
            privacy.setBackground(surface(colors.surface,0,13));privacy.setPadding(dp(12),dp(12),dp(12),dp(12));
            content.addView(privacy);
            AlertDialog dialog=panel().setTitle("Add another dashboard")
                .setView(scroll).setPositiveButton("Done",null).create();
            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            dialog.show();
        }catch(IllegalArgumentException|com.google.zxing.WriterException e){
            message("Could not create a dashboard code. Check your pairings and try again.");
        }
    }
    private void confirmDashboardSetup(DashboardSetup setup){
        boolean existing=Protocol.validEvent(dashboardCode())||pairingMask(savedPairings())!=0;
        String pairings=setup.pairedCount+" QR "+(setup.pairedCount==1?"pairing":"pairings");
        String summary="Copy "+pairings+(setup.event.isEmpty()?"":" and the event code")+" to this phone?";
        if(!setup.event.isEmpty()&&!Protocol.valid(setup.event))
            summary+=" The short event code requires updated devices and allows monitoring only. QR controls are unchanged.";
        if(existing)summary+=" This replaces the current pairings and event code on this phone only.";
        summary+=" The other phone and the tablets won’t change.";
        panel().setTitle("Copy dashboard setup?")
            .setMessage(summary).setNegativeButton("Cancel",null)
            .setPositiveButton(existing?"Replace setup":"Copy setup",(d,w)->applyDashboardSetup(setup)).show();
    }
    private void applyDashboardSetup(DashboardSetup setup){
        String prior=watch?code:dashboardCode();
        String[] old=savedPairings();
        String scope=selectionKey(setup.event);
        SharedPreferences.Editor edit=p.edit().putString("dashboard_key",setup.event).putInt(scope,setup.selection);
        for(int i=1;i<=16;i++){
            String token=setup.token(i);
            if(token==null)edit.remove("qr_slot_"+i);else edit.putString("qr_slot_"+i,token);
            if(!Objects.equals(old[i],token)||!prior.equals(setup.event))edit.remove(scope+"_label_"+i);
        }
        edit.apply();
        startDashboard(setup.event);
        message("Dashboard setup copied. Looking for tablets.");
    }

    private String[] savedPairings(){
        String[] tokens=new String[17];
        for(int i=1;i<=16;i++){
            String token=p.getString("qr_slot_"+i,"");
            if(Protocol.valid(token))tokens[i]=token;
        }
        return tokens;
    }
    private String selectionKey(String key){return Protocol.validEvent(key)?Selection.storageKey(key):"qr_selection";}
    private void startDashboard(String k){
        String[] tokens=savedPairings();
        stopService(new Intent(this,Reporter.class));
        stopWatch();peers.clear();code=k;routes=new Pairing.Routes(k,tokens);
        p.edit().putBoolean("tablet",false).putString("dashboard_key",k).apply();
        int eligible=Protocol.validEvent(k)?Selection.ALL:pairingMask(tokens);
        selection=p.getInt(selectionKey(k),eligible)&eligible;
        emptyState.setVisibility(eligible==0?View.VISIBLE:View.GONE);
        summary.setVisibility(View.GONE);status.setVisibility(View.GONE);
        if(eligible==0){
            ageLabels.clear();rows.removeAllViews();
            return;
        }
        watch=true;begin();show();
    }
    private int pairingMask(String[] tokens){
        int mask=0;
        for(int i=1;i<=16;i++)if(tokens[i]!=null)mask|=Selection.bit(i);
        return mask;
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=SCAN||data==null||tabletMode)return;
        if(result!=RESULT_OK){
            String error=data.getStringExtra(PairScanner.ERROR);
            if(error!=null)message(error);
            return;
        }
        String payload=data.getStringExtra(PairScanner.RESULT);
        DashboardSetup setup=DashboardSetup.decode(payload);
        if(setup!=null){confirmDashboardSetup(setup);return;}
        Pairing pair=Pairing.decode(payload);
        if(pair==null){message("That isn’t a valid tablet pairing QR.");return;}
        savePairing(pair.token);
    }
    private void savePairing(String token){
        String k=watch?code:dashboardCode();
        if(token.equals(k)){message("A shared event code isn’t a private tablet pairing.");return;}
        final String scope=selectionKey(k);
        String[] old=savedPairings();
        int assigned=Pairing.dashboardSlot(token,old);
        if(assigned==0){message("All 16 tablet slots are paired. Forget a tablet before scanning another.");return;}
        if(token.equals(old[assigned])){message("Already paired as Tablet "+assigned+".");return;}
        int mask=p.getInt(scope,Protocol.validEvent(k)?Selection.ALL:pairingMask(old));
        p.edit().remove(scope+"_label_"+assigned).putString("qr_slot_"+assigned,token)
            .putInt(scope,mask|Selection.bit(assigned)).apply();
        startDashboard(k);
        message("Paired as Tablet "+assigned+". Waiting for its battery reading.");
    }
    private String tabletName(String event,int slot){
        String[] tokens=savedPairings();
        return TabletNames.display(slot,p.getString(TabletNames.key(event,tokens[slot],slot),""));
    }
    private int discoveredSlots(String event){
        int mask=0;
        if(watch&&event.equals(code))
            for(Peer peer:peers.values())if(peer.present&&!peer.shadowed)mask|=Selection.bit(peer.slot);
        return mask;
    }
    private int visibleSlots(String event,String[] tokens){
        int seen=0;
        // Peers are only inserted on discovery and retained after loss, independently
        // of cached readings (which Save picks clears when a selection changes).
        if(watch&&event.equals(code))
            for(Peer peer:peers.values())if(!peer.shadowed)seen|=Selection.bit(peer.slot);
        return Selection.visibleSlots(pairingMask(tokens),discoveredSlots(event),seen);
    }
    private void chooseTabletToRename(){
        String event=watch?code:dashboardCode();
        String[] tokens=savedPairings();
        int eligible=visibleSlots(event,tokens);
        if(eligible==0){message("Pair a tablet before renaming it.");return;}
        int mask=watch?selection:p.getInt(selectionKey(event),eligible)&eligible;
        if(mask==0){message("Choose a tablet to monitor first.");return;}
        String[] names=new String[Integer.bitCount(mask)];
        int[] slots=new int[names.length];
        for(int i=1,j=0;i<=16;i++)if(Selection.picked(mask,i)){
            slots[j]=i;names[j++]="#"+i+"  "+tabletName(event,i);
        }
        panel().setTitle("Rename tablets").setItems(names,(d,n)->renameTablet(event,slots[n]))
            .setNegativeButton("Cancel",null).show();
    }
    private void renameTablet(String event,int tablet){
        String key=TabletNames.key(event,savedPairings()[tablet],tablet);
        LinearLayout content=new LinearLayout(this);content.setOrientation(1);
        content.setPadding(dp(24),dp(8),dp(24),0);
        EditText input=new EditText(this);style.field(input,accent);input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(48)});
        input.setHint(TabletNames.defaultName(tablet));input.setText(p.getString(key,""));
        content.addView(input);
        panel().setTitle("Rename tablet #"+tablet)
            .setMessage("This name is saved on this dashboard.")
            .setView(content).setNegativeButton("Cancel",null)
            .setNeutralButton("Use default",(d,w)->saveTabletName(key,""))
            .setPositiveButton("Save",(d,w)->saveTabletName(key,input.getText().toString().trim())).show();
    }
    private void saveTabletName(String key,String name){
        SharedPreferences.Editor edit=p.edit();
        if(name.isEmpty())edit.remove(key);else edit.putString(key,name);
        edit.apply();show();
    }
    private void managePairings(){
        String[] tokens=savedPairings();
        String current=watch?code:dashboardCode();
        String scope=selectionKey(current);
        if(pairingMask(tokens)==0){
            panel().setTitle("Manage pairings")
                .setMessage("No QR tablets paired yet. Use the QR icon to scan a tablet.")
                .setPositiveButton("Done",null).show();return;
        }
        ScrollView scroll=new ScrollView(this);
        LinearLayout list=new LinearLayout(this);list.setOrientation(1);
        list.setPadding(dp(24),dp(4),dp(16),0);scroll.addView(list);
        AlertDialog dialog=panel().setTitle("Manage pairings ("+Integer.bitCount(pairingMask(tokens))+")")
            .setView(scroll).setPositiveButton("Done",null).create();
        for(int i=1;i<=16;i++)if(tokens[i]!=null){
            final int tablet=i;
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(56));list.addView(row);
            String name=tabletName(current,tablet);
            boolean discovered=Selection.picked(discoveredSlots(current),tablet);
            LinearLayout details=style.column();
            details.addView(heading(TabletNames.withSlot(tablet,name),16));
            details.addView(style.label(discovered?"Discovered":"Paired, not seen",13,colors.subtle),style.gap(3,0));
            details.setPadding(0,dp(8),dp(4),dp(8));row.addView(details,style.flex());
            Button forget=new Button(this);
            forget.setText("Forget");style.button(forget,Color.TRANSPARENT,colors.alert,0,accent);
            forget.setContentDescription("Forget tablet "+tablet+": "+name);
            row.addView(forget,new LinearLayout.LayoutParams(-2,-2));
            forget.setOnClickListener(v->panel()
                .setTitle("Forget tablet #"+tablet+"?")
                .setMessage("Scan its QR code again to restore this pairing.")
                .setNegativeButton("Cancel",null).setPositiveButton("Forget",(d,w)->{
                    int qrMask=p.getInt("qr_selection",pairingMask(tokens));
                    p.edit().remove("qr_slot_"+tablet).remove(scope+"_label_"+tablet)
                        .remove(TabletNames.key(current,tokens[tablet],tablet))
                        .putInt("qr_selection",qrMask&~Selection.bit(tablet)).apply();
                    startDashboard(current);
                    dialog.dismiss();
                    if(pairingMask(savedPairings())!=0)managePairings();
                }).show());
        }
        dialog.show();
    }
    private void begin(){
        if(!watch||!visible||discovery!=null)return;
        final Pairing.Routes activeRoutes=routes;
        discoveryStatus="Looking for tablets on the local network";
        discovery=new NsdManager.DiscoveryListener(){
            public void onDiscoveryStarted(String type){}
            public void onDiscoveryStopped(String type){}
            public void onStartDiscoveryFailed(String type,int n){ui.post(()->{if(discovery==this){discovery=null;discoveryStatus="Discovery failed ("+n+"). Check the local network.";show();}});}
            public void onStopDiscoveryFailed(String type,int n){}
            public void onServiceFound(NsdServiceInfo i){ui.post(()->{
                if(discovery!=this)return;
                Pairing.Match match=activeRoutes.match(i.getServiceName());
                if(match==null)return;
                Peer known=peers.get(i.getServiceName());
                if(known==null&&peers.size()<64){
                    known=asking.remove(i.getServiceName());
                    if(known==null)known=new Peer(i,match);
                    peers.put(i.getServiceName(),known);
                }else if(known!=null&&(known.advertised||known.address==null)){
                    known.address=null;known.resolveAfter=0;known.legacy=false;
                }// Otherwise it has just answered at its remembered address; no need to look it up.
                if(known!=null){known.info=i;known.present=true;known.advertised=true;}
                updateRouteVisibility();
                nextResolve();
                showNextFrame();
            });}
            public void onServiceLost(NsdServiceInfo i){ui.post(()->{
                if(discovery!=this)return;Peer peer=peers.get(i.getServiceName());
                if(peer!=null){peer.present=false;peer.advertised=false;peer.address=null;peer.pendingAwake=AwakeProtocol.QUERY;peer.awakeSending=false;}
                updateRouteVisibility();
                nextResolve();
                showNextFrame();
            });}
        };
        try{nsd.discoverServices(Protocol.TYPE,NsdManager.PROTOCOL_DNS_SD,discovery);}
        catch(RuntimeException ex){discovery=null;discoveryStatus="Could not start discovery. Check the local network.";}
        askKnownAddresses();
    }
    /** Ask each tablet once where it last answered, instead of waiting for discovery to find it again. */
    private void askKnownAddresses(){
        for(KnownAddresses.Entry entry:knownAddresses.recent(System.currentTimeMillis())){
            Pairing.Match match=routes.match(entry.service);
            if(match==null||!Selection.picked(selection,match.dashboardSlot))continue;
            Peer peer=peers.get(entry.service);
            if(peer==null){
                NsdServiceInfo info=new NsdServiceInfo();
                info.setServiceName(entry.service);info.setServiceType(Protocol.TYPE);
                peer=new Peer(info,match);peer.present=false;
                asking.put(entry.service,peer);
            }
            request(peer,entry,AwakeProtocol.QUERY);
        }
    }
    private Set<String> privateRouteIdentities(){
        Set<String> identities=new HashSet<>();
        for(Peer p:peers.values())if(p.present&&p.route.privateRoute&&p.route.identity!=null)
            identities.add(p.route.identity);
        return identities;
    }

    private void updateRouteVisibility(){
        Set<String> privateIdentities=privateRouteIdentities();
        for(Peer p:peers.values()){
            boolean shadowed=p.route.shadowedBy(privateIdentities);
            if(shadowed==p.shadowed)continue;
            p.shadowed=shadowed;
            p.address=null;p.resolveAfter=0;p.data=null;p.seen=0;
            p.pendingAwake=AwakeProtocol.QUERY;p.awakeSending=false;p.runtime.reset();
        }
    }

    private void stopDiscovery(){
        epoch++;
        if(discovery!=null){NsdManager.DiscoveryListener old=discovery;discovery=null;try{nsd.stopServiceDiscovery(old);}catch(RuntimeException ignored){}}
        asking.clear();
        for(Peer peer:peers.values()){peer.busy=false;peer.asked=null;peer.present=false;peer.advertised=false;peer.shadowed=false;peer.address=null;peer.resolveAfter=0;peer.pendingAwake=AwakeProtocol.QUERY;peer.awakeSending=false;}
    }
    private void stopWatch(){watch=false;stopDiscovery();}
    void nextResolve(){
        if(resolve!=null||!visible||!watch)return;
        long now=SystemClock.elapsedRealtime();
        for(Peer peer:peers.values()){
            if(!Selection.picked(selection,peer.slot)||!peer.advertised||peer.shadowed||peer.address!=null||peer.resolveAfter>now)continue;
            final int marker=epoch;
            resolve=new NsdManager.ResolveListener(){
                public void onResolveFailed(NsdServiceInfo i,int err){complete(null);}
                public void onServiceResolved(NsdServiceInfo i){complete(i);}
                void complete(NsdServiceInfo i){ui.post(()->{
                    if(resolve!=this)return;resolve=null;
                    if(marker==epoch&&peer.present&&!peer.shadowed){
                        if(i==null||i.getHost()==null)peer.resolveAfter=SystemClock.elapsedRealtime()+10000;
                        else if(!i.getHost().equals(peer.address)||i.getPort()!=peer.port){
                            peer.address=i.getHost();peer.port=i.getPort();
                            // Already being asked there? Then wait for that answer.
                            if(peer.asked==null||!peer.asked.at(peer.address,peer.port))poll(peer);
                        }// Otherwise it answered there while this lookup was running.
                    }
                    nextResolve();
                });}
            };
            try{nsd.resolveService(peer.info,resolve);}catch(RuntimeException e){resolve=null;peer.resolveAfter=now+10000;}
            return;
        }
    }
    private void poll(Peer peer){
        if(!Selection.picked(selection,peer.slot)||peer.address==null||peer.busy||!peer.present||peer.shadowed)return;
        int command=peer.pendingAwake;
        peer.pendingAwake=AwakeProtocol.QUERY;
        request(peer,null,command);
    }
    /** Read one tablet at its resolved address, or at a remembered one when known is given. */
    private void request(Peer peer,KnownAddresses.Entry known,int command){
        int mark=epoch,port=known==null?peer.port:known.port;
        InetAddress resolved=peer.address;
        String token=routes.token(peer.slot);
        boolean legacy=known==null&&peer.legacy;
        if(known==null)peer.busy=true;else peer.asked=known;
        (known==null?io:askers).execute(()->{
            AwakeProtocol.Result packet=null;
            InetAddress target=resolved;
            try {
                if(known!=null)target=known.address();
                final InetAddress address=target;
                if(!legacy){
                    try {packet=AwakeProtocol.request(address,port,token,peer.wireSlot,command);}
                    catch(java.io.EOFException|SocketException oldPeer){
                        if(command==AwakeProtocol.QUERY)
                            packet=new AwakeProtocol.Result(Protocol.read(address,port,token),AwakeProtocol.UNSUPPORTED);
                    }
                }else if(command==AwakeProtocol.QUERY)
                    packet=new AwakeProtocol.Result(Protocol.read(address,port,token),AwakeProtocol.UNSUPPORTED);
            }catch(Exception ignored){}
            final AwakeProtocol.Result result=packet;
            final InetAddress asked=target;
            final long receivedAt=SystemClock.elapsedRealtime();
            ui.post(()->{
                if(mark!=epoch)return;
                if(known==null)peer.busy=false;
                else{
                    peer.asked=null;
                    if(!acceptKnownAddress(peer,known,asked,result))return;
                }
                if(command!=AwakeProtocol.QUERY)peer.awakeSending=false;
                if(peer.shadowed||!Selection.picked(selection,peer.slot)){
                    peer.pendingAwake=AwakeProtocol.QUERY;peer.awakeSending=false;return;
                }
                if(result!=null && peer.present && result.reading.slot==peer.wireSlot){
                    peer.data=result.reading;peer.seen=receivedAt;peer.awakeState=result.state;peer.transport=result.transport;
                    peer.legacy=result.state==AwakeProtocol.UNSUPPORTED;
                    peer.runtime.record(receivedAt,peer.data.level,peer.data.plugged);
                    long wallTime=System.currentTimeMillis();
                    knownAddresses.confirmed(peer.info.getServiceName(),asked,port,wallTime);
                    if(batteryHistory.record(selectionKey(code),peer.info.getServiceName(),peer.slot,
                        TabletNames.defaultName(peer.slot),wallTime,peer.data.level)){
                        historyDirty=true;
                        if(!historyScheduled){historyScheduled=true;ui.postDelayed(historyFlush,5000);}
                    }
                    if(command!=AwakeProtocol.QUERY){
                        if(result.state==AwakeProtocol.SCREEN_OFF)message("Turn on and unlock tablet #"+peer.slot+" before enabling Stay awake.");
                        else if(result.state==AwakeProtocol.OPT_IN)message("Pair this tablet by QR to control Stay awake.");
                        else if(result.state==AwakeProtocol.UNAVAILABLE)message("Tablet #"+peer.slot+" couldn’t hold its screen awake.");
                    }
                }
                else {
                    peer.address=null;peer.resolveAfter=SystemClock.elapsedRealtime()+7500;peer.legacy=false;
                    if(!peer.advertised)peer.present=false;
                    if(command!=AwakeProtocol.QUERY||peer.pendingAwake!=AwakeProtocol.QUERY)
                        message("Tablet #"+peer.slot+" didn’t confirm the change. Check its connection.");
                    peer.pendingAwake=AwakeProtocol.QUERY;peer.awakeSending=false;
                }
                if(visible&&watch){
                    if(peer.pendingAwake!=AwakeProtocol.QUERY)poll(peer);
                    showNextFrame();
                }
            });
        });
    }
    /** Returns whether a reply from a remembered address should be recorded as a normal reading. */
    private boolean acceptKnownAddress(Peer peer,KnownAddresses.Entry known,InetAddress address,AwakeProtocol.Result result){
        String service=peer.info.getServiceName();
        boolean waiting=asking.remove(service)==peer;
        // Discovery found it somewhere else, and that address is already being polled.
        if(peer.address!=null&&!known.at(peer.address,peer.port))return false;
        // It moved or is off. Discovery carries on as if it had never been asked, unless
        // discovery gave this same address, which makes this an ordinary failed poll.
        if(result==null||result.reading.slot!=peer.wireSlot)return peer.address!=null&&!peer.busy;
        if(waiting&&peers.size()<64)peers.put(service,peer);
        if(peers.get(service)!=peer)return false;
        peer.present=true;
        if(peer.address==null){peer.address=address;peer.port=known.port;}
        updateRouteVisibility();
        return true;
    }
    private void requestAwake(Peer peer,int copies,boolean on){
        if(!watch||copies!=1||peer.address==null||!peer.present||peer.shadowed||
            !ReadingAge.fresh(SystemClock.elapsedRealtime(),peer.seen)||peer.awakeSending)return;
        if(peer.data==null)return;
        if(peer.awakeState==AwakeProtocol.OPT_IN){message("Enable Stay awake and remote control on the tablet first.");return;}
        if(!DashboardAwakePolicy.allowRequest(peer.data.plugged,peer.awakeState,on))return;
        peer.pendingAwake=on?AwakeProtocol.ENABLE:AwakeProtocol.DISABLE;
        peer.awakeSending=true;poll(peer);show();
    }
    @Override public void onStart(){
        super.onStart();visible=true;nextLocalIpRefreshAt=0;if(tabletMode)Reporter.ensureRunning(this);
        // Queue the first tick ahead of any answer, so a quick tablet isn't polled twice.
        nextHistoryRefreshAt=0;ui.post(pollTick);ui.post(displayTick);begin();
    }
    @Override public void onStop(){
        visible=false;ui.removeCallbacks(pollTick);ui.removeCallbacks(displayTick);ui.removeCallbacks(historyFlush);
        Choreographer.getInstance().removeFrameCallback(queuedShow);showQueued=false;
        historyScheduled=false;saveHistory();stopDiscovery();
        p.edit().putString("known_addresses",knownAddresses.save(System.currentTimeMillis())).apply();
        super.onStop();
    }
    @Override public void onDestroy(){
        if(Build.VERSION.SDK_INT>=33&&historyBack!=null)getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(historyBack);
        io.shutdownNow();askers.shutdownNow();updates.shutdownNow();super.onDestroy();
    }
    @Override public void onBackPressed(){if(showingHistory)closeHistory();else super.onBackPressed();}

    private void buildHistoryPage(){
        LinearLayout page=pageContent();historyScroll.addView(page);
        historyBackButton=action("Dashboard",this::closeHistory);
        page.addView(historyBackButton,new LinearLayout.LayoutParams(-2,-2));
        page.addView(heading("Battery history",27),style.gap(16,6));
        TextView caption=style.label("Drag across a graph to inspect a reading. Dashes mark missing data.",14,colors.subtle);
        page.addView(caption,style.gap(0,14));
        LinearLayout ranges=style.row();style.rail(ranges);page.addView(ranges);
        Button[] rangeButtons=new Button[3];historyRangeButtons=rangeButtons;
        String[] labels={"1 hour","6 hours","24 hours"};
        for(int i=0;i<labels.length;i++){
            final int range=i;
            rangeButtons[i]=action(labels[i],()->{
                historyRange=range;
                updateRangeButtons(rangeButtons);
                renderHistory();
            });
            ranges.addView(rangeButtons[i],style.flex());
        }
        updateRangeButtons(rangeButtons);
        historyRows=new LinearLayout(this);historyRows.setOrientation(1);page.addView(historyRows);
    }

    private void updateRangeButtons(Button[] buttons){
        for(int i=0;i<buttons.length;i++){
            boolean active=i==historyRange;
            buttons[i].setEnabled(!active);
            buttons[i].setSelected(active);
            style.segment(buttons[i],active,accent);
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
        if(showingHistory)refreshHistoryWhenIdle();
    };

    private void refreshHistoryWhenIdle(){
        for(BatteryPlot plot:historyPlots)if(plot.isScrubbing()){
            nextHistoryRefreshAt=SystemClock.elapsedRealtime()+1_000;
            return;
        }
        renderHistory();
    }

    private void renderHistory(){
        nextHistoryRefreshAt=SystemClock.elapsedRealtime()+30_000;
        long end=System.currentTimeMillis(),start=end-RANGES[historyRange];
        String historyCode=watch?code:dashboardCode();
        String scope=selectionKey(historyCode);
        int eligible=Protocol.validEvent(historyCode)?Selection.ALL:pairingMask(savedPairings());
        int mask=watch?selection:p.getInt(scope,eligible)&eligible;
        historyRows.removeAllViews();historyPlots.clear();
        java.text.DateFormat clock=android.text.format.DateFormat.getTimeFormat(this);
        String[] tokens=savedPairings();
        Pairing.Routes historyRoutes=new Pairing.Routes(historyCode,tokens);
        Set<String> privateIdentities=privateRouteIdentities();
        for(BatteryHistory.Series series:batteryHistory.series(scope,Selection.ALL,end)){
            Pairing.Match matched=historyRoutes.match(series.device);
            if(matched!=null&&matched.privateRoute&&matched.dashboardSlot==series.slot&&matched.identity!=null)
                privateIdentities.add(matched.identity);
        }
        List<BatteryHistory.Series> all=new ArrayList<>(batteryHistory.series(scope,mask,end));
        all.removeIf(series->{
            Pairing.Match matched=historyRoutes.match(series.device);
            return matched==null||matched.dashboardSlot!=series.slot||matched.shadowedBy(privateIdentities);
        });
        int[] copies=new int[17];for(BatteryHistory.Series series:all)copies[series.slot]++;
        for(BatteryHistory.Series series:all){
            List<BatteryHistory.Point> points=series.pointsBetween(start,end);
            if(points.isEmpty())continue;
            LinearLayout card=style.column();style.card(card);
            historyRows.addView(card,style.gap(14,0));
            String override=p.getString(TabletNames.key(historyCode,tokens[series.slot],series.slot),"");
            String title=TabletNames.withSlot(series.slot,TabletNames.display(series.slot,override));
            if(copies[series.slot]>1)title+="  ·  …"+series.device.substring(Math.max(0,series.device.length()-4));
            BatteryHistory.Point last=points.get(points.size()-1);
            LinearLayout header=style.row();header.addView(heading(title,17),style.flex());
            TextView level=heading(last.percent+"%",22);level.setTextColor(colors.battery(last.percent));
            level.setContentDescription("Last recorded level: "+last.percent+" percent");
            header.addView(level);card.addView(header);
            TextView reading=style.label("Last reading at "+clock.format(new Date(last.time)),14,colors.subtle);
            card.addView(reading,style.gap(3,7));
            BatteryPlot plot=new BatteryPlot(this,points,start,end,reading,accent.foreground,colors);
            historyPlots.add(plot);
            card.addView(plot,new LinearLayout.LayoutParams(-1,dp(156)));
        }
        if(historyRows.getChildCount()==0){
            TextView empty=text(mask==0?"No tablets selected. Choose tablets on the dashboard first.":
                "No readings in this time range. Start the dashboard and leave it open to collect readings.",15);
            empty.setPadding(dp(14),dp(14),dp(14),dp(14));
            empty.setBackground(surface(colors.card,colors.border,17));historyRows.addView(empty,style.gap(14,0));
        }
    }
    private final Runnable pollTick=new Runnable(){public void run(){
        if(!visible)return;
        if(watch){nextResolve();for(Peer peer:peers.values())poll(peer);}
        ui.postDelayed(this,8000);
    }};
    private final Runnable displayTick=new Runnable(){public void run(){
        if(!visible)return;
        if(tabletMode)showReporterStatus();
        else if(showingHistory){
            // Advance the time window even in an outage, without waiting for a reading.
            if(SystemClock.elapsedRealtime()>=nextHistoryRefreshAt)refreshHistoryWhenIdle();
        }else if(watch){
            long now=SystemClock.elapsedRealtime();
            if(now>=nextStaleAt)show();
            else for(AgeLabel age:ageLabels)age.update(now);
        }
        ui.postDelayed(this,1000);
    }};
    private void checkUpdates(){
        if(updateBusy)return;
        String pending=p.getString("pending_update","");
        if(!pending.isEmpty()&&Updates.staged(this).isFile()){
            panel().setTitle("Downloaded update "+pending)
                .setMessage("Install the verified download or check GitHub for a newer version.")
                .setPositiveButton("Install",(d,w)->installUpdate(pending))
                .setNeutralButton("Check again",(d,w)->lookupUpdate()).setNegativeButton("Later",null).show();
        }else lookupUpdate();
    }
    private void lookupUpdate(){
        updateBusy=true;
        updates.execute(()->{try{
            Updates.Release latest=Updates.latest();String installed=Updates.installed(this);
            ui.post(()->{
                if(isDestroyed())return;updateBusy=false;
                if(!ReleaseRules.newer(latest.tag,installed)){
                    panel().setMessage("You're up to date ("+installed+").").setPositiveButton("OK",null).show();
                    return;
                }
                panel().setTitle("Update "+latest.tag+" available")
                    .setMessage(latest.notes.isEmpty()?"Download the new version from GitHub?":latest.notes)
                    .setPositiveButton("Download",(d,w)->downloadUpdate(latest)).setNegativeButton("Later",null).show();
            });
        }catch(Exception e){updateError(e);}});
    }
    private void downloadUpdate(Updates.Release r){
        updateBusy=true;message("Downloading update…");
        updates.execute(()->{try{
            Updates.download(this,r);
            p.edit().putString("pending_update",r.tag).apply();
            ui.post(()->{
                if(isDestroyed())return;
                updateBusy=false;
                panel().setTitle("Update verified")
                    .setMessage("Install "+r.tag+" now? Android will ask you to confirm.")
                    .setPositiveButton("Install",(d,w)->installUpdate(r.tag)).setNegativeButton("Later",null).show();
            });
        }catch(Exception e){updateError(e);}});
    }
    private void updateError(Exception e){
        ui.post(()->{
            if(isDestroyed())return;updateBusy=false;
            String detail=e instanceof java.net.UnknownHostException||e instanceof java.net.SocketTimeoutException?"Couldn't reach GitHub. You can still monitor tablets offline.":e.getMessage();
            panel().setTitle("Update unavailable").setMessage(detail==null?"Try again when online.":detail).setPositiveButton("OK",null).show();
        });
    }
    private void installUpdate(String tag){
        if(updateBusy)return;
        if(!getPackageManager().canRequestPackageInstalls()){
            panel().setTitle("Allow app updates")
                .setMessage("In Android settings, allow Tablet Manager to install unknown apps. Then return here and open Menu → Check for updates → Install.")
                .setPositiveButton("Open settings",(d,w)->{
                    try{startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}
                    catch(RuntimeException e){updateError(e);}
                }).setNegativeButton("Later",null).show();
            return;
        }
        updateBusy=true;
        updates.execute(()->{try{
            String installed=Updates.installed(this);
            if(!ReleaseRules.newer(tag,installed)){
                p.edit().remove("pending_update").apply();Updates.staged(this).delete();
                ui.post(()->{if(!isDestroyed()){updateBusy=false;lookupUpdate();}});return;
            }
            Updates.verify(this,Updates.staged(this),tag);
            ui.post(()->{
                if(isDestroyed())return;
                updateBusy=false;
                Uri apk=Uri.parse("content://"+getPackageName()+".update/"+Updates.FILE);
                Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(apk,"application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try{startActivity(intent);}catch(RuntimeException e){updateError(e);}
            });
        }catch(Exception e){updateError(e);}});
    }
    private void chooseTablets(){
        String k=watch?code:dashboardCode();
        final String active=k;
        String[] tokens=savedPairings();
        int discovered=discoveredSlots(k);
        int eligible=visibleSlots(k,tokens);
        if(eligible==0){message("No tablets discovered yet. Scan a tablet QR to pair it.");return;}
        final String store=selectionKey(k);
        int defaultMask=Protocol.validEvent(k)?Selection.ALL:pairingMask(tokens);
        final int[] draft={p.getInt(store,defaultMask)&eligible};
        int[] options=new int[Integer.bitCount(eligible)];
        for(int i=1,j=0;i<=16;i++)if(Selection.picked(eligible,i))options[j++]=i;
        String[] names=new String[options.length];boolean[] checked=new boolean[options.length];
        for(int j=0;j<options.length;j++){
            int i=options[j];
            String label=tabletName(k,i);
            String state=Selection.picked(discovered,i)?"Discovered":tokens[i]!=null?"Paired, not seen":"Not seen";
            names[j]="#"+i+"  "+label+"  •  "+state;
            checked[j]=Selection.picked(draft[0],i);
        }
        AlertDialog dialog=panel()
            .setTitle("Choose tablets to monitor")
            .setMultiChoiceItems(names,checked,(d,index,on)->{
                int bit=Selection.bit(options[index]);if(on)draft[0]|=bit;else draft[0]&=~bit;
            })
            .setNeutralButton("Clear all",null)
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Save picks",(d,w)->{
                // Unknown legacy slots keep their defaults, so a tablet joining later is still monitored.
                int picked=Selection.commitVisiblePicks(p.getInt(store,defaultMask),eligible,draft[0]);
                p.edit().putInt(store,picked).apply();
                if(active.equals(code)&&watch){
                    int changed=selection^picked;selection=picked;
                    for(Peer peer:peers.values())if(Selection.picked(changed,peer.slot)){
                        peer.data=null;peer.seen=0;peer.resolveAfter=0;peer.runtime.reset();
                    }
                    nextResolve();for(Peer peer:peers.values())poll(peer);show();
                }else startDashboard(active);
            }).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
            boolean clear=draft[0]!=0;draft[0]=clear?0:eligible;
            for(int i=0;i<options.length;i++)dialog.getListView().setItemChecked(i,!clear);
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setText(clear?"Select all":"Clear all");
        }));
        dialog.show();
        if(draft[0]==0)dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setText("Select all");
    }
    // Tablets are found and answer in bursts. Rebuild the cards at most once per displayed frame.
    private boolean showQueued;
    private final Choreographer.FrameCallback queuedShow=frame->{showQueued=false;show();};
    private void showNextFrame(){
        if(showQueued)return;
        showQueued=true;Choreographer.getInstance().postFrameCallback(queuedShow);
    }
    private void show(){
        if(!watch||showingHistory)return;
        long now=SystemClock.elapsedRealtime();
        ageLabels.clear();nextStaleAt=Long.MAX_VALUE;
        Peer[] selected=new Peer[17];int[] copies=new int[17];
        for(Peer peer:peers.values())if(peer.data!=null&&!peer.shadowed){
            int i=peer.slot;
            if(!Selection.picked(selection,i))continue;
            if(ReadingAge.fresh(now,peer.seen)){
                copies[i]++;
                nextStaleAt=Math.min(nextStaleAt,peer.seen+ReadingAge.STALE_AFTER_MS);
            }
            if(selected[i]==null||peer.seen>selected[i].seen)selected[i]=peer;
        }
        int visibleMask=visibleSlots(code,savedPairings());
        List<Integer> slots=new ArrayList<>();int online=0,low=0;
        for(int i=1;i<=16;i++){if(!Selection.picked(selection&visibleMask,i))continue;slots.add(i);if(copies[i]>0){online++;if(selected[i].data.level<=20&&!selected[i].data.plugged)low++;}}
        summary.setVisibility(slots.isEmpty()?View.GONE:View.VISIBLE);
        onlineValue.setText(String.valueOf(online));
        lowValue.setText(String.valueOf(low));lowValue.setTextColor(low>0?colors.alert:colors.ink);
        offlineValue.setText(String.valueOf(slots.size()-online));
        String info=slots.isEmpty()&&visibleMask!=0?"No tablets selected. Open the menu to choose tablets.":
            online==0?discoveryStatus:"";
        status.setVisibility(info.isEmpty()?View.GONE:View.VISIBLE);
        LinearLayout.LayoutParams statusLayout=(LinearLayout.LayoutParams)status.getLayoutParams();
        int statusTopMargin=slots.isEmpty()?0:dp(12);
        if(statusLayout.topMargin!=statusTopMargin){
            statusLayout.topMargin=statusTopMargin;
            status.setLayoutParams(statusLayout);
        }
        status.setText(info);
        // Use the same freshness rule as the summary. A cached level must not outrank a live reading.
        slots.sort(Comparator.comparingInt((Integer i)->copies[i]==0?Integer.MAX_VALUE:selected[i].data.level)
            .thenComparingInt(i->i));
        rows.removeAllViews();
        // Keep reading order stable on phones and use two columns on wider screens.
        boolean wide=getResources().getConfiguration().screenWidthDp>=680 &&
            getResources().getConfiguration().fontScale<=1.25f;
        LinearLayout pair=null;
        for(int i:slots){
            LinearLayout card=tabletCard(i,selected[i],copies[i],now);
            if(!wide){rows.addView(card,style.gap(0,10));continue;}
            if(pair==null){
                pair=style.row();pair.setGravity(Gravity.TOP);rows.addView(pair,style.gap(0,10));
                pair.addView(card,style.flex());
            }else{
                LinearLayout.LayoutParams lp=style.flex();lp.setMarginStart(dp(12));
                pair.addView(card,lp);pair=null;
            }
        }
        if(wide&&pair!=null)pair.addView(new Space(this),style.flex());
    }

    private LinearLayout tabletCard(int slot,Peer peer,int copies,long now){
        boolean fresh=peer!=null&&copies==1;
        boolean low=fresh&&peer.data.level<=20&&!peer.data.plugged;
        boolean warn=peer!=null&&(!fresh||low);
        int levelColor=fresh?colors.battery(peer.data.level):colors.subtle;
        LinearLayout card=style.column();style.card(card);
        if(warn)card.setBackground(surface(colors.card,colors.alertBorder,17));
        LinearLayout header=style.row();
        TextView title=heading(TabletNames.withSlot(slot,tabletName(code,slot)),17);
        title.setPadding(0,0,dp(12),0);header.addView(title,style.flex());
        TextView level=heading(peer==null?"—":peer.data.level+"%",24);
        level.setTextColor(levelColor);level.setFontFeatureSettings("tnum");
        header.addView(level);card.addView(header);
        if(peer==null){
            card.addView(style.label("Not seen yet",14,colors.subtle),style.gap(5,0));
            return card;
        }
        Protocol.Reading data=peer.data;
        if(fresh){
            // The bar conveys the same percentage as the text and is decorative for TalkBack.
            FrameLayout track=new FrameLayout(this);
            track.setBackground(surface(colors.rail,0,4));
            track.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            android.graphics.drawable.ClipDrawable fill=new android.graphics.drawable.ClipDrawable(
                surface(levelColor,0,4),Gravity.START,android.graphics.drawable.ClipDrawable.HORIZONTAL);
            View bar=new View(this);bar.setBackground(fill);fill.setLevel(data.level*100);
            track.addView(bar,new FrameLayout.LayoutParams(-1,-1));
            LinearLayout.LayoutParams barParams=style.gap(8,5);barParams.height=dp(5);
            card.addView(track,barParams);
        }
        String alert=copies>1?"Duplicate slot  ·  ":!fresh?"Stale  ·  ":low?"Low battery  ·  ":"";
        String prefix=alert+(data.plugged?"Plugged in":"On battery")+"  ·  ";
        TextView detail=style.label("",14,warn?colors.alert:colors.subtle);
        AgeLabel age=new AgeLabel(detail,peer.seen,prefix,"");
        ageLabels.add(age);age.update(now);card.addView(detail,style.gap(4,0));

        if(fresh&&peer.present&&peer.address!=null){
            String transport=AwakeProtocol.transportLabel(peer.transport);
            TextView network=style.label(transport+"  ·  "+peer.address.getHostAddress(),13,colors.subtle);
            if(peer.transport==AwakeProtocol.ETHERNET||peer.transport==AwakeProtocol.WIFI)
                style.glyph(network,peer.transport==AwakeProtocol.ETHERNET?FieldIcon.ETHERNET:FieldIcon.WIFI,colors.subtle,17);
            network.setGravity(Gravity.CENTER_VERTICAL);
            card.addView(network,style.gap(5,0));
        }
        String change=peer.runtime.changeLabel(now,fresh);
        String estimate=BatteryRuntime.label(peer.runtime.minutesLeft(now,fresh));
        if(!change.isEmpty())card.addView(style.label(change,13,colors.subtle),style.gap(5,0));
        if(!estimate.isEmpty())card.addView(style.label(estimate,14,colors.ink),style.gap(5,0));
        if(peer.awakeState==AwakeProtocol.UNSUPPORTED)return card;
        if(!DashboardAwakePolicy.showSwitch(data.plugged,peer.awakeState)){
            TextView info=style.label(data.plugged?"Android manages timeout on power":
                "Pair by QR to control Stay awake",13,colors.subtle);
            card.addView(info,style.gap(8,0));return card;
        }
        Switch awake=new Switch(this);style.toggle(awake,accent);
        awake.setText(peer.awakeSending?"Stay awake (waiting for tablet)":"Stay awake");
        awake.setChecked(peer.awakeState==AwakeProtocol.ON);
        awake.setEnabled(fresh&&peer.present&&peer.address!=null&&!peer.awakeSending);
        awake.setContentDescription("Tablet "+slot+": "+awake.getText());
        awake.setOnCheckedChangeListener((v,on)->requestAwake(peer,copies,on));
        card.setPadding(dp(16),dp(13),dp(16),dp(3));
        card.addView(awake,style.gap(2,0));
        return card;
    }
}
