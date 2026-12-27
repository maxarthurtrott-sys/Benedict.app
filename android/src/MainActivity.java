package app.benedict.voice;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.speech.tts.Voice;
import java.time.*;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    private static final int PAPER=0xfffff6e8, GOLD=0xfff0d7a4, MINT=0xffa5e8ce, INK=0xff0f1d2b,
            PANE=0xff1a3143, SOFT=0xffb7c8d6, LINE=0xff354b5b;
    private SharedPreferences prefs;
    private final ExecutorService work=Executors.newSingleThreadExecutor();
    private VoiceService service;
    private LinearLayout body;
    private ScrollView scroll;
    private TextView status, reply, heard, mic, stop, tip, powerHint, source, send;
    private EditText input;
    private boolean bound, settings, plugged;
    private static final int MIC=10, CAL=11, FILE=12, WRITE=13;

    private final BroadcastReceiver battery = new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent) {
            plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)!=0;
            power();
        }
    };
    private final ServiceConnection connection=new ServiceConnection(){
        @Override public void onServiceConnected(ComponentName name,IBinder binder) {
            service=((VoiceService.Local)binder).get();
            service.actor=()->{ power(); render(); };
            render();
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            service=null; render();
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs=getSharedPreferences("benedict",MODE_PRIVATE);
        scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff14293b,0xff0d1b29}));
        setContentView(scroll);
        home();
    }
    @Override protected void onStart() {
        super.onStart();
        bound=bindService(new Intent(this,VoiceService.class),connection,BIND_AUTO_CREATE);
        IntentFilter filter=new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        if (Build.VERSION.SDK_INT>=33) registerReceiver(battery,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(battery,filter);
    }
    @Override protected void onResume() {
        super.onResume();
        if (prefs.getBoolean("wakeAlarm",false) || prefs.getLong("wakeOnce",0)>0) MorningAlarm.schedule(this);
    }

    @Override protected void onStop() {
        unregisterReceiver(battery);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (service!=null) service.actor=null;
        if (bound) unbindService(connection);
        service=null; bound=false;
        super.onStop();
    }
    @Override protected void onDestroy() { work.shutdownNow(); super.onDestroy(); }
    @Override public void onBackPressed() {
        if (settings) home(); else super.onBackPressed();
    }

    private void power() {
        boolean hold=plugged && prefs.getBoolean("screen",true);
        Window window=getWindow();
        if (hold) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams attributes=window.getAttributes();
        attributes.screenBrightness=hold && prefs.getBoolean("dim",false) && !settings ? 0.06f : -1f;
        window.setAttributes(attributes);
        if (powerHint!=null) powerHint.setText(hold?"Plugged in  ·  Screen stays on":"Normal screen timeout");
    }

    private int dp(int value) { return Math.round(value*getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color,int border,int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        if (border!=0) bg.setStroke(dp(1),border);
        return bg;
    }
    private <T extends View> T add(LinearLayout parent,T v,int top,boolean stretch) {
        boolean horizontal=parent.getOrientation()==LinearLayout.HORIZONTAL;
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(horizontal ?
                (stretch ? 0 : -2) : -1,-2,horizontal && stretch ? 1:0);
        if (!horizontal) lp.topMargin=dp(top);
        else if (parent.getChildCount()>0) lp.setMarginStart(dp(top));
        parent.addView(v,lp);
        return v;
    }
    private LinearLayout stack(LinearLayout parent,boolean across,int top) {
        LinearLayout area=new LinearLayout(this);
        area.setOrientation(across?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        area.setGravity(Gravity.CENTER_VERTICAL);
        return add(parent,area,top,true);
    }
    private TextView label(LinearLayout parent,String text,int size,int color,int top) {
        TextView t=new TextView(this);
        t.setText(text); t.setTextColor(color); t.setTextSize(size); t.setIncludeFontPadding(false);
        t.setLineSpacing(dp(2),1);
        return add(parent,t,top,true);
    }
    private TextView serif(LinearLayout parent,String text,int size,int top) {
        TextView t=label(parent,text,size,PAPER,top);
        t.setTypeface(Typeface.SERIF); return t;
    }
    private TextView button(LinearLayout parent,String title,int top,boolean fill,Runnable action) {
        Button b=new Button(this);
        b.setAllCaps(false); b.setText(title); b.setTextSize(14); b.setMinWidth(0); b.setMinHeight(dp(46));
        b.setMinimumWidth(0); b.setMinimumHeight(dp(46)); b.setElevation(0); b.setStateListAnimator(null);
        b.setBackground(shape(PANE,LINE,15)); b.setPadding(dp(13),dp(10),dp(13),dp(10));
        b.setTextColor(GOLD); b.setGravity(Gravity.CENTER); b.setOnClickListener(v -> action.run());
        return add(parent,b,top,fill);
    }
    private void accent(TextView view,boolean enabled) {
        view.setTextColor(INK);
        view.setBackground(shape(enabled?MINT:GOLD,0,17));
    }
    private EditText field(LinearLayout area,String hint,String value,int top) {
        EditText edit=new EditText(this);
        edit.setTextSize(16); edit.setTextColor(PAPER); edit.setHintTextColor(SOFT);
        edit.setHint(hint); edit.setContentDescription(hint); edit.setText(value);
        edit.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        edit.setSingleLine(true); edit.setPadding(dp(15),dp(12),dp(15),dp(12));
        edit.setBackground(shape(0xff102131,LINE,15));
        return add(area,edit,top,true);
    }
    private void switcher(String label,String key,boolean fallback) {
        Switch toggle=new Switch(this);
        toggle.setText(label); toggle.setTextColor(PAPER); toggle.setTextSize(15);
        toggle.setMinHeight(dp(50)); toggle.setSwitchPadding(dp(12));
        toggle.setChecked(prefs.getBoolean(key,fallback));
        toggle.setOnCheckedChangeListener((btn,checked)->{
            prefs.edit().putBoolean(key,checked).apply(); power();
        });
        add(body,toggle,5,true);
    }
    private void page(boolean options) {
        settings=options;
        scroll.removeAllViews();
        body=new LinearLayout(this);
        body.setPadding(dp(21),dp(18),dp(21),dp(35));
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        LinearLayout bar=stack(body,true,0);
        TextView title=label(bar,"BENEDICT",15,GOLD,0);
        title.setTypeface(Typeface.SERIF);
        title.setLetterSpacing(0.20f);
        button(bar,options?"Done":"Settings",8,false,()->{if (options) home(); else options();});
        scroll.post(()->scroll.scrollTo(0,0));
    }
    private void home() {
        page(false);
        TextClock date=new TextClock(this);
        date.setFormat12Hour("EEEE, d MMMM"); date.setFormat24Hour("EEEE, d MMMM");
        date.setTextColor(SOFT); date.setTextSize(15); date.setGravity(Gravity.CENTER);
        add(body,date,24,true);
        TextClock clock=new TextClock(this);
        clock.setFormat12Hour("HH:mm"); clock.setFormat24Hour("HH:mm");
        clock.setTextColor(PAPER); clock.setTextSize(76); clock.setIncludeFontPadding(false);
        clock.setTypeface(Typeface.SERIF); clock.setGravity(Gravity.CENTER);
        add(body,clock,0,true);
        powerHint=label(body,"",12,SOFT,2); powerHint.setGravity(Gravity.CENTER);
        LinearLayout card=stack(body,false,23);
        card.setBackground(shape(0xcc162c3e,LINE,24)); card.setPadding(dp(17),dp(17),dp(17),dp(17));
        status=label(card,"Microphone off",14,MINT,0);
        heard=label(card,"",13,SOFT,14);
        reply=serif(card,"What can I help with?",22,6);
        reply.setTextIsSelectable(true);
        source=button(card,"Open source",8,true,()->{ if (service!=null && !service.linkUrl.isEmpty()) open(service.linkUrl); });
        send=button(card,"Send link to my phone",8,true,()->ask("send link to my phone"));
        source.setVisibility(View.GONE);
        send.setVisibility(View.GONE);
        mic=button(card,"Start listening",17,true,this::microphone);
        mic.setTextSize(16); mic.setMinHeight(dp(51));
        stop=button(card,"Stop reply",8,true,()->{
            if (AlarmTone.ringing) MorningAlarm.stop(this);
            else if (service!=null) service.silence();
        });
        LinearLayout form=stack(body,true,15);
        input=field(form,"Ask Benedict…","",0);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setOnEditorActionListener((v,action,key)->{ if(action==EditorInfo.IME_ACTION_SEND){ submit(); return true; } return false; });
        button(form,"Ask",8,false,this::submit);
        LinearLayout quick=stack(body,true,11);
        button(quick,"Briefing",0,true,()->ask("Read my briefing"));
        button(quick,"Departures",7,true,()->ask("Bus departures"));
        button(quick,"Bus home",7,true,()->ask("Bus home"));
        tip=label(body,"Say “Hey Benedict”, then wait for a reply. Or type a question above.",13,SOFT,18);
        tip.setGravity(Gravity.CENTER);
        TextView attribution=label(body,"Pardubice  ·  DPMP via Transitous  ·  © OpenStreetMap",11,GOLD,16);
        attribution.setGravity(Gravity.CENTER);
        attribution.setOnClickListener(v->open("https://transitous.org/sources/"));
        power();
        render();
    }

    private void render() {
        if(settings) return;
        boolean active=service!=null && service.listening;
        status.setText(service==null?"Starting…":service.state()+
                (service.activeMic.isEmpty()?"":"\n"+service.activeMic));
        status.setTextColor(active?MINT:SOFT);
        mic.setText(active?"Stop listening":"Start listening"); mic.setEnabled(service!=null);
        accent(mic,active);
        stop.setText(AlarmTone.ringing?"Stop alarm":"Stop reply");
        stop.setVisibility(AlarmTone.ringing || service!=null && (service.speaking||service.busy)?View.VISIBLE:View.GONE);
        if (service==null) return;
        heard.setText(service.question);
        heard.setVisibility(service.question.isEmpty()?View.GONE:View.VISIBLE);
        reply.setText(service.reply);
        source.setText(service.linkTitle.isEmpty()?"Open source":service.linkTitle);
        source.setVisibility(service.linkUrl.isEmpty()?View.GONE:View.VISIBLE);
        send.setVisibility(service.linkUrl.isEmpty() || !prefs.contains("homeBridge")?View.GONE:View.VISIBLE);
        send.setEnabled(!service.busy);
        tip.setText(service.voiceChecked && !service.voiceReady ?
                "No English voice is ready. Install one in Android text-to-speech settings." :
                active?"Say “stop” or “wait” while Benedict is speaking.":"Say “Hey Benedict” after starting the microphone. Or type a question above.");
    }

    private void microphone() {
        if (service==null) return;
        if (service.listening) { service.stopListening(); return; }
        List<String> needed=new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
            needed.add(Manifest.permission.RECORD_AUDIO);
        if (Build.VERSION.SDK_INT>=31 && prefs.getInt("mic",MicRoute.AUTO)==MicRoute.BLUETOOTH
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)
            needed.add(Manifest.permission.BLUETOOTH_CONNECT);
        if (Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!needed.isEmpty()) { requestPermissions(needed.toArray(new String[0]),MIC); return; }
        if (!prefs.getBoolean("explained",false)) {
            new AlertDialog.Builder(this).setTitle("Use this phone as a speaker?")
                    .setMessage("Benedict listens for its name even with the screen locked. Audio stays on the phone and is discarded. Anyone nearby can ask questions or hear replies. Use Stop in the app or notification to turn the mic off.")
                    .setPositiveButton("Start listening",(d,w)->{
                        prefs.edit().putBoolean("explained",true).apply();
                        startForegroundService(new Intent(this,VoiceService.class));
                    }).setNegativeButton("Cancel",null).show();
        } else startForegroundService(new Intent(this,VoiceService.class));
    }

    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(code,permissions,results);
        for(int result:results) if(result!=PackageManager.PERMISSION_GRANTED) {
            toast("Permission declined. You can change this under Android app permissions."); return;
        }
        if (results.length==0) return;
        if(code==MIC) microphone();
        if(code==CAL) { toast("Calendar connected"); options(); }
        if(code==WRITE) chooseCalendar();
    }

    private void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_LONG).show(); }
    private void ask(String message) { if (service!=null) service.ask(message); }
    private void submit() {
        String text=input.getText().toString().trim();
        if (text.isEmpty() || service==null || service.busy) return;
        if (text.length()>450) { toast("Keep the question under 450 characters."); return; }
        ask(text); input.setText("");
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
    }
    private void open(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))); }
        catch (ActivityNotFoundException e) { toast("No browser found."); }
    }

    private void section(String title,String text) {
        serif(body,title,22,22);
        if (!text.isEmpty()) label(body,text,14,SOFT,8);
    }

    private void options() {
        page(true);
        section("Bedside mode","These settings only affect Benedict while it’s open. Unplug the charger to restore normal screen timeout.");
        switcher("Keep screen on while charging","screen",true);
        switcher("Dim the bedside screen","dim",false);
        powerHint=label(body,"",13,MINT,6);
        power();
        section("Speaker & microphone","Pair your speaker in Android. Choose Bluetooth hands-free if it supports calls. For a speaker that only plays audio, choose Phone microphone and leave media audio on.");
        int selected=prefs.getInt("mic",MicRoute.AUTO);
        button(body,"Input  ·  "+MicRoute.CHOICES[selected],10,true,()->new AlertDialog.Builder(this)
                .setTitle("Choose the microphone")
                .setSingleChoiceItems(MicRoute.CHOICES,selected,(d,which)->{
                    d.dismiss();
                    if(which==selected) return;
                    if(service!=null && service.listening) service.stopListening();
                    prefs.edit().putInt("mic",which).apply();
                    toast("Tap Done, then Start listening to use this microphone.");
                    options();
                }).show());
        button(body,"Bluetooth settings",8,true,()->{
            try { startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); }
            catch(ActivityNotFoundException e) { toast("Open Bluetooth in Android settings."); }
        });
        button(body,"Test speaker",8,true,()->{
            home();
            ask("What time is it?");
        });
        section("Spoken routines","Benedict reads these while the app is open or listening.");
        switcher("Read the morning briefing","morning",false);
        routineTime("Weekday morning","at","07:00");
        routineTime("Weekend morning","weekendAt","09:00");
        switcher("Include the weekday school bus","commute",false);
        switcher("Remind me about schoolwork due soon","studyReminder",false);
        routineTime("Study reminder","studyAt","17:00");
        switcher("Preview tomorrow in the evening","evening",false);
        routineTime("Evening briefing","eveningAt","20:00");
        section("Morning alarm","The recurring alarm uses the weekday and weekend morning times above. Benedict can read your briefing after you dismiss any wake alarm while the app is open or listening.");
        switcher("Ring a wake alarm at morning time","wakeAlarm",false);
        switcher("Read briefing after dismissing an alarm","briefAfterAlarm",true);
        if (!MorningAlarm.allowed(this))
            button(body,"Allow exact alarms",8,true,this::openAlarmPermission);
        if (!MorningAlarm.noticesAllowed(this))
            button(body,"Allow alarm notifications",8,true,()->startActivity(
                    new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName())));
        button(body,"Show next alarm",8,true,()->{
            MorningAlarm.schedule(this);
            String next=MorningAlarm.label(this);
            toast(next.isEmpty()?"There is no alarm scheduled.":"Next alarm "+next+".");
        });
        button(body,"Test alarm sound",8,true,()->{
            if (!MorningAlarm.noticesAllowed(this)) { toast("Please allow notifications first."); return; }
            startForegroundService(new Intent(this,AlarmTone.class).setAction(MorningAlarm.TEST));
        });
        section("Calendar & school","Read Android calendars and choose where confirmed events are saved. Add your Google account to Android and turn on Calendar sync for your main phone to see them.");
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR)!=PackageManager.PERMISSION_GRANTED)
            button(body,"Allow reading my calendar",10,true,()->requestPermissions(new String[]{Manifest.permission.READ_CALENDAR},CAL));
        long calendar=prefs.getLong("calendarId",-1);
        String selectedCalendar=CalendarWrite.writable(this).get(calendar);
        button(body,selectedCalendar==null?"Choose calendar for new events":"Save events to "+selectedCalendar,
                8,true,this::chooseCalendar);
        label(body,"Import a Benedict backup to copy open tasks and school items once. This skips saved keys and account details.",13,SOFT,14);
        button(body,"Import school & tasks",8,true,()->{
            Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
            try { startActivityForResult(intent,FILE); } catch(ActivityNotFoundException e){ toast("No file picker found."); }
        });
        button(body,"Open Benedict web app",8,true,()->open("https://maxarthurtrott-sys.github.io/Benedict.app/"));
        homeSettings();
        teamsSettings();
        webSettings();
        section("Pardubice","Search your public stops by name. Queries and selected stop IDs go to Transitous. Times are local to Pardubice.");
        stopPicker("board","Departures",Network.STATION);
        stopPicker("home","Home","");
        stopPicker("schoolStop","School","");
        stopPicker("town","Town",TransitQuestion.TOWN);
        int walk=prefs.getInt("walk",5);
        button(body,"Walk to the stop  ·  "+walk+" min",8,true,()->{
            NumberPicker picker=new NumberPicker(this);
            picker.setMinValue(0); picker.setMaxValue(60); picker.setValue(walk);
            new AlertDialog.Builder(this).setTitle("Walking time in minutes").setView(picker)
                    .setPositiveButton("Save",(d,w)->{
                        prefs.edit().putInt("walk",picker.getValue()).apply(); options();
                    }).setNegativeButton("Cancel",null).show();
        });
        section("Raspberry Pi · optional","Ollama can interpret calendar, timer and alarm requests. It sends recognized text unencrypted on your trusted home network. Enter the Pi’s private IPv4 address and the name from ollama list. Local Ollama uses no API key.");
        button(body,"Local Ollama setup guide",6,true,()->open("https://github.com/maxarthurtrott-sys/Benedict.app/blob/main/android/README.md#connect-ollama-on-a-raspberry-pi"));
        EditText host=field(body,"Private IPv4 address",prefs.getString("pi",""),13);
        EditText model=field(body,"Installed model",prefs.getString("model",""),8);
        TextView state=label(body,prefs.contains("pi")?"Connected to "+prefs.getString("model",""):"Off",13,MINT,10);
        TextView connect=button(body,"Test and connect",10,true,()->{});
        connect.setOnClickListener(v->{
            String address=host.getText().toString().trim(), name=model.getText().toString().trim();
            connect.setEnabled(false); state.setText("Checking the model…");
            work.execute(()->{
                boolean ok;
                try { ok=Network.installed(address,name); } catch(Exception problem){ ok=false; }
                boolean success=ok;
                runOnUiThread(()->{
                    if(isDestroyed() || !connect.isAttachedToWindow()) return;
                    connect.setEnabled(true);
                    if (success) {
                        prefs.edit().putString("pi",address).putString("model",name).apply();
                        state.setText("Connected to "+name);
                    } else state.setText("No change. Check the Pi address, model and network.");
                });
            });
        });
        button(body,"Disconnect Ollama",8,true,()->{
            prefs.edit().remove("pi").remove("model").apply(); options();
        });
        section("Speaking voice","“Hey Benedict” and commands are recognised on this phone. Choose an installed English voice for replies. Online voices may send reply text, including calendar or school details, to the voice provider.");
        button(body,"Choose English voice",10,true,this::chooseVoice);
        String speed=String.format(Locale.ROOT,"%.2f",prefs.getFloat("speechRate",0.93f));
        button(body,"Speech speed  ·  "+speed,8,true,this::chooseSpeed);
        button(body,"Preview speaking voice",8,true,()->{ home(); ask("What time is it?"); });
        button(body,"Android speech settings",10,true,()->{
            try { startActivity(new Intent("com.android.settings.TTS_SETTINGS")); }
            catch (ActivityNotFoundException unavailable) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        });
        button(body,"Sources & licences",8,true,()->{
            try {
                String text=Network.read(getAssets().open("NOTICE.md"),5000)+"\n\n"+Network.read(getAssets().open("Apache-2.0.txt"),30000);
                new AlertDialog.Builder(this).setTitle("Sources & licences").setMessage(text).setPositiveButton("Close",null).show();
            } catch (Exception e) { toast("See the source repository."); }
        });
        section("App updates","Installed version "+AppUpdates.installed(this).versionName+". Android asks you to approve each APK update.");
        button(body,"Check for app updates",8,true,this::checkAppUpdates);
        button(body,"Done",12,true,this::home);
    }

    private void openAlarmPermission() {
        if (Build.VERSION.SDK_INT<31) return;
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));
        } catch (ActivityNotFoundException unavailable) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));
        }
    }

    private void checkAppUpdates() {
        Toast.makeText(this,"Checking for an update…",Toast.LENGTH_SHORT).show();
        work.execute(()->{
            AppUpdates.Release found=null;
            try { found=AppUpdates.latest(); } catch(Exception unavailable) {}
            AppUpdates.Release release=found;
            runOnUiThread(()->{
                if (isDestroyed() || !settings) return;
                if (release==null) toast("Could not check for updates. Check Wi-Fi and try again.");
                else if (!AppUpdates.newer(this,release)) toast("Home Benedict is up to date.");
                else new AlertDialog.Builder(this).setTitle("Home Benedict "+release.version)
                        .setMessage("Open the download page and download the APK. Android will ask you to approve the update.")
                        .setPositiveButton("Open download page",(dialog,which)->open(release.page()))
                        .setNegativeButton("Later",null).show();
            });
        });
    }

    private void routineTime(String label,String key,String fallback) {
        LocalTime time=LocalTime.parse(prefs.getString(key,fallback));
        button(body,label+"  ·  "+time,6,true,()->new TimePickerDialog(this,(dialog,h,m)->{
            prefs.edit().putString(key,LocalTime.of(h,m).toString()).apply();
            options();
        },time.getHour(),time.getMinute(),true).show());
    }

    private void chooseCalendar() {
        List<String> permissions=new ArrayList<>();
        for (String permission : new String[]{Manifest.permission.READ_CALENDAR,Manifest.permission.WRITE_CALENDAR})
            if (checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED) permissions.add(permission);
        if (!permissions.isEmpty()) { requestPermissions(permissions.toArray(new String[0]),WRITE); return; }
        Map<Long,String> calendars=CalendarWrite.writable(this);
        if (calendars.isEmpty()) { toast("Add a writable calendar in Android and turn on calendar sync."); return; }
        List<Long> ids=new ArrayList<>(calendars.keySet());
        new AlertDialog.Builder(this).setTitle("Save new events to")
                .setItems(calendars.values().toArray(new String[0]),(dialog,index)->{
                    prefs.edit().putLong("calendarId",ids.get(index)).apply();
                    options();
                }).setNegativeButton("Cancel",null).show();
    }

    private void chooseVoice() {
        if (service==null) return;
        List<Voice> voices=service.voices();
        List<String> labels=new ArrayList<>();
        labels.add("Automatic · best available offline English voice");
        int selected=0;
        for (Voice voice : voices) {
            labels.add(voice.getLocale().getDisplayName(Locale.ENGLISH)+" · "+voice.getName()+
                    (voice.isNetworkConnectionRequired()?" · online":" · offline"));
            if (voice.getName().equals(prefs.getString("voiceName",""))) selected=labels.size()-1;
        }
        new AlertDialog.Builder(this).setTitle("Choose English voice")
                .setSingleChoiceItems(labels.toArray(new String[0]),selected,(dialog,index)->{
                    dialog.dismiss();
                    Voice target=index==0?null:voices.get(index-1);
                    Runnable apply=()->{
                        prefs.edit().putString("voiceName",target==null?"":target.getName()).apply();
                        if (service!=null) service.applyVoice();
                        home(); ask("What time is it?");
                    };
                    if (target!=null && target.isNetworkConnectionRequired()) new AlertDialog.Builder(this)
                            .setTitle("Use this online voice?")
                            .setMessage("Reply text may be sent to the installed speech engine’s provider.")
                            .setPositiveButton("Use voice",(d,w)->apply.run()).setNegativeButton("Cancel",null).show();
                    else apply.run();
                }).setNegativeButton("Cancel",null).show();
    }

    private void chooseSpeed() {
        String[] labels={"Slower","Relaxed","Standard","Faster"};
        float[] rates={0.82f,0.93f,1.0f,1.10f};
        new AlertDialog.Builder(this).setTitle("Speech speed").setItems(labels,(dialog,index)->{
            prefs.edit().putFloat("speechRate",rates[index]).apply();
            if (service!=null) service.applyVoice();
            options();
        }).show();
    }

    private void homeSettings() {
        section("Benedict phone sync","Use the same Home bridge URL and key on both devices. The main app shares school items, notes and tasks while open.");
        EditText url=field(body,"Apps Script deployment URL",prefs.getString("homeBridge",""),9);
        EditText key=secret("Home key",prefs.getString("homeKey",""));
        long last=prefs.getLong("homeLast",0);
        TextView sync=label(body,last>0?"Last checked "+new java.util.Date(last):"No snapshot downloaded yet",13,SOFT,8);
        TextView connect=button(body,"Connect and download",8,true,()->{});
        connect.setOnClickListener(v->{
            String address=url.getText().toString().trim(), credential=key.getText().toString().trim();
            boolean same=address.equals(prefs.getString("homeBridge","")) && credential.equals(prefs.getString("homeKey",""));
            if (!HomeSync.valid(address,credential)) { toast("Check the deployment URL and 64-character Home key."); return; }
            connect.setEnabled(false);
            sync.setText("Checking the Home bridge…");
            work.execute(()->{
                JSONObject snapshot=null;
                try { snapshot=HomeSync.request(address,credential,new JSONObject().put("action","pull")); }
                catch (Exception unavailable) {}
                JSONObject result=snapshot;
                runOnUiThread(()->{
                    if (isDestroyed() || !connect.isAttachedToWindow()) return;
                    connect.setEnabled(true);
                    try {
                        if (result==null) throw new IllegalStateException();
                        if (!same) {
                            HomeSync.keepUnsentItems(prefs);
                            prefs.edit().remove("homeControlsRevision").remove("homeControlsBridge").apply();
                        }
                        HomeSync.cache(prefs,result);
                        prefs.edit().putString("homeBridge",address).putString("homeKey",credential).apply();
                        sync.setText(result.optInt("protocol")>=2 ? "Connected. Control Home Benedict from your main phone."
                                : "Connected for downloads. Update the Home sync script for phone controls.");
                    } catch(Exception failure) { sync.setText("Could not connect. Check the URL, deployment access and key."); }
                });
            });
        });
        button(body,"Check connection and voice",8,true,()->{
            VoiceService voice=service;
            if (voice==null) { toast("Benedict is starting."); return; }
            sync.setText("Checking the Home bridge…");
            work.execute(()->{
                String connection;
                try {
                    if (!voice.assistant.homeSync.refresh(true)) connection="Home sync is not paired.";
                    else if (prefs.getInt("homeProtocol",1)<2) connection="Bridge connected. Update the Apps Script for main-phone controls.";
                    else connection="Bridge connected. Check the last-seen time on your main phone.";
                } catch(Exception unavailable) { connection="Bridge unreachable. Check Wi-Fi, the deployment URL and Home key."; }
                String result=connection;
                runOnUiThread(()->{
                    if (isDestroyed() || !sync.isAttachedToWindow()) return;
                    String micState=voice.listening ? (voice.ready?"Listening on "+voice.activeMic+".":"Microphone is starting.") : "Microphone idle.";
                    sync.setText(result+" "+micState+" "+(voice.voiceReady?"English speaking voice ready.":"English speaking voice unavailable."));
                });
            });
        });
        if (prefs.contains("homeBridge")) button(body,"Disconnect school and task sync",8,true,()->{
            try { HomeSync.keepUnsentItems(prefs); }
            catch (org.json.JSONException invalid) { toast("Could not save your unsent items. Try syncing before disconnecting."); return; }
            prefs.edit().remove("homeBridge").remove("homeKey").remove("homeLast")
                    .remove("syncedSchool").remove("syncedTasks").remove("homeProtocol")
                    .remove("homePendingItems").remove("homePendingSettings").remove("homeControlsRevision")
                    .remove("homeControlsBridge").apply();
            options();
        });
        button(body,"Home sync setup guide",8,true,()->open("https://github.com/maxarthurtrott-sys/Benedict.app/blob/main/android/README.md#connect-your-main-phone"));
    }

    private EditText secret(String label,String value) {
        EditText field=field(body,label,value,8);
        field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return field;
    }

    private void webSettings() {
        section("Weather, web & routes","Weather and driving estimates use the town you choose. Paste an official resort report to ask about lift status.");
        switcher("Include weather in briefings","briefWeather",true);
        switcher("Include BBC headlines on weekends","briefNews",true);
        EditText town=field(body,"Town for weather and distance",prefs.getString("briefTown","Pardubice"),8);
        EditText ski=field(body,"Official resort conditions URL",prefs.getString("skiUrl",""),8);
        EditText search=secret("Brave Search key (optional)",prefs.getString("searchKey",""));
        button(body,"Save web settings",8,true,()->{
            String report=ski.getText().toString().trim(), origin=town.getText().toString().trim();
            if (!report.isEmpty() && !OnlineBrief.officialPage(report)) { toast("Enter a public HTTPS resort conditions page."); return; }
            if (origin.isEmpty() || origin.length()>100) { toast("Enter a town name."); return; }
            prefs.edit().putString("briefTown",origin).putString("skiUrl",report)
                    .putString("searchKey",search.getText().toString().trim()).apply();
            toast("Web settings saved.");
        });
    }

    private void teamsSettings() {
        section("Microsoft Teams for school","Connect with your school account to read assignment titles, due dates and instructions. Your school may require admin approval.");
        EditText field=field(body,"Microsoft Entra application client ID",prefs.getString("teamsClient",""),8);
        button(body,"Sign in to Teams",8,true,()->startTeams(field.getText().toString().trim()));
        if (prefs.contains("teamsRefresh")) {
            long last=prefs.getLong("teamsLast",0);
            label(body,last>0?"Assignments last updated "+new java.util.Date(last):"Connected",13,MINT,8);
            button(body,"Disconnect Teams",8,true,()->{
                prefs.edit().remove("teamsClient").remove("teamsRefresh").remove("teamsItems").remove("teamsLast").apply();
                options();
            });
        }
    }

    private void startTeams(String client) {
        if (!client.matches("[0-9a-fA-F-]{36}")) { toast("Enter your public client application ID from Microsoft Entra."); return; }
        work.execute(()->{
            JSONObject response=null;
            try { response=Teams.start(client); } catch(Exception unavailable) {}
            JSONObject code=response;
            runOnUiThread(()->{
                if (isDestroyed() || !settings) return;
                if (code==null) { toast("Could not start sign-in. Check the client ID and public client settings."); return; }
                String userCode=code.optString("user_code");
                long expiry=SystemClock.elapsedRealtime()+code.optLong("expires_in",900)*1000;
                AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Connect your school account")
                        .setMessage("Open microsoft.com/devicelogin and enter "+userCode+". Leave this dialog open until Microsoft confirms.")
                        .setNeutralButton("Cancel",null).create();
                dialog.setButton(AlertDialog.BUTTON_POSITIVE,"Open Microsoft",(d,w)->{});
                dialog.show();
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->open("https://microsoft.com/devicelogin"));
                pollTeams(dialog,client,code,expiry,Math.max(5,code.optInt("interval",5)));
            });
        });
    }

    private void pollTeams(AlertDialog dialog,String client,JSONObject code,long expiry,int interval) {
        new Handler(Looper.getMainLooper()).postDelayed(()->{
            if (isDestroyed() || !dialog.isShowing()) return;
            if (SystemClock.elapsedRealtime()>expiry) { dialog.dismiss(); toast("Sign-in code expired."); return; }
            work.execute(()->{
                JSONObject response=null;
                org.json.JSONArray list=null;
                try {
                    response=Teams.poll(client,code);
                    if (response.has("access_token")) list=Teams.assignments(response.getString("access_token"),ZoneId.systemDefault());
                } catch(Exception unavailable) {}
                JSONObject token=response;
                org.json.JSONArray assignments=list;
                runOnUiThread(()->{
                    if (isDestroyed() || !dialog.isShowing()) return;
                    String error=token==null?"connection_failed":token.optString("error");
                    if (error.equals("authorization_pending") || error.equals("slow_down")) {
                        pollTeams(dialog,client,code,expiry,interval+(error.equals("slow_down")?5:0));
                    } else {
                        dialog.dismiss();
                        if (assignments!=null && token.has("refresh_token")) {
                            prefs.edit().putString("teamsClient",client).putString("teamsRefresh",token.optString("refresh_token"))
                                    .putString("teamsItems",assignments.toString()).putLong("teamsLast",System.currentTimeMillis()).apply();
                            options();
                        } else toast("Teams could not read assignments. Check school consent and the delegated assignment permission.");
                    }
                });
            });
        },interval*1000L);
    }

    private void stopPicker(String key,String label,String fallback) {
        String current=prefs.getString(key+"Name",fallback);
        TextView control=button(body,label+"  ·  "+(current.isEmpty()?"Choose stop":Network.shortName(current)),8,true,()->{});
        control.setOnClickListener(v->{
            EditText input=new EditText(this);
            input.setHint("Stop name in Pardubice");
            input.setSingleLine(true);
            new AlertDialog.Builder(this).setTitle(label+" stop").setView(input)
                    .setPositiveButton("Find",(dialog,which)->{
                        String query=input.getText().toString().trim();
                        if (query.length()<2 || query.length()>100){toast("Enter a stop name."); return;}
                        control.setEnabled(false); control.setText("Searching…");
                        work.execute(()->{
                            Map<String,String> results;
                            try { results=Network.search(query); } catch(Exception problem){ results=null; }
                            Map<String,String> choices=results;
                            runOnUiThread(()->{
                                if(isDestroyed() || !control.isAttachedToWindow()) return;
                                control.setEnabled(true);
                                control.setText(label+"  ·  "+(current.isEmpty()?"Choose stop":Network.shortName(current)));
                                if (choices==null || choices.isEmpty()) {
                                    toast(choices==null ? "Stop search unavailable." : "Check the stop spelling."); return;
                                }
                                String[] names=choices.keySet().toArray(new String[0]);
                                new AlertDialog.Builder(this).setTitle("Choose the "+label+" stop")
                                        .setItems(names,(picker,position)->{
                                            String name=names[position];
                                            prefs.edit().putString(key,choices.get(name)).putString(key+"Name",name).apply();
                                            options();
                                        }).show();
                            });
                        });
                    }).setNegativeButton("Cancel",null).show();
        });
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request!=FILE || result!=RESULT_OK || data==null || data.getData()==null) return;
        Uri uri=data.getData();
        work.execute(()->{
            try {
                String raw=Network.read(getContentResolver().openInputStream(uri),8000000);
                int added=new Assistant(getApplicationContext()).importLists(new JSONObject(raw));
                runOnUiThread(()->toast("Imported "+added+" new items."));
            } catch (Exception problem){ runOnUiThread(()->toast("Choose a valid Benedict JSON backup under 8 MB.")); }
        });
    }
}
