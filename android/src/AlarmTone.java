package app.benedict.voice;

import android.app.*;
import android.content.*;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.*;

public final class AlarmTone extends Service {
    private static final int NOTICE=51;
    static volatile boolean ringing;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private ToneGenerator tone;
    private PowerManager.WakeLock awake;
    private boolean briefing;

    private final Runnable beep=new Runnable() {
        @Override public void run() {
            if (ringing && tone!=null) {
                tone.startTone(ToneGenerator.TONE_PROP_BEEP,350);
                ui.postDelayed(this,1400);
            }
        }
    };

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent,int flags,int id) {
        if (intent==null || MorningAlarm.DISMISS.equals(intent.getAction())) { finish(); return START_NOT_STICKY; }
        if (ringing) return START_NOT_STICKY;
        boolean test=MorningAlarm.TEST.equals(intent.getAction());
        briefing=intent.getBooleanExtra("morning",false);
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
            signal(false);
            ui.post(beep);
            ui.postDelayed(this::finish,test?5000:120000);
        } catch (RuntimeException unavailable) { finish(); }
        return START_NOT_STICKY;
    }

    private void signal(boolean readBriefing) {
        sendBroadcast(new Intent(MorningAlarm.CHANGED).setPackage(getPackageName()).putExtra("briefing",readBriefing),
                getPackageName()+".INTERNAL_ALARM");
    }

    private void finish() {
        boolean readBriefing=ringing && briefing;
        stopTone();
        signal(readBriefing);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void stopTone() {
        ringing=false;
        ui.removeCallbacksAndMessages(null);
        if (tone!=null) { tone.release(); tone=null; }
        if (awake!=null && awake.isHeld()) awake.release();
    }

    @Override public void onDestroy() { stopTone(); super.onDestroy(); }
}
