package app.benedict.voice;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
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
    private TextView status, reply, heard, mic, stop, tip, powerHint;
    private EditText input;
    private boolean bound, settings, plugged;
    private static final int MIC=10, CAL=11, FILE=12;

    private final BroadcastReceiver battery = new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent) {
            plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)!=0;
            power();
        }
    };
    private final ServiceConnection connection=new ServiceConnection(){
        @Override public void onServiceConnected(ComponentName name,IBinder binder) {
            service=((VoiceService.Local)binder).get();
            service.actor=MainActivity.this::render;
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
        mic=button(card,"Start listening",17,true,this::microphone);
        mic.setTextSize(16); mic.setMinHeight(dp(51));
        stop=button(card,"Stop reply",8,true,()->{ if(service!=null)service.silence(); });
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
        stop.setVisibility(service!=null && (service.speaking||service.busy)?View.VISIBLE:View.GONE);
        if (service==null) return;
        heard.setText(service.question);
        heard.setVisibility(service.question.isEmpty()?View.GONE:View.VISIBLE);
        reply.setText(service.reply);
        tip.setText(service.voiceChecked && !service.voiceReady ?
                "No offline English voice found. Install English voice data in Android text-to-speech settings." :
                active?"Wait for the reply, then ask a follow-up within 10 seconds.":"Say “Hey Benedict” after starting the microphone. Or type a question above.");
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
        section("Morning routine","Briefings run while the app is open or listening. They may be audible to anyone in the room.");
        switcher("Read the morning briefing","morning",false);
        String at=prefs.getString("at","07:00");
        button(body,"Briefing time  ·  "+at,6,true,()->new TimePickerDialog(this,(dialog,h,m)->{
            prefs.edit().putString("at",String.format(Locale.ROOT,"%02d:%02d",h,m)).apply();
            options();
        },Integer.parseInt(at.substring(0,2)),Integer.parseInt(at.substring(3)),true).show());
        switcher("Include the weekday school bus","commute",false);
        section("Calendar & school","Benedict reads events already synced to the Android calendar. Access is optional and read-only.");
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR)==PackageManager.PERMISSION_GRANTED) {
            button(body,"Calendar connected  ·  Manage access",12,true,()->startActivity(
                    new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))));
        } else button(body,"Connect this phone’s calendar",12,true,
                ()->requestPermissions(new String[]{Manifest.permission.READ_CALENDAR},CAL));
        label(body,"Import a Benedict backup to copy open tasks and school items once. This skips saved keys and account details.",13,SOFT,14);
        button(body,"Import school & tasks",8,true,()->{
            Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
            try { startActivityForResult(intent,FILE); } catch(ActivityNotFoundException e){ toast("No file picker found."); }
        });
        button(body,"Open Benedict web app",8,true,()->open("https://maxarthurtrott-sys.github.io/Benedict.app/"));
        section("Pardubice","Search your public stops by name. Queries and selected stop IDs go to Transitous. Times are local to Pardubice.");
        stopPicker("board","Departures",Network.STATION);
        stopPicker("home","Home","");
        stopPicker("schoolStop","School","");
        int walk=prefs.getInt("walk",5);
        button(body,"Walk to the stop  ·  "+walk+" min",8,true,()->{
            NumberPicker picker=new NumberPicker(this);
            picker.setMinValue(0); picker.setMaxValue(60); picker.setValue(walk);
            new AlertDialog.Builder(this).setTitle("Walking time in minutes").setView(picker)
                    .setPositiveButton("Save",(d,w)->{
                        prefs.edit().putInt("walk",picker.getValue()).apply(); options();
                    }).setNegativeButton("Cancel",null).show();
        });
        section("Raspberry Pi · optional","Unmatched questions can go to Ollama on a trusted private network. Text travels unencrypted on your LAN. Never expose port 11434 to the internet.");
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
        section("About Benedict Voice","English speech recognition runs offline using Vosk. Replies use an installed English voice. For a quiet room, turn off the microphone and the morning routine.");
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
        button(body,"Done",12,true,this::home);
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
