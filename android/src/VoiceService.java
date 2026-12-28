package app.benedict.voice;

import android.app.*;
import android.content.*;
import android.media.*;
import android.os.*;
import android.speech.tts.*;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.time.*;
import java.util.zip.*;

public final class VoiceService extends Service {
    static final String STOP = "app.benedict.voice.STOP";
    static final String CHANNEL = "listening";
    static final int NOTICE = 17;
    final class Local extends Binder { VoiceService get() { return VoiceService.this; } }
    final Local binder = new Local();
    @Override public IBinder onBind(Intent intent) { return binder; }

    Assistant assistant;
    Runnable actor;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService commands = Executors.newSingleThreadExecutor();
    private final ExecutorService updating = Executors.newSingleThreadExecutor();
    private Future<?> background;
    private long nextUpdateCheck;
    private final ExecutorService recording = Executors.newSingleThreadExecutor();
    private TextToSpeech speaker;
    private PowerManager.WakeLock cpu;
    private volatile int session;
    private volatile boolean paused;
    private volatile long resumeAfter;
    private static final long FOLLOW_WINDOW=30_000;
    volatile boolean speaking;
    boolean listening, ready, busy, voiceReady, voiceChecked;
    private int turn;
    private long followUntil, alarm, timerFollowUntil;
    String question = "", reply = "What can I help with?", activeMic="", linkUrl="", linkTitle="";
    private boolean destroyed, askedToRepeat;
    private JSONArray voiceCatalog=new JSONArray();
    private final SharedPreferences.OnSharedPreferenceChangeListener voiceSettings=(prefs,key)->{
        if (MorningAlarm.scheduleKey(key)) MorningAlarm.schedule(this);
        if ("voiceName".equals(key) || "speechRate".equals(key))
            ui.post(()->{ if (!destroyed && voiceChecked) applyVoice(); });
    };

    private final BroadcastReceiver alarmUpdates=new BroadcastReceiver() {
        @Override public void onReceive(Context app,Intent intent) {
            if (intent.getBooleanExtra("briefing",false) && (listening || actor!=null)) {
                assistant.prefs.edit().putString("lastDay",LocalDate.now().toString()).apply();
                run("","morning");
            } else if (intent.getBooleanExtra("quiet",false)) {
                if (listening) waitForFollowup("Alarm silenced.");
            } else if (AlarmTone.ringing && speaking) silence();
            render();
        }
    };

    void render() { if (actor!=null) actor.run(); }
    String state() {
        if (AlarmTone.ringing) return "Alarm ringing";
        if (busy) return "Checking…";
        if (speaking) return "Speaking";
        if (!listening) return "Microphone off";
        if (!ready) return "Loading offline voice…";
        if (SystemClock.elapsedRealtime()<followUntil) return "Listening for a follow-up";
        return "Say “Hey Benedict”";
    }

    @Override public void onCreate() {
        super.onCreate();
        assistant = new Assistant(this);
        assistant.prefs.registerOnSharedPreferenceChangeListener(voiceSettings);
        IntentFilter alarmEvents=new IntentFilter(MorningAlarm.CHANGED);
        if (Build.VERSION.SDK_INT>=33) registerReceiver(alarmUpdates,alarmEvents,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(alarmUpdates,alarmEvents,getPackageName()+".INTERNAL_ALARM",null);
        if (assistant.prefs.getBoolean("wakeAlarm",false) || assistant.prefs.getLong("wakeOnce",0)>0) MorningAlarm.schedule(this);
        NotificationChannel channel = new NotificationChannel(CHANNEL,"Voice listening",NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Shows when the room microphone is active and lets you stop it.");
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        cpu = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Benedict:Voice");
        cpu.setReferenceCounted(false);
        speaker = new TextToSpeech(this, status -> ui.post(() -> {
            if (destroyed) return;
            voiceChecked = true;
            if (status==TextToSpeech.SUCCESS) {
                try {
                    speaker.setLanguage(Locale.UK);
                    applyVoice();
                    speaker.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override public void onStart(String id) {}
                        @Override public void onDone(String id) { ended(id,false); }
                        @Override public void onError(String id) { ended(id,true); }
                    });
                } catch (RuntimeException missing) { voiceReady=false; }
            }
            render();
        }));
        ui.post(tick);
    }

    List<Voice> voices() {
        List<Voice> options=new ArrayList<>();
        if (speaker==null || !voiceChecked) return options;
        Set<Voice> available=speaker.getVoices();
        if (available==null) return options;
        for (Voice voice : available) {
            if ("en".equals(voice.getLocale().getLanguage()) &&
                    (voice.getFeatures()==null || !voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)))
                options.add(voice);
        }
        options.sort(Comparator.comparing(Voice::isNetworkConnectionRequired)
                .thenComparing(Comparator.comparingInt(Voice::getQuality).reversed()).thenComparing(Voice::getName));
        return options;
    }

    void applyVoice() {
        if (speaker==null) return;
        String name=assistant.prefs.getString("voiceName","");
        List<Voice> candidates=voices();
        JSONArray catalog=new JSONArray();
        for (Voice candidate : candidates) {
            if (catalog.length()>=60) break;
            try {
                catalog.put(new JSONObject().put("name",candidate.getName())
                        .put("label",candidate.getLocale().getDisplayName(Locale.ENGLISH)+" · "+candidate.getName())
                        .put("online",candidate.isNetworkConnectionRequired()));
            } catch (JSONException ignored) {}
        }
        voiceCatalog=catalog;
        Voice chosen=null;
        for (Voice candidate : candidates) {
            if (candidate.getName().equals(name)) { chosen=candidate; break; }
            if (chosen==null && !candidate.isNetworkConnectionRequired()) chosen=candidate;
        }
        voiceReady=chosen!=null && speaker.setVoice(chosen)==TextToSpeech.SUCCESS;
        speaker.setSpeechRate(assistant.prefs.getFloat("speechRate",0.93f));
        render();
    }

    @Override public int onStartCommand(Intent intent,int flags,int id) {
        if (intent==null || STOP.equals(intent.getAction())) { stopListening(); return START_NOT_STICKY; }
        if (listening) return START_NOT_STICKY;
        try {
            PendingIntent show = PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
            PendingIntent stop = PendingIntent.getService(this,1,new Intent(this,VoiceService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
            Notification notification = new Notification.Builder(this,CHANNEL)
                    .setSmallIcon(R.drawable.wave).setContentTitle("Benedict is listening")
                    .setContentText("Voice runs on this phone. Tap Stop to release the microphone.")
                    .setContentIntent(show).setOngoing(true).setOnlyAlertOnce(true)
                    .addAction(new Notification.Action.Builder(R.drawable.wave,"Stop",stop).build()).build();
            startForeground(NOTICE,notification);
            cpu.acquire();
            int idNow = ++session;
            listening = true;
            assistant.prefs.edit().putBoolean("listeningBeforeRestart",true).apply();
            getSystemService(NotificationManager.class).cancel(RestartNotice.ID);
            ready = false;
            activeMic="";
            render();
            recording.execute(() -> listen(idNow));
        } catch (RuntimeException e) {
            stopListening();
            reply = "Allow the microphone and start listening from the open app.";
            render();
        }
        return START_NOT_STICKY;
    }

    void stopListening() {
        ++session;
        listening = ready = false;
        timerFollowUntil=0;
        assistant.prefs.edit().putBoolean("listeningBeforeRestart",false).apply();
        activeMic="";
        if (speaker!=null) speaker.setAudioAttributes(MicRoute.output(false));
        silence();
        assistant.clearFollowups();
        if (cpu.isHeld()) cpu.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        render();
    }

    private File unpack() throws IOException {
        File root = new File(getFilesDir(),"speech-015");
        File done = new File(root,"complete");
        if (done.isFile()) return root;
        byte[] buffer = new byte[32768];
        try (ZipInputStream zip = new ZipInputStream(getAssets().open("model.zip"))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry())!=null) {
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                File target = new File(root,name.substring(name.indexOf('/')+1));
                if (!target.getCanonicalPath().startsWith(root.getCanonicalPath()+File.separator)) throw new IOException();
                File parent = target.getParentFile();
                if (parent!=null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException();
                try (FileOutputStream stream = new FileOutputStream(target)) {
                    int len;
                    while ((len=zip.read(buffer))>0) stream.write(buffer,0,len);
                }
            }
        }
        if (!done.createNewFile()) throw new IOException();
        return root;
    }

    private void listen(int id) {
        Model model=null;
        Recognizer recognizer=null, interrupter=null;
        AudioRecord mic=null;
        MicRoute route=new MicRoute(getSystemService(AudioManager.class),assistant.prefs.getInt("mic",MicRoute.AUTO));
        String error="Could not load the speech model. Check free space and restart.";
        try {
            String path = unpack().getAbsolutePath();
            if (session!=id) return;
            model = new Model(path);
            recognizer = new Recognizer(model,16000f);
            try {
                interrupter=new Recognizer(model,16000f,new JSONArray(Conversation.INTERRUPT_CUES).put("[unk]").toString());
            } catch (IOException | RuntimeException unavailable) {
                // Normal speech remains available if this model has no dynamic grammar.
            }
            if (session!=id) return;
            error = "Could not open the microphone. Close other recording apps and try again.";
            int size = AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            int source = route.choice==MicRoute.BLUETOOTH ? MediaRecorder.AudioSource.VOICE_COMMUNICATION :
                    MediaRecorder.AudioSource.VOICE_RECOGNITION;
            mic = new AudioRecord(source,16000,
                    AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(16000,size*2));
            error=route.unavailable();
            if (!route.select(mic) || session!=id) throw new IOException();
            mic.startRecording();
            if (mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING) throw new IOException();
            long deadline=SystemClock.elapsedRealtime()+8000;
            int previousType=-1;
            short[] samples = new short[1600];
            int tail=0;
            ArrayDeque<short[]> lead = new ArrayDeque<>();
            int mode=-1, audibleFrames=0;
            boolean alarmDismissRequested=false;
            while (session==id) {
                int count=mic.read(samples,0,samples.length);
                if (count<=0) throw new IOException();
                AudioDeviceInfo device=mic.getRoutedDevice();
                int type=device==null ? AudioDeviceInfo.TYPE_UNKNOWN : device.getType();
                if (!MicRoute.accepts(route.choice,type)) {
                    // SCO connects asynchronously. Never decode from an unselected fallback mic.
                    if (previousType==-1 && SystemClock.elapsedRealtime()<deadline) continue;
                    throw new IOException();
                }
                if (previousType!=type) {
                    previousType=type;
                    ui.post(() -> {
                        if (id!=session) return;
                        activeMic=MicRoute.label(type);
                        if (speaker!=null) speaker.setAudioAttributes(MicRoute.output(route.choice==MicRoute.BLUETOOTH));
                        ready=true;
                        render();
                    });
                }
                long now=SystemClock.elapsedRealtime();
                int nextMode=AlarmTone.ringing ? 3 : speaking && interrupter!=null ? 1 :
                        paused || now<resumeAfter ? 0 : 2;
                if (mode!=nextMode) {
                    recognizer.reset();
                    if (interrupter!=null) interrupter.reset();
                    lead.clear();
                    tail=audibleFrames=0;
                    alarmDismissRequested=false;
                    mode=nextMode;
                }
                if (mode==0) continue;
                if (mode==3) {
                    if (alarmDismissRequested) continue;
                    boolean beep=now-count/16L<AlarmTone.muteMicUntil;
                    if (beep) Arrays.fill(samples,0,count,(short)0);
                    boolean completed=recognizer.acceptWaveForm(samples,count);
                    JSONObject words=new JSONObject(completed?recognizer.getResult():recognizer.getPartialResult());
                    if (Conversation.alarmSpeech(words.optString(completed?"text":"partial"))) {
                        alarmDismissRequested=true;
                        ui.post(()->{ if (id==session && AlarmTone.ringing) MorningAlarm.silence(this); });
                    }
                    continue;
                }
                Recognizer current=mode==1?interrupter:recognizer;
                for (int i=0; i<count; i++) if (Math.abs(samples[i])>105) {
                    tail=19;
                    audibleFrames++;
                    break;
                }
                if (tail==0) {
                    lead.add(Arrays.copyOf(samples,count));
                    if (lead.size()>3) lead.removeFirst();
                    audibleFrames=0;
                    continue;
                }
                tail--;
                while (!lead.isEmpty()) {
                    short[] previous=lead.removeFirst();
                    current.acceptWaveForm(previous,previous.length);
                }
                if (current.acceptWaveForm(samples,count)) {
                    String raw=new JSONObject(current.getResult()).optString("text");
                    if (mode==1 && Conversation.interrupt(raw)) ui.post(()->interrupt(id));
                    if (mode==2 && !raw.isEmpty()) ui.post(()->heard(id,raw));
                    if (mode==2 && raw.isEmpty() && audibleFrames>=5) ui.post(()->unheard(id));
                    audibleFrames=0;
                }
            }
        } catch (Exception | LinkageError failure) {
            String reason=error;
            ui.post(() -> { if (session==id) { stopListening(); reply=reason; render(); } });
        } finally {
            if (mic!=null) {
                try { mic.stop(); } catch (RuntimeException ignored) {}
                mic.release();
            }
            route.close();
            if (interrupter!=null) interrupter.close();
            if (recognizer!=null) recognizer.close();
            if (model!=null) model.close();
        }
    }

    private void interrupt(int id) {
        if (id==session && speaking && !AlarmTone.ringing) waitForFollowup("I am listening, Max.");
    }

    private void waitForFollowup(String text) {
        silence();
        followUntil=SystemClock.elapsedRealtime()+FOLLOW_WINDOW;
        askedToRepeat=false;
        reply=text;
        render();
        ui.postDelayed(this::render,FOLLOW_WINDOW+100);
    }

    private void unheard(int id) {
        long now=SystemClock.elapsedRealtime();
        if (id!=session || paused || AlarmTone.ringing || askedToRepeat || now<resumeAfter || now>=followUntil) return;
        askedToRepeat=true;
        silence();
        question="Listening";
        say(turn,"I could not make out the words, Max. Could you say that again?",true);
    }

    private void heard(int id,String raw) {
        long now=SystemClock.elapsedRealtime();
        if (id!=session || paused || AlarmTone.ringing || now<resumeAfter) return;
        String command=Assistant.heard(raw,now<followUntil);
        if (command!=null) ask(command);
    }

    void ask(String raw) {
        String q=raw.trim().toLowerCase(Locale.ENGLISH).replaceAll("[?!.]+$","");
        if (q.matches("stop(?: (?:the |my )?alarm)?|dismiss(?: the)? alarm") && AlarmTone.ringing) {
            MorningAlarm.silence(this);
            return;
        }
        if (q.matches("mute|stop listening|mute microphone")) {
            stopListening();
            reply="Microphone off.";
            render();
            return;
        }
        if (busy) return;
        if (handleTimer(raw)) return;
        run(raw, "");
    }

    private boolean handleTimer(String raw) {
        String q=TimerDuration.normalize(Conversation.request(raw));
        if (TimerDuration.cancel(q)) {
            boolean active=alarm>0;
            alarm=timerFollowUntil=0;
            ui.removeCallbacks(timerBell);
            announce(active ? "The timer has been cancelled." : "There is no active timer.");
            return true;
        }
        if (TimerDuration.status(q)) {
            long left=alarm-SystemClock.elapsedRealtime();
            long seconds=left>0 ? 1+(left-1)/1000 : 0;
            long rounded=seconds<=Long.MAX_VALUE/1000 ? seconds*1000 : left;
            announce(left>0 ? TimerDuration.spoken(rounded)+" remaining." : "There is no active timer.");
            return true;
        }
        String duration=TimerDuration.command(q);
        boolean awaiting=SystemClock.elapsedRealtime()<timerFollowUntil;
        timerFollowUntil=0;
        if (awaiting && q.matches("cancel|no|never mind")) {
            announce("Cancelled.");
            return true;
        }
        if (duration==null && !awaiting) return false;
        long millis=TimerDuration.millis(duration==null?q:duration);
        if (millis<1 && (duration==null || CalendarWrite.datedIntent(q))) return false;
        assistant.clearFollowups();
        if (millis<1) {
            timerFollowUntil=SystemClock.elapsedRealtime()+45000;
            silence();
            question="Timer";
            say(turn,"How long should I set the timer for?",true);
            return true;
        }
        startTimer(millis);
        return true;
    }

    private void startTimer(long millis) {
        long now=SystemClock.elapsedRealtime();
        if (millis>Long.MAX_VALUE-now) {
            announce("That timer is too long to schedule. How long do you need?");
            return;
        }
        ui.removeCallbacks(timerBell);
        alarm=now+millis;
        // Handler time uses uptime; the tick loop also checks the elapsed-time deadline after a wake.
        ui.postDelayed(timerBell,Math.min(millis,3_600_000L));
        announce("I have set your timer for "+TimerDuration.spoken(millis)+".");
    }

    private final Runnable timerBell=new Runnable() {
        @Override public void run() {
            if (destroyed || alarm==0) return;
            long left=alarm-SystemClock.elapsedRealtime();
            if (left>0) ui.postDelayed(this,Math.min(left,3_600_000L));
            else if (speaking || busy) ui.postDelayed(this,250);
            else {
                alarm=0;
                announce("Your timer is complete, Max.");
            }
        }
    };

    private void run(String raw,String routine) {
        silence();
        int id=turn;
        askedToRepeat=false;
        boolean scheduled=!routine.isEmpty();
        paused=busy=true;
        linkUrl=linkTitle="";
        question=scheduled ? ("study".equals(routine)?"Study reminder":"Scheduled briefing") : (raw.isEmpty()?"Hey Benedict":raw);
        reply="One moment…";
        render();
        commands.execute(() -> {
            String result;
            try { result=scheduled ? assistant.briefing(routine) : assistant.answer(raw); }
            catch (Exception e) { result="I couldn't check that right now. Check your connection or the saved settings."; }
            String text=result, address=assistant.linkUrl, title=assistant.linkTitle;
            long confirmed=scheduled ? 0 : assistant.confirmedModelTimer;
            ui.post(() -> {
                if (id!=turn || destroyed) return;
                if (confirmed>0) { startTimer(confirmed); return; }
                linkUrl=address;
                linkTitle=title;
                if (text.isEmpty()) { question=""; reply="What can I help with?"; silence(); return; }
                say(id,text,(!scheduled || routine.equals("morning")) && !Assistant.farewell(raw) && !Conversation.close(raw));
            });
        });
    }

    void silence() {
        ++turn;
        if (speaker!=null) speaker.stop();
        followUntil=0;
        resumeAfter=SystemClock.elapsedRealtime()+300;
        paused=speaking=busy=false;
        render();
    }

    private void announce(String text) {
        silence();
        question="Benedict";
        say(turn,text,false);
    }

    private void say(int id,String text,boolean follow) {
        busy=false;
        reply=text.length()>2000 ? text.substring(0,2000) : text;
        speaking=paused=true;
        render();
        String key=id+(follow?":f":":s");
        if (!voiceReady || speaker.speak(reply,TextToSpeech.QUEUE_FLUSH,null,key)==TextToSpeech.ERROR) {
            finish(id,follow);
        } else {
            ui.postDelayed(() -> { if (turn==id && speaking) { speaker.stop(); finish(id,false); } },100000);
        }
    }

    private void ended(String token,boolean failed) {
        ui.post(() -> {
            if (token==null || !token.startsWith(turn+":") || !speaking) return;
            if (failed) voiceReady=false;
            finish(turn,token.endsWith(":f"));
        });
    }

    private void finish(int id,boolean follow) {
        if (id!=turn) return;
        resumeAfter=SystemClock.elapsedRealtime()+ClockPeriod.replyDelayMillis(follow && assistant.waitingForClockPeriod());
        long window=assistant.study.active() ? 45_000 : FOLLOW_WINDOW;
        followUntil=follow && listening ? resumeAfter+window : 0;
        speaking=paused=false;
        render();
        if (followUntil>0) ui.postDelayed(this::render,window+600);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (destroyed) return;
            SharedPreferences p=assistant.prefs;
            LocalDateTime now=LocalDateTime.now();
            String today=now.toLocalDate().toString();
            assistant.homeSync.deviceStatus(listening && ready,voiceReady,voiceCatalog);
            if ((actor!=null || listening) && (background==null || background.isDone())) {
                long time=SystemClock.elapsedRealtime();
                boolean checkUpdates=time>=nextUpdateCheck;
                if (checkUpdates) nextUpdateCheck=time+4*60*60*1000L;
                boolean sync=p.contains("homeBridge") || p.contains("teamsRefresh");
                if (sync || checkUpdates) background=updating.submit(()->{
                    if (sync) assistant.refresh();
                    if (checkUpdates) {
                        try { AppUpdates.notifyIfNew(VoiceService.this,AppUpdates.latest()); }
                        catch (Exception offline) { ui.post(()->{ nextUpdateCheck=SystemClock.elapsedRealtime()+30*60*1000L; }); }
                    }
                    ui.post(()->{ if (!destroyed) render(); });
                });
            }
            if (!speaking && !busy && !AlarmTone.ringing) {
                if (alarm>0 && SystemClock.elapsedRealtime()>=alarm) {
                    ui.removeCallbacks(timerBell);
                    timerBell.run();
                } else if (actor!=null || listening) {
                    String reminder=voiceReady ? assistant.reminders.takeDue(Instant.now()) : "";
                    if (!reminder.isEmpty()) {
                        announce(reminder);
                        ui.postDelayed(this,10000);
                        return;
                    }
                    String routine=Routine.due(now,p.getBoolean("morning",false),p.getString("at","07:00"),
                            p.getString("weekendAt","09:00"),p.getBoolean("studyReminder",false),
                            p.getString("studyAt","17:00"),p.getBoolean("evening",false),p.getString("eveningAt","20:00"));
                    if (routine.equals("morning") && p.getBoolean("wakeAlarm",false) &&
                            MorningAlarm.allowed(VoiceService.this) && MorningAlarm.noticesAllowed(VoiceService.this))
                        routine="";
                    String last=routine.equals("morning")?"lastDay":"lastRoutine_"+routine;
                    if (!routine.isEmpty() && !today.equals(p.getString(last,""))) {
                        p.edit().putString(last,today).apply();
                        VoiceService.this.run("",routine);
                    }
                }
            }
            ui.postDelayed(this,10000);
        }
    };

    @Override public void onDestroy() {
        destroyed=true;
        ++session; ++turn;
        ui.removeCallbacksAndMessages(null);
        if (speaker!=null) { speaker.stop(); speaker.shutdown(); }
        if (cpu.isHeld()) cpu.release();
        assistant.prefs.unregisterOnSharedPreferenceChangeListener(voiceSettings);
        unregisterReceiver(alarmUpdates);
        updating.shutdownNow();
        commands.shutdownNow();
        recording.shutdownNow();
        super.onDestroy();
    }
}
