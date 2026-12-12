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
    private final ExecutorService io=Executors.newFixedThreadPool(8);
    private SharedPreferences p,historyPrefs;
    private BatteryHistory batteryHistory;
    private NsdManager nsd;
    private NsdManager.DiscoveryListener discovery;
    private NsdManager.ResolveListener resolve;
    private final TreeMap<String,Peer> peers=new TreeMap<>();
    private RadioButton dash,tab;
    private LinearLayout tabletPairing;
    private TextView tabletQrHint;
    private ImageView tabletQrImage;
    private String renderedQrToken;
    private TextView status;
    private static final int SURFACE=0xfff3f6fb, INK=0xff14243a, SUBTLE=0xff40556a;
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
        final NsdServiceInfo info;
        final int slot,wireSlot;
        final Pairing.Match route;
        boolean shadowed;
        int transport=AwakeProtocol.UNKNOWN;
        InetAddress address;
        int port;
        boolean busy, present=true;
        long seen,resolveAfter;
        Protocol.Reading data;
        final BatteryRuntime runtime=new BatteryRuntime();
        int awakeState=AwakeProtocol.UNSUPPORTED, pendingAwake=AwakeProtocol.QUERY;
        boolean legacy,awakeSending;
        Peer(NsdServiceInfo i,Pairing.Match m){info=i;route=m;slot=m.dashboardSlot;wireSlot=m.wireSlot;}
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(INK);return v;}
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
        accent=new AccentPalette(p.getInt("accent_rgb",AccentPalette.DEFAULT));
        LauncherIcons.apply(this,launcherPreset(accent.selected,p.getBoolean("match_launcher_accent",true)));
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
        LinearLayout toolbar=new LinearLayout(this);toolbar.setGravity(Gravity.CENTER_VERTICAL);root.addView(toolbar);
        ImageButton menu=toolbarIcon(false,"Open menu");
        toolbar.addView(menu,new LinearLayout.LayoutParams(dp(48),dp(48)));
        menu.setOnClickListener(v->showMenu(menu));
        TextView title=heading(getString(R.string.app_name),20);
        title.setPadding(dp(8),0,dp(8),0);
        toolbar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        qrShortcut=toolbarIcon(true,"Scan tablet QR");
        toolbar.addView(qrShortcut,new LinearLayout.LayoutParams(dp(48),dp(48)));
        qrShortcut.setOnClickListener(v->{
            startActivityForResult(new Intent(this,PairScanner.class),SCAN);
        });
        RadioGroup role=new RadioGroup(this);role.setOrientation(RadioGroup.HORIZONTAL);root.addView(role);
        dash=new RadioButton(this);dash.setId(View.generateViewId());dash.setText("Dashboard");role.addView(dash);
        tab=new RadioButton(this);tab.setId(View.generateViewId());tab.setText("Tablet");role.addView(tab);
        LinearLayout toolsBar=new LinearLayout(this);historyBar=toolsBar;root.addView(toolsBar);
        historyButton=button(toolsBar,"Battery history",this::openHistory);
        historyButton.setTypeface(null,Typeface.BOLD);
        status=text("",15);status.setPadding(dp(12),dp(10),dp(12),dp(10));status.setTextColor(INK);
        LinearLayout.LayoutParams statusParams=new LinearLayout.LayoutParams(-1,-2);
        statusParams.setMargins(0,dp(8),0,dp(10));root.addView(status,statusParams);
        rows=new LinearLayout(this);rows.setOrientation(1);root.addView(rows);
        tabletPairing=new LinearLayout(this);tabletPairing.setOrientation(1);
        tabletPairing.setPadding(dp(14),dp(8),dp(14),dp(12));
        tabletPairing.setBackground(surface(Color.WHITE,0xffd9e3eb,14));
        tabletPairing.addView(heading("Pair this tablet",17));
        tabletQrHint=text("",14);tabletPairing.addView(tabletQrHint);
        tabletQrImage=new ImageView(this);tabletQrImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        tabletPairing.addView(tabletQrImage,new LinearLayout.LayoutParams(-1,dp(255)));
        root.addView(tabletPairing);
        addVersionFooter();
        applyAccent();
        role.setOnCheckedChangeListener((g,id)->applyRole(id==tab.getId()));
        role.check(p.getBoolean("tablet",false)?tab.getId():dash.getId());
        if(state!=null&&dash.isChecked()&&state.getBoolean("showingHistory"))openHistory();
    }

    private void addVersionFooter(){
        String version;
        try{version=Updates.installed(this);}
        catch(Exception e){return;}
        if(version==null||version.trim().isEmpty())return;
        // Fill unused space on short pages, but keep the footer after all scrollable content.
        root.addView(new Space(this),new LinearLayout.LayoutParams(-1,0,1));
        TextView footer=text("Version "+version,12);
        footer.setTextColor(SUBTLE);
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
        icon.setImageDrawable(new ToolbarIcon(qr,qr?accent.foreground:INK));
        icon.setBackground(new RippleDrawable(ColorStateList.valueOf(accent.ripple),
            surface(qr?accent.tint:Color.TRANSPARENT,0,24),surface(Color.WHITE,0,24)));
    }

    private void applyAccent(){
        ColorStateList roleTint=new ColorStateList(
            new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},
            new int[]{accent.foreground,SUBTLE});
        dash.setButtonTintList(roleTint);tab.setButtonTintList(roleTint);
        historyButton.setTextColor(accent.foreground);
        status.setBackground(surface(accent.tint,0,12));
        styleToolbarIcon(qrShortcut,true);
        updateRangeButtons(historyRangeButtons);
    }

    private static LauncherPalette launcherPreset(int color,boolean match){
        return match?LauncherPalette.closest(color):LauncherPalette.TEAL;
    }

    private void saveAccent(int color,boolean match){
        p.edit().putInt("accent_rgb",color).putBoolean("match_launcher_accent",match).apply();
        accent=new AccentPalette(color);
        applyAccent();
        if(dash.isChecked())show();
        if(!LauncherIcons.apply(this,launcherPreset(color,match)))
            message("Accent saved. The launcher icon couldn’t be changed.");
    }

    private void applyRole(boolean tablet){
        p.edit().putBoolean("tablet",tablet).apply();
        tabletPairing.setVisibility(tablet?View.VISIBLE:View.GONE);
        for(View view:new View[]{rows,historyBar})view.setVisibility(tablet?View.GONE:View.VISIBLE);
        qrShortcut.setVisibility(tablet?View.GONE:View.VISIBLE);
        if(tablet){
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            stopWatch();prepareTablet();if(visible)Reporter.ensureRunning(this);showReporterStatus();
        }else{
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            startDashboard(dashboardCode());
        }
    }

    private void showReporterStatus(){
        status.setText(Reporter.displayStatus());
        refreshTabletQr();
    }

    private void showMenu(View anchor){
        PopupMenu menu=new PopupMenu(this,anchor,Gravity.START);
        if(tab.isChecked()){
            addAction(menu.getMenu(),"Retry reporting",()->Reporter.applySettings(this));
        }else{
            addAction(menu.getMenu(),"Choose tablets",this::chooseTablets);
            addAction(menu.getMenu(),"Manage pairings",this::managePairings);
            addAction(menu.getMenu(),"Add another dashboard",this::showDashboardSetup);
        }
        addAction(menu.getMenu(),updateBusy?"Checking or downloading…":"Check for updates",this::checkUpdates)
            .setEnabled(!updateBusy);
        addAction(menu.getMenu(),"Settings",this::showSettings);
        menu.show();
    }

    private MenuItem addAction(Menu menu,String label,Runnable action){
        return menu.add(label).setOnMenuItemClickListener(i->{action.run();return true;});
    }

    private void showSettings(){
        List<String> labels=new ArrayList<>();
        List<Runnable> actions=new ArrayList<>();
        labels.add("Accent color  "+AccentPalette.hex(accent.selected));actions.add(this::chooseAccent);
        if(tab.isChecked()){
            labels.add("Notification settings");actions.add(this::openNotificationSettings);
            if(usesLegacyEventCode()){
                labels.add("Change legacy event code");actions.add(()->editEventCode(true));
            }
        }else{
            labels.add("Rename tablets");actions.add(this::chooseTabletToRename);
            labels.add("Event code");actions.add(()->editEventCode(false));
        }
        labels.add("Reset app data");actions.add(this::confirmReset);
        new AlertDialog.Builder(this).setTitle("Settings").setNegativeButton("Close",null)
            .setItems(labels.toArray(new String[0]),(d,w)->actions.get(w).run()).show();
    }

    private void chooseAccent(){
        ScrollView scroll=new ScrollView(this);
        LinearLayout content=pageContent();
        content.setPadding(dp(24),dp(8),dp(24),dp(8));scroll.addView(content);
        TextView preview=heading("Accent preview",16);
        preview.setPadding(dp(12),dp(12),dp(12),dp(12));content.addView(preview);
        EditText hex=new EditText(this);
        hex.setHint("Hex color, e.g. #3366FF");hex.setContentDescription("Hex color");
        hex.setSingleLine(true);hex.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hex.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
        hex.setText(AccentPalette.hex(accent.selected));content.addView(hex);
        int[] shifts={16,8,0};String[] names={"Red","Green","Blue"};
        SeekBar[] sliders=new SeekBar[3];TextView[] labels=new TextView[3];
        for(int i=0;i<3;i++){
            labels[i]=text("",14);content.addView(labels[i]);
            sliders[i]=new SeekBar(this);sliders[i].setMax(255);sliders[i].setContentDescription(names[i]);
            content.addView(sliders[i],new LinearLayout.LayoutParams(-1,dp(40)));
        }
        Switch matchIcon=new Switch(this);
        matchIcon.setText("Match launcher icon");matchIcon.setMinHeight(dp(48));
        matchIcon.setChecked(p.getBoolean("match_launcher_accent",true));content.addView(matchIcon);
        LinearLayout iconRow=new LinearLayout(this);iconRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iconPreview=new ImageView(this);
        iconPreview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        iconRow.addView(iconPreview,new LinearLayout.LayoutParams(dp(44),dp(44)));
        TextView iconLabel=text("",15);
        iconLabel.setPadding(dp(10),0,0,0);iconRow.addView(iconLabel,new LinearLayout.LayoutParams(0,-2,1));
        content.addView(iconRow);
        TextView iconNote=text("Updates the app drawer icon. Some launchers may ask you to add the home-screen icon again.",13);
        iconNote.setTextColor(SUBTLE);iconNote.setPadding(0,dp(4),0,0);content.addView(iconNote);
        LauncherPalette[] shownIcon={null};
        java.util.function.IntConsumer syncIcon=color->{
            LauncherPalette preset=launcherPreset(color,matchIcon.isChecked());
            if(shownIcon[0]==preset)return;
            shownIcon[0]=preset;
            iconPreview.setImageResource(LauncherIcons.icon(preset));
            iconLabel.setText("Launcher icon: "+preset.label);
        };
        matchIcon.setOnCheckedChangeListener((v,match)->{
            Integer entered=AccentPalette.parse(hex.getText().toString());
            syncIcon.accept(entered!=null?entered:accent.selected);
        });
        boolean[] updating={false};
        java.util.function.IntConsumer syncPreview=color->{
            updating[0]=true;
            syncIcon.accept(color);
            AccentPalette sample=new AccentPalette(color);
            preview.setTextColor(sample.foreground);preview.setBackground(surface(sample.tint,0,12));
            for(int i=0;i<3;i++){
                int value=(color >>> shifts[i]) & 255;
                labels[i].setText(names[i]+"  "+value);sliders[i].setProgress(value);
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
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Accent color").setView(scroll)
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
        boolean tablet=tab.isChecked();
        String detail="This permanently erases this device’s pairings, event code, names, battery history, and app settings. The app will close. Other devices’ data will not be erased.";
        if(tablet)detail+=" Reporting stops on this tablet, and you’ll need to set it up again and re-scan its new pairing QR on any dashboards that used it.";
        else detail+=" Set up this dashboard again when you reopen the app.";
        AlertDialog dialog=new AlertDialog.Builder(this)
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
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(0xff9b3416));
        dialog.show();
    }

    private String dashboardCode(){
        String saved=p.getString("dashboard_key",p.getString("key",""));
        return Protocol.valid(saved)?saved:"";
    }

    private boolean usesLegacyEventCode(){
        return !p.getBoolean("qr_reporter",false)&&Selection.bit(p.getInt("slot",0))!=0&&
            Protocol.valid(p.getString("key",""));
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
        content.addView(text(tablet?"Enter the same 16-character code as the dashboard phone.":
            "Use this code on your tablets and any trusted dashboard phone. Leave blank to use QR pairing only.",15));
        EditText input=new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(16)});
        input.setHint("16-character event code");
        input.setText(tablet?p.getString("key",""):dashboardCode());
        content.addView(input,new LinearLayout.LayoutParams(-1,-2));
        AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle("Event code").setView(content)
            .setNegativeButton("Cancel",null).setPositiveButton("Save",null);
        if(!tablet)builder.setNeutralButton("New code",null);
        AlertDialog dialog=builder.create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String entered=input.getText().toString().trim();
            if(!Protocol.valid(entered)&&(tablet||!entered.isEmpty())){
                input.setError("Enter a 16-character event code.");return;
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
        tabletQrHint.setText(ready?"Scan this on the dashboard phone to assign the next tablet number. Keep this code private.":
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
            content.setPadding(dp(18),dp(8),dp(18),dp(8));
            content.setOrientation(1);
            scroll.addView(content);
            content.addView(text("Open Dashboard on the second phone and scan this with its QR icon. Both phones can monitor the tablets on the same Wi-Fi.",15));
            ImageView qr=new ImageView(this);
            qr.setScaleType(ImageView.ScaleType.FIT_CENTER);
            qr.setImageDrawable(qrDrawable(setup.encode(),576));
            qr.setContentDescription("Private dashboard setup QR code");
            content.addView(qr,new LinearLayout.LayoutParams(-1,dp(280)));
            content.addView(text("Only show this to someone you trust. It copies your pairings and any event code, including access to Stay awake controls where allowed.",14));
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Add another dashboard")
                .setView(scroll).setPositiveButton("Done",null).create();
            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            dialog.show();
        }catch(IllegalArgumentException|com.google.zxing.WriterException e){
            message("Could not create a dashboard code. Check your pairings and try again.");
        }
    }
    private void confirmDashboardSetup(DashboardSetup setup){
        boolean existing=Protocol.valid(dashboardCode())||pairingMask(savedPairings())!=0;
        String pairings=setup.pairedCount+" QR "+(setup.pairedCount==1?"pairing":"pairings");
        String summary="Copy "+pairings+(setup.event.isEmpty()?"":" and the event code")+" to this phone?";
        if(existing)summary+=" This replaces the current pairings and event code on this phone only.";
        summary+=" The other phone and the tablets won’t change.";
        new AlertDialog.Builder(this).setTitle("Copy dashboard setup?")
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
    private String selectionKey(String key){return Protocol.valid(key)?Selection.storageKey(key):"qr_selection";}
    private void startDashboard(String k){
        String[] tokens=savedPairings();
        stopService(new Intent(this,Reporter.class));
        stopWatch();peers.clear();code=k;routes=new Pairing.Routes(k,tokens);
        p.edit().putBoolean("tablet",false).putString("dashboard_key",k).apply();
        int eligible=Protocol.valid(k)?Selection.ALL:pairingMask(tokens);
        selection=p.getInt(selectionKey(k),eligible)&eligible;
        if(eligible==0){
            rows.removeAllViews();status.setText("Scan a tablet QR, or enter an event code in Settings.");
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
        if(request!=SCAN||data==null||!dash.isChecked())return;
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
        int mask=p.getInt(scope,Protocol.valid(k)?Selection.ALL:pairingMask(old));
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
        new AlertDialog.Builder(this).setTitle("Rename tablets").setItems(names,(d,n)->renameTablet(event,slots[n]))
            .setNegativeButton("Cancel",null).show();
    }
    private void renameTablet(String event,int tablet){
        String key=TabletNames.key(event,savedPairings()[tablet],tablet);
        LinearLayout content=new LinearLayout(this);content.setOrientation(1);
        content.setPadding(dp(24),dp(8),dp(24),0);
        EditText input=new EditText(this);input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(48)});
        input.setHint(TabletNames.defaultName(tablet));input.setText(p.getString(key,""));
        content.addView(input);
        new AlertDialog.Builder(this).setTitle("Rename tablet #"+tablet)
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
            new AlertDialog.Builder(this).setTitle("Manage pairings")
                .setMessage("No QR tablets paired yet. Use the QR icon to scan a tablet.")
                .setPositiveButton("Done",null).show();return;
        }
        ScrollView scroll=new ScrollView(this);
        LinearLayout list=new LinearLayout(this);list.setOrientation(1);
        list.setPadding(dp(24),dp(4),dp(16),0);scroll.addView(list);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Manage pairings ("+Integer.bitCount(pairingMask(tokens))+")")
            .setView(scroll).setPositiveButton("Done",null).create();
        for(int i=1;i<=16;i++)if(tokens[i]!=null){
            final int tablet=i;
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(56));list.addView(row);
            String name=tabletName(current,tablet);
            boolean discovered=Selection.picked(discoveredSlots(current),tablet);
            TextView nameView=text("#"+tablet+"  "+name+(discovered?"  •  Discovered":"  •  Paired, not seen"),16);
            row.addView(nameView,new LinearLayout.LayoutParams(0,-2,1));
            Button forget=new Button(this);
            forget.setText("Forget");forget.setAllCaps(false);
            forget.setContentDescription("Forget tablet "+tablet+": "+name);
            row.addView(forget,new LinearLayout.LayoutParams(-2,-2));
            forget.setOnClickListener(v->new AlertDialog.Builder(this)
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
        discoveryStatus="Looking for tablets on this Wi‑Fi";
        discovery=new NsdManager.DiscoveryListener(){
            public void onDiscoveryStarted(String type){}
            public void onDiscoveryStopped(String type){}
            public void onStartDiscoveryFailed(String type,int n){ui.post(()->{if(discovery==this){discovery=null;discoveryStatus="Discovery failed ("+n+"). Check Wi‑Fi.";show();}});}
            public void onStopDiscoveryFailed(String type,int n){}
            public void onServiceFound(NsdServiceInfo i){ui.post(()->{
                if(discovery!=this)return;
                Pairing.Match match=activeRoutes.match(i.getServiceName());
                if(match==null)return;
                Peer known=peers.get(i.getServiceName());
                if(known==null&&peers.size()<64)peers.put(i.getServiceName(),new Peer(i,match));
                else if(known!=null){known.present=true;known.address=null;known.resolveAfter=0;known.legacy=false;}
                updateRouteVisibility();
                nextResolve();
                show();
            });}
            public void onServiceLost(NsdServiceInfo i){ui.post(()->{
                if(discovery!=this)return;Peer peer=peers.get(i.getServiceName());
                if(peer!=null){peer.present=false;peer.address=null;peer.pendingAwake=AwakeProtocol.QUERY;peer.awakeSending=false;}
                updateRouteVisibility();
                nextResolve();
                show();
            });}
        };
        try{nsd.discoverServices(Protocol.TYPE,NsdManager.PROTOCOL_DNS_SD,discovery);}
        catch(RuntimeException ex){discovery=null;discoveryStatus="Could not start discovery. Check Wi‑Fi.";}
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
        for(Peer peer:peers.values()){peer.busy=false;peer.present=false;peer.shadowed=false;peer.address=null;peer.resolveAfter=0;peer.pendingAwake=AwakeProtocol.QUERY;peer.awakeSending=false;}
    }
    private void stopWatch(){watch=false;stopDiscovery();}
    void nextResolve(){
        if(resolve!=null||!visible||!watch)return;
        long now=SystemClock.elapsedRealtime();
        for(Peer peer:peers.values()){
            if(!Selection.picked(selection,peer.slot)||!peer.present||peer.shadowed||peer.address!=null||peer.resolveAfter>now)continue;
            final int marker=epoch;
            resolve=new NsdManager.ResolveListener(){
                public void onResolveFailed(NsdServiceInfo i,int err){complete(null);}
                public void onServiceResolved(NsdServiceInfo i){complete(i);}
                void complete(NsdServiceInfo i){ui.post(()->{
                    if(resolve!=this)return;resolve=null;
                    if(marker==epoch&&peer.present&&!peer.shadowed){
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
        if(!Selection.picked(selection,peer.slot)||peer.address==null||peer.busy||!peer.present||peer.shadowed)return;
        int mark=epoch,port=peer.port,command=peer.pendingAwake;
        InetAddress address=peer.address;
        String token=routes.token(peer.slot);
        boolean legacy=peer.legacy;
        peer.pendingAwake=AwakeProtocol.QUERY;peer.busy=true;
        io.execute(()->{
            AwakeProtocol.Result packet=null;
            try {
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
            final long receivedAt=SystemClock.elapsedRealtime();
            ui.post(()->{
                if(mark!=epoch)return;
                peer.busy=false;
                if(command!=AwakeProtocol.QUERY)peer.awakeSending=false;
                if(peer.shadowed||!Selection.picked(selection,peer.slot)){
                    peer.pendingAwake=AwakeProtocol.QUERY;peer.awakeSending=false;return;
                }
                if(result!=null && peer.present && result.reading.slot==peer.wireSlot){
                    peer.data=result.reading;peer.seen=receivedAt;peer.awakeState=result.state;peer.transport=result.transport;
                    peer.legacy=result.state==AwakeProtocol.UNSUPPORTED;
                    peer.runtime.record(receivedAt,peer.data.level,peer.data.plugged);
                    long wallTime=System.currentTimeMillis();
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
        if(!watch||copies!=1||peer.address==null||!peer.present||peer.shadowed||
            !ReadingAge.fresh(SystemClock.elapsedRealtime(),peer.seen)||peer.awakeSending)return;
        if(peer.data==null)return;
        if(peer.awakeState==AwakeProtocol.OPT_IN){message("Enable Stay awake and remote control on the tablet first.");return;}
        if(!DashboardAwakePolicy.allowRequest(peer.data.plugged,peer.awakeState,on))return;
        peer.pendingAwake=on?AwakeProtocol.ENABLE:AwakeProtocol.DISABLE;
        peer.awakeSending=true;poll(peer);show();
    }
    @Override public void onStart(){
        super.onStart();visible=true;if(tab.isChecked())Reporter.ensureRunning(this);begin();nextHistoryRefreshAt=0;ui.post(pollTick);ui.post(displayTick);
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
        Button[] rangeButtons=new Button[3];historyRangeButtons=rangeButtons;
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
            buttons[i].setTextColor(active?accent.foreground:INK);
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
        int eligible=Protocol.valid(historyCode)?Selection.ALL:pairingMask(savedPairings());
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
            LinearLayout card=new LinearLayout(this);card.setOrientation(1);
            card.setPadding(dp(14),dp(12),dp(14),dp(10));
            card.setBackground(surface(Color.WHITE,0xffd9e3eb,14));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
            lp.topMargin=dp(10);historyRows.addView(card,lp);
            String override=p.getString(TabletNames.key(historyCode,tokens[series.slot],series.slot),"");
            String title=TabletNames.withSlot(series.slot,TabletNames.display(series.slot,override));
            if(copies[series.slot]>1)title+="  ·  …"+series.device.substring(Math.max(0,series.device.length()-4));
            card.addView(heading(title,17));
            BatteryHistory.Point last=points.get(points.size()-1);
            TextView reading=text(last.percent+"% last recorded at "+clock.format(new Date(last.time)),14);
            reading.setTextColor(SUBTLE);card.addView(reading);
            BatteryPlot plot=new BatteryPlot(this,points,start,end,reading,accent.foreground);
            historyPlots.add(plot);
            card.addView(plot,new LinearLayout.LayoutParams(-1,dp(148)));
        }
        if(historyRows.getChildCount()==0){
            TextView empty=text(mask==0?"No tablets selected. Choose tablets on the dashboard first.":
                "No readings in this time range. Start the dashboard and leave it open to collect readings.",15);
            empty.setPadding(dp(14),dp(14),dp(14),dp(14));
            empty.setBackground(surface(Color.WHITE,0xffd9e3eb,14));historyRows.addView(empty);
        }else{
            TextView footer=text("Drag across a graph to see recorded readings. Dashed lines mark gaps.",13);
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
        if(tab.isChecked())showReporterStatus();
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
            new AlertDialog.Builder(this).setTitle("Downloaded update "+pending)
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
        updateBusy=true;message("Downloading update…");
        updates.execute(()->{try{
            Updates.download(this,r);
            p.edit().putString("pending_update",r.tag).apply();
            ui.post(()->{
                if(isDestroyed())return;
                updateBusy=false;
                new AlertDialog.Builder(this).setTitle("Update verified")
                    .setMessage("Install "+r.tag+" now? Android will ask you to confirm.")
                    .setPositiveButton("Install",(d,w)->installUpdate(r.tag)).setNegativeButton("Later",null).show();
            });
        }catch(Exception e){updateError(e);}});
    }
    private void updateError(Exception e){
        ui.post(()->{
            if(isDestroyed())return;updateBusy=false;
            String detail=e instanceof java.net.UnknownHostException||e instanceof java.net.SocketTimeoutException?"Couldn't reach GitHub. You can still monitor tablets offline.":e.getMessage();
            new AlertDialog.Builder(this).setTitle("Update unavailable").setMessage(detail==null?"Try again when online.":detail).setPositiveButton("OK",null).show();
        });
    }
    private void installUpdate(String tag){
        if(updateBusy)return;
        if(!getPackageManager().canRequestPackageInstalls()){
            new AlertDialog.Builder(this).setTitle("Allow app updates")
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
        int defaultMask=Protocol.valid(k)?Selection.ALL:pairingMask(tokens);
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
        AlertDialog dialog=new AlertDialog.Builder(this)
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
        status.setText(slots.isEmpty()?(visibleMask==0?discoveryStatus:"No tablets selected"):
            online+" / "+slots.size()+" selected reachable • "+low+" low"+(online==0?"\n"+discoveryStatus:""));
        slots.sort(Comparator.comparingInt((Integer i)->copies[i]>1?0:selected[i]==null?4:copies[i]==0?1:selected[i].data.level<=20&&!selected[i].data.plugged?2:3).thenComparingInt(i->i));
        rows.removeAllViews();
        for(int i:slots){
            Peer peer=selected[i];
            String title=TabletNames.withSlot(i,tabletName(code,i));
            LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(dp(14),dp(6),dp(14),0);
            TextView name=heading(title,17);
            header.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            TextView level=text(peer==null?"—":peer.data.level+"%",24);
            level.setTypeface(null,Typeface.BOLD);
            level.setTextColor(peer!=null&&copies[i]==1?BatteryLevelColor.forPercent(peer.data.level):SUBTLE);
            level.setPadding(dp(8),0,0,0);header.addView(level);
            TextView detail=text("Not seen",14);detail.setTextColor(SUBTLE);
            detail.setPadding(dp(14),0,dp(14),dp(8));
            if(peer!=null){
                Protocol.Reading d=peer.data;
                String prefix=(copies[i]>1?"DUPLICATE SLOT • ":copies[i]==0?"STALE • ":"")+(d.plugged?"Plugged in":"On battery")+" • ";
                String change=peer.runtime.changeLabel(now,copies[i]==1);
                String suffix=change.isEmpty()?"":"\n"+change;
                String estimate=BatteryRuntime.label(peer.runtime.minutesLeft(now,copies[i]==1));
                if(!estimate.isEmpty())suffix+="\n"+estimate;
                if(copies[i]==1&&peer.present&&peer.address!=null)
                    suffix+="\n"+AwakeProtocol.transportLabel(peer.transport)+" • IP: "+peer.address.getHostAddress();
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
                        "Stay awake: pair by QR for control",14);
                    awakeInfo.setPadding(dp(12),0,dp(12),dp(8));
                    card.addView(awakeInfo);
                    continue;
                }
                Switch awake=new Switch(this);
                awake.setThumbTintList(new ColorStateList(
                    new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{android.R.attr.state_checked},new int[]{}},
                    new int[]{0xffa9b5c0,accent.foreground,Color.WHITE}));
                awake.setTrackTintList(new ColorStateList(
                    new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{android.R.attr.state_checked},new int[]{}},
                    new int[]{0xffbdc8d1,(accent.foreground & 0xffffff)|0x99000000,0xff75869a}));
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
