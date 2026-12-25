package app.benedict.voice;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;

public final class RestartNotice extends BroadcastReceiver {
    static final int ID=49;

    @Override public void onReceive(Context app,Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) ||
                !app.getSharedPreferences("benedict",Context.MODE_PRIVATE).getBoolean("listeningBeforeRestart",false)) return;
        if (Build.VERSION.SDK_INT>=33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            return;
        NotificationManager notifications=app.getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel("restart","Restart reminder",NotificationManager.IMPORTANCE_DEFAULT);
        notifications.createNotificationChannel(channel);
        PendingIntent open=PendingIntent.getActivity(app,ID,new Intent(app,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        notifications.notify(ID,new Notification.Builder(app,"restart").setSmallIcon(R.drawable.wave)
                .setContentTitle("Resume Home Benedict")
                .setContentText("Open Benedict and tap Start listening after this phone restarts.")
                .setAutoCancel(true).setContentIntent(open).build());
    }
}
