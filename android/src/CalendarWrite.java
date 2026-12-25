package app.benedict.voice;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.CalendarContract.Calendars;
import android.provider.CalendarContract.Events;
import org.json.JSONObject;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.*;

final class CalendarWrite {
    private static final Pattern COMMAND=Pattern.compile("^(?:add|schedule|put|create) (?:(?:a )?calendar event(?: called)? |an event(?: called)? |event(?: called)? )?(.+?) (today|tomorrow|(?:next )?(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)|\\d{4}-\\d{2}-\\d{2})(?: at (.+?))?(?: for (\\d{1,3}) minutes?)?(?: (?:to|on|in) (?:my |the )?calendar)?$",Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter SPOKEN=DateTimeFormatter.ofPattern("EEEE d MMMM 'at' h:mm a",Locale.UK);

    static JSONObject parse(String text, LocalDateTime now) throws Exception {
        Matcher match=COMMAND.matcher(text);
        if (!match.matches()) throw new IllegalArgumentException("Say add calendar event, a title, then a day and time. For example, add calendar event cinema tomorrow at seven p.m.");
        String day=match.group(2).toLowerCase(Locale.ROOT);
        LocalDate date=now.toLocalDate();
        if (day.equals("tomorrow")) date=date.plusDays(1);
        else if (day.contains("-")) date=LocalDate.parse(day);
        else if (!day.equals("today")) {
            DayOfWeek weekday=DayOfWeek.valueOf(day.replaceFirst("^next ","").toUpperCase(Locale.ROOT));
            do { date=date.plusDays(1); } while (date.getDayOfWeek()!=weekday);
        }
        String title=match.group(1).trim();
        boolean allDay=match.group(3)==null || match.group(3).equalsIgnoreCase("all day");
        LocalDateTime start=date.atStartOfDay();
        if (!allDay) start=date.atTime(time(match.group(3)));
        int minutes=match.group(4)==null ? 60 : Integer.parseInt(match.group(4));
        if (minutes==0 || allDay && match.group(4)!=null)
            throw new IllegalArgumentException("Choose a timed event with a duration from 1 to 999 minutes.");
        if (date.isBefore(now.toLocalDate()) || !allDay && start.isBefore(now))
            throw new IllegalArgumentException("Choose a future time.");
        String label=allDay ? date.format(DateTimeFormatter.ofPattern("EEEE d MMMM",Locale.UK))+" all day" : start.format(SPOKEN);
        return new JSONObject().put("event",title).put("start",start.toString()).put("allDay",allDay)
                .put("minutes",minutes).put("label",label);
    }

    private static LocalTime time(String input) {
        String value=input.toLowerCase(Locale.ROOT).replace(".","").trim().replaceAll("([ap])\\s+m$","$1m");
        if (value.equals("noon")) return LocalTime.NOON;
        if (value.equals("midnight")) return LocalTime.MIDNIGHT;
        String[] words="zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty".split(" ");
        for (int i=0;i<words.length;i++) value=value.replaceAll("\\b"+words[i]+"\\b",Integer.toString(i));
        Matcher at=Pattern.compile("^(\\d{1,2})(?:(?::|\\s)(\\d{1,2})| (thirty|forty five))?\\s*(am|pm)?$").matcher(value);
        if (!at.matches()) throw new IllegalArgumentException("Try a time like 19:30 or seven thirty p.m.");
        int hour=Integer.parseInt(at.group(1));
        int minute=at.group(2)!=null ? Integer.parseInt(at.group(2)) : "thirty".equals(at.group(3)) ? 30 :
                "forty five".equals(at.group(3)) ? 45 : 0;
        String period=at.group(4);
        if (period!=null) {
            if (hour<1 || hour>12) throw new IllegalArgumentException("Choose a valid a.m. or p.m. time.");
            hour=hour%12+("pm".equals(period)?12:0);
        } else if (hour>=1 && hour<=12 && !value.contains(":")) {
            throw new IllegalArgumentException("Say a.m. or p.m., or use a 24-hour time such as 19:00.");
        }
        return LocalTime.of(hour,minute);
    }

    static Map<Long,String> writable(Context app) {
        Map<Long,String> calendars=new LinkedHashMap<>();
        if (app.checkSelfPermission(Manifest.permission.READ_CALENDAR)!=PackageManager.PERMISSION_GRANTED ||
                app.checkSelfPermission(Manifest.permission.WRITE_CALENDAR)!=PackageManager.PERMISSION_GRANTED) return calendars;
        try (Cursor cursor=app.getContentResolver().query(Calendars.CONTENT_URI,new String[]{
                Calendars._ID,Calendars.CALENDAR_DISPLAY_NAME,Calendars.ACCOUNT_NAME},
                Calendars.CALENDAR_ACCESS_LEVEL+">=? AND "+Calendars.SYNC_EVENTS+"=1 AND "+Calendars.VISIBLE+"=1",
                new String[]{Integer.toString(Calendars.CAL_ACCESS_CONTRIBUTOR)},Calendars.CALENDAR_DISPLAY_NAME+" ASC")) {
            while (cursor!=null && cursor.moveToNext()) {
                calendars.put(cursor.getLong(0),cursor.getString(1)+" ("+cursor.getString(2)+")");
            }
        } catch (RuntimeException unavailable) { calendars.clear(); }
        return calendars;
    }

    static boolean save(Context app,long id,JSONObject proposal) throws Exception {
        if (!writable(app).containsKey(id)) return false;
        LocalDateTime start=LocalDateTime.parse(proposal.getString("start"));
        boolean allDay=proposal.getBoolean("allDay");
        ZoneId zone=allDay ? ZoneId.of("UTC") : ZoneId.systemDefault();
        if (!allDay && zone.getRules().getValidOffsets(start).size()!=1)
            throw new IllegalArgumentException("That time is ambiguous because the clocks change.");
        ZonedDateTime begin=start.atZone(zone);
        if (!allDay && begin.isBefore(ZonedDateTime.now(zone))) return false;
        ContentValues values=new ContentValues();
        values.put(Events.CALENDAR_ID,id);
        values.put(Events.TITLE,proposal.getString("event"));
        values.put(Events.DTSTART,begin.toInstant().toEpochMilli());
        values.put(Events.DTEND,(allDay ? begin.plusDays(1) : begin.plusMinutes(proposal.getInt("minutes"))).toInstant().toEpochMilli());
        values.put(Events.ALL_DAY,allDay?1:0);
        values.put(Events.EVENT_TIMEZONE,zone.getId());
        return app.getContentResolver().insert(Events.CONTENT_URI,values)!=null;
    }
}
