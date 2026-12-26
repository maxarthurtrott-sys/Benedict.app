package app.benedict.voice;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import org.json.JSONObject;

final class AppUpdates {
    private static final String MANIFEST="https://maxarthurtrott-sys.github.io/Benedict.app/voice-release.json";
    private static final String RELEASES="https://github.com/maxarthurtrott-sys/Benedict.app/releases/tag/home-benedict-v";
    private static final int NOTICE=23;

    static final class Release {
        final String version;
        final int code;

        Release(String version,int code) {
            this.version=version;
            this.code=code;
        }

        String page() { return RELEASES+version; }
    }

    static Release parse(JSONObject response) throws Exception {
        String version=response.getString("version");
        int code=response.getInt("code");
        if (!version.matches("[0-9]{1,3}\\.[0-9]{1,3}(\\.[0-9]{1,3})?") || code<1)
            throw new IllegalArgumentException("Invalid update information");
        return new Release(version,code);
    }

    static Release latest() throws Exception { return parse(Network.json(MANIFEST)); }

    static PackageInfo installed(Context app) {
        try { return app.getPackageManager().getPackageInfo(app.getPackageName(),0); }
        catch (PackageManager.NameNotFoundException missing) { throw new IllegalStateException(missing); }
    }

    @SuppressWarnings("deprecation")
    static boolean newer(Context app,Release release) {
        PackageInfo installed=installed(app);
        long current=Build.VERSION.SDK_INT>=28 ? installed.getLongVersionCode() : installed.versionCode;
        return release.code>current;
    }

    static void notifyIfNew(Context app,Release release) {
        if (!newer(app,release)) return;
        if (Build.VERSION.SDK_INT>=33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            return;
        SharedPreferences prefs=app.getSharedPreferences("benedict",Context.MODE_PRIVATE);
        if (prefs.getInt("lastUpdateNotice",0)>=release.code) return;
        NotificationManager manager=app.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return;
        NotificationChannel channel=new NotificationChannel("updates","App updates",NotificationManager.IMPORTANCE_DEFAULT);
        manager.createNotificationChannel(channel);
        if (manager.getNotificationChannel("updates").getImportance()==NotificationManager.IMPORTANCE_NONE) return;
        Intent link=new Intent(Intent.ACTION_VIEW,Uri.parse(release.page()));
        PendingIntent open=PendingIntent.getActivity(app,NOTICE,link,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        manager.notify(NOTICE,new Notification.Builder(app,"updates").setSmallIcon(R.drawable.wave)
                .setContentTitle("Home Benedict "+release.version+" is available")
                .setContentText("Tap to open the signed update on GitHub.")
                .setContentIntent(open).setAutoCancel(true).build());
        prefs.edit().putInt("lastUpdateNotice",release.code).apply();
    }
}
