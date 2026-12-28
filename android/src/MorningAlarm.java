package app.benedict.voice;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import org.json.JSONObject;
import java.time.*;
import java.util.regex.*;

public final class MorningAlarm extends BroadcastReceiver {
    static final String FIRE="app.benedict.voice.WAKE_ALARM";
    static final String CHANGED="app.benedict.voice.ALARM_CHANGED";
    static final String TEST="app.benedict.voice.TEST_ALARM";
    static final String DISMISS="app.benedict.voice.DISMISS_ALARM";
    private static final int REQUEST=71;
    private static final Pattern ALARM=Pattern.compile("^(?:(?:set|move|change) (?:(?:my|an?|the) )?(?:(morning|weekday|weekend) )?alarm (?:to|for|at) |wake me(?: up)? (?:at )?)(.+)$");
    private static final java.time.format.DateTimeFormatter SPOKEN=java.time.format.DateTimeFormatter.ofPattern("EEEE 'at' h:mm a",java.util.Locale.UK);
    private static final Pattern DAY=Pattern.compile("^(.+?) (today|tomorrow)$");
    private static final Pattern DAY_FIRST=Pattern.compile("^(today|tomorrow) (?:at )?(.+)$");
    private static final java.time.format.DateTimeFormatter DATE_AND_TIME=
            java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM 'at' h:mm a",java.util.Locale.UK);

    static final class Next {
        final long at;
        final boolean morning;
        Next(long at,boolean morning) { this.at=at; this.morning=morning; }
    }

    static Next next(ZonedDateTime now,boolean recurring,LocalTime weekday,LocalTime weekend,long once) {
        long current=now.toInstant().toEpochMilli();
        long nextMorning=0;
        if (recurring) {
            for (int day=0;day<=7;day++) {
                LocalDate date=now.toLocalDate().plusDays(day);
                LocalTime time=Routine.weekend(date)?weekend:weekday;
                long at=date.atTime(time).atZone(now.getZone()).toInstant().toEpochMilli();
                if (at>current) { nextMorning=at; break; }
            }
        }
        if (once>current && (nextMorning==0 || once<nextMorning)) return new Next(once,false);
        return new Next(nextMorning,nextMorning>0);
    }

    static ZonedDateTime once(ZonedDateTime now,LocalTime time,String day) {
        LocalDate date=now.toLocalDate().plusDays("tomorrow".equals(day)?1:0);
        ZonedDateTime at=date.atTime(time).atZone(now.getZone());
        if (!at.isAfter(now) && day.isEmpty()) at=date.plusDays(1).atTime(time).atZone(now.getZone());
        if (!at.isAfter(now)) throw new DateTimeException("That time has already passed.");
        return at;
    }

    static boolean allowed(Context app) {
        return Build.VERSION.SDK_INT<31 || app.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    static boolean noticesAllowed(Context app) {
        return (Build.VERSION.SDK_INT<33 || app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED) &&
                app.getSystemService(NotificationManager.class).areNotificationsEnabled();
    }

    private static SharedPreferences prefs(Context app) {
        return app.getSharedPreferences("benedict",Context.MODE_PRIVATE);
    }

    static synchronized boolean schedule(Context app) {
        SharedPreferences p=prefs(app);
        AlarmManager alarms=app.getSystemService(AlarmManager.class);
        Intent delivery=new Intent(app,MorningAlarm.class).setAction(FIRE);
        if (!allowed(app) || !noticesAllowed(app)) {
            p.edit().remove("wakeScheduledAt").apply();
            return false;
        }
        Next next=next(ZonedDateTime.now(),p.getBoolean("wakeAlarm",false),LocalTime.parse(p.getString("at","07:00")),
                LocalTime.parse(p.getString("weekendAt","09:00")),p.getLong("wakeOnce",0));
        PendingIntent fire=PendingIntent.getBroadcast(app,REQUEST,delivery.putExtra("at",next.at).putExtra("morning",next.morning),
                PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        if (next.at==0) {
            alarms.cancel(fire);
            p.edit().remove("wakeScheduledAt").apply();
            return true;
        }
        PendingIntent open=PendingIntent.getActivity(app,REQUEST,new Intent(app,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        try {
            alarms.setAlarmClock(new AlarmManager.AlarmClockInfo(next.at,open),fire);
            p.edit().putLong("wakeScheduledAt",next.at).apply();
            return true;
        } catch (SecurityException unavailable) {
            p.edit().remove("wakeScheduledAt").apply();
            return false;
        }
    }

    static void stop(Context app) { dismiss(app,false); }

    static void silence(Context app) { dismiss(app,true); }

    private static void dismiss(Context app,boolean quiet) {
        if (AlarmTone.ringing) app.startService(new Intent(app,AlarmTone.class).setAction(DISMISS).putExtra("quiet",quiet));
    }

    static String label(Context app) {
        long next=prefs(app).getLong("wakeScheduledAt",0);
        return next>System.currentTimeMillis() ? Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault())
                .format(SPOKEN) : "";
    }

    static boolean scheduleKey(String key) {
        return "wakeAlarm".equals(key) || "wakeOnce".equals(key) || "at".equals(key) || "weekendAt".equals(key);
    }

    static boolean needsPeriod(String q) {
        Matcher match=ALARM.matcher(q);
        if (!match.matches() || match.group(1)!=null) return false;
        String time=alarmParts(match.group(2))[0];
        try { CalendarWrite.time(time); return false; }
        catch (IllegalArgumentException ambiguous) {
            return ambiguous.getMessage()!=null && ambiguous.getMessage().contains("say a.m. or p.m.");
        } catch (DateTimeException invalid) { return false; }
    }

    static String withPeriod(String command,String period) {
        Matcher alarm=ALARM.matcher(command);
        if (!alarm.matches()) return command;
        String value=alarm.group(2);
        String[] parts=alarmParts(value);
        String clock=ClockPeriod.replace(parts[0],period);
        String prefix=command.substring(0,alarm.start(2));
        if (DAY_FIRST.matcher(value).matches()) return prefix+parts[1]+" at "+clock;
        return prefix+clock+(parts[1].isEmpty()?"":" "+parts[1]);
    }

    private static String[] alarmParts(String value) {
        Matcher first=DAY_FIRST.matcher(value), last=DAY.matcher(value);
        if (first.matches()) return new String[]{first.group(2),first.group(1)};
        if (last.matches()) return new String[]{last.group(1),last.group(2)};
        return new String[]{value,""};
    }

    static String plan(String q,ZonedDateTime now,JSONObject proposal) throws Exception {
        Matcher choice=ALARM.matcher(q);
        if (!choice.matches()) return null;
        String cadence=choice.group(1);
        String[] parts=alarmParts(choice.group(2));
        String spoken=parts[0], day=parts[1];
        LocalTime time;
        try {
            time=CalendarWrite.time(spoken);
        } catch (IllegalArgumentException | DateTimeException invalid) {
            if (cadence==null) return "What time would you like the alarm? Please include a.m. or p.m.";
            try { time=CalendarWrite.time(spoken+" am"); }
            catch (IllegalArgumentException | DateTimeException unclear) {
                return "What time would you like the alarm? Please include a.m. or p.m.";
            }
        }
        if (cadence!=null && day.isEmpty()) {
            String key=cadence.equals("weekend")?"weekendAt":"at";
            proposal.put("alarm","recurring").put("alarmRequest",q).put("alarmKey",key).put("alarmTime",time.toString());
            return "Set your "+(key.equals("weekendAt")?"weekend":"weekday")+" alarm to "+time.format(
                    java.time.format.DateTimeFormatter.ofPattern("h:mm a",java.util.Locale.UK))+"? Please confirm or cancel.";
        }
        try {
            ZonedDateTime at=once(now,time,day);
            proposal.put("alarm","once").put("alarmRequest",q).put("alarmAt",at.toInstant().toEpochMilli());
            return "Set an alarm for "+at.format(DATE_AND_TIME)+"? Please confirm or cancel, Max.";
        } catch (DateTimeException past) { return past.getMessage(); }
    }

    static String command(Context app,String q,JSONObject proposal) throws Exception {
        if (q.matches("(?:(?:turn off|disable) (?:my |the )?morning alarm|cancel (?:(?:my|the|an?|next) )?alarm)")) {
            SharedPreferences p=prefs(app);
            if (q.startsWith("cancel") && p.getLong("wakeOnce",0)>0) p.edit().remove("wakeOnce").apply();
            else p.edit().putBoolean("wakeAlarm",false).apply();
            schedule(app);
            String next=label(app);
            return next.isEmpty() ? "Your alarm is off, Max." : "That alarm is cancelled. Your next alarm is "+next+".";
        }
        if (q.matches("(?:(?:what time is|when is|check) (?:my |the )?(?:next )?(?:morning )?alarm|is my alarm set)")) {
            String next=label(app);
            return next.isEmpty() ? "There is no alarm scheduled, Max." : "Your next alarm is "+next+".";
        }
        if (q.matches("(?:turn on|enable) (?:my |the )?morning alarm")) {
            SharedPreferences p=prefs(app);
            proposal.put("alarm","enable");
            return "Turn on the morning alarm at "+p.getString("at","07:00")+" on weekdays and "+
                    p.getString("weekendAt","09:00")+" on weekends? Please confirm or cancel.";
        }
        return plan(q,ZonedDateTime.now(),proposal);
    }

    static String confirm(Context app,HomeSync home,JSONObject proposal) throws Exception {
        if (!allowed(app) || !noticesAllowed(app))
            return "Please allow alarms and notifications under Morning alarm in Settings first.";
        SharedPreferences p=prefs(app);
        String kind=proposal.getString("alarm");
        if (kind.equals("once")) {
            long at=proposal.getLong("alarmAt");
            if (at<=System.currentTimeMillis()) return "That time has already passed. What time would you like instead?";
            p.edit().putLong("wakeOnce",at).apply();
            if (!schedule(app)) return "Android did not let me schedule the alarm. Please check Morning alarm in Settings.";
            return "I have set your alarm for "+Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DATE_AND_TIME)+", Max.";
        }
        if (kind.equals("recurring"))
            home.configure(new JSONObject().put(proposal.getString("alarmKey"),proposal.getString("alarmTime")));
        p.edit().putBoolean("wakeAlarm",true).apply();
        if (!schedule(app)) return "Android did not let me schedule the alarm. Please check Morning alarm in Settings.";
        return "Your next alarm is "+label(app)+", Max.";
    }

    @Override public void onReceive(Context app,Intent intent) {
        if (!FIRE.equals(intent.getAction())) {
            schedule(app);
            return;
        }
        SharedPreferences p=prefs(app);
        long at=intent.getLongExtra("at",0);
        long delay=System.currentTimeMillis()-at;
        if (at==0 || at!=p.getLong("wakeScheduledAt",0) || delay<0) return;
        if (p.getLong("wakeOnce",0)==at) p.edit().remove("wakeOnce").apply();
        schedule(app);
        if (delay>5*60_000 || !noticesAllowed(app)) return;
        try {
            app.startForegroundService(new Intent(app,AlarmTone.class).setAction(FIRE)
                    .putExtra("morning",intent.getBooleanExtra("morning",false)));
        } catch (IllegalStateException | SecurityException unavailable) {
            // The system can deny playback service starts after explicit device restrictions.
        }
    }
}
