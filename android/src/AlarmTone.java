package app.benedict.voice;

import android.app.*;
import android.content.*;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.*;

public final class AlarmTone extends Service {
    private static final int NOTICE=51;
    private static final int BEEP_MILLIS=350;
    static volatile boolean ringing;
    static volatile long muteMicUntil;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private ToneGenerator tone;
    private PowerManager.WakeLock awake;
    private boolean isTest;

    private final Runnable beep=new Runnable() {
        @Override public void run() {
            if (ringing && tone!=null) {
                // Skip the beep and a short echo tail while the voice service listens between beeps.
                muteMicUntil=SystemClock.elapsedRealtime()+BEEP_MILLIS+180;
                tone.startTone(ToneGenerator.TONE_PROP_BEEP,BEEP_MILLIS);
                ui.postDelayed(this,1700);
            }
        }
    };

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent,int flags,int id) {
        if (intent==null || MorningAlarm.DISMISS.equals(intent.getAction())) {
            finish(intent!=null,intent!=null && intent.getBooleanExtra("quiet",false));
            return START_NOT_STICKY;
        }
        if (ringing) return START_NOT_STICKY;
        boolean test=MorningAlarm.TEST.equals(intent.getAction());
        isTest=test;
        NotificationManager notices=getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel("wake_alarm","Wake alarm",NotificationManager.IMPORTANCE_HIGH);
        channel.setSound(null,null);
        notices.createNotificationChannel(channel);
        PendingIntent stop=PendingIntent.getService(this,NOTICE,new Intent(this,AlarmTone.class).setAction(MorningAlarm.DISMISS),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open=PendingIntent.getActivity(this,NOTICE,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        Notification notice=new Notification.Builder(this,"wake_alarm").setSmallIcon(R.drawable.wave)
                .setContentTitle(test?"Benedict alarm test":"Benedict wake alarm")
                .setContentText("Tap Stop alarm to dismiss.").setCategory(Notification.CATEGORY_ALARM)
                .setContentIntent(open).setOngoing(true)
                .addAction(new Notification.Action.Builder(R.drawable.wave,"Stop alarm",stop).build()).build();
        startForeground(NOTICE,notice);
        try {
            tone=new ToneGenerator(AudioManager.STREAM_ALARM,90);
            awake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Benedict:Alarm");
            awake.acquire(125_000);
            ringing=true;
            signal(false,false);
            ui.post(beep);
            ui.postDelayed(()->finish(false,false),test?5000:120000);
        } catch (RuntimeException unavailable) { finish(false,false); }
        return START_NOT_STICKY;
    }

    private void signal(boolean readBriefing,boolean quiet) {
        sendBroadcast(new Intent(MorningAlarm.CHANGED).setPackage(getPackageName())
                        .putExtra("briefing",readBriefing).putExtra("quiet",quiet),
                getPackageName()+".INTERNAL_ALARM");
    }

    private void finish(boolean dismissed,boolean quiet) {
        boolean wasRinging=ringing;
        boolean readBriefing=briefAfterDismiss(wasRinging,dismissed,isTest,
                getSharedPreferences("benedict",MODE_PRIVATE).getBoolean("briefAfterAlarm",true));
        stopTone();
        signal(readBriefing,wasRinging && quiet);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    static boolean briefAfterDismiss(boolean ringing,boolean dismissed,boolean test,boolean enabled) {
        return ringing && dismissed && !test && enabled;
    }

    private void stopTone() {
        ringing=false;
        ui.removeCallbacksAndMessages(null);
        if (tone!=null) { tone.release(); tone=null; }
        if (awake!=null && awake.isHeld()) awake.release();
    }

    @Override public void onDestroy() { stopTone(); super.onDestroy(); }
}
