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
    private static final String VERB="(?:add|schedule|put|create|make)";
    private static final String PREFIX="^"+VERB+" (?:(?:a |an )?(?:calendar )?event(?: called)? )?";
    private static final Pattern COMMAND=Pattern.compile(PREFIX+"(.+?)(?: on| for)? ("+CalendarDates.DATE+
            ")(?: at (.+?))?(?: for (\\d{1,3}) minutes?)?$",Pattern.CASE_INSENSITIVE);
    private static final Pattern TITLE=Pattern.compile(PREFIX+"(.+)$",Pattern.CASE_INSENSITIVE);
    private static final Pattern EXPLICIT=Pattern.compile("^(?:schedule\\b|(?:add|create|make) (?:(?:a |an )?(?:calendar )?event|to (?:my |the )?calendar)\\b)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CALENDAR=Pattern.compile(" (?:to|on|in|into) (?:my |the )?calendar(?:[.!,]+$|(?= |$))",Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE_FIRST=Pattern.compile("^(?:on |for )?("+CalendarDates.DATE+")"+
            "(?: at (.+?))?[, ]+("+VERB+" .+)$",Pattern.CASE_INSENSITIVE);
    private static final Pattern NAMED=Pattern.compile("^(?:add|create|make|schedule) (?:(?:a |an )?(?:calendar )?event) "+
            "(?:on |for )?("+CalendarDates.DATE+") (?:called|named) (.+)$",Pattern.CASE_INSENSITIVE);
    private static final Pattern TRAILING_TIME=Pattern.compile("^(.+) at (.+)$",Pattern.CASE_INSENSITIVE);
    private static final Pattern CHANGE=Pattern.compile("^(?:(?:actually|no)[, ]+)?(?:make|change|move|set) "+
            "(?:it|that|the time|the date)(?: to| for| at| on)? (.+)$",Pattern.CASE_INSENSITIVE);
    private static final Pattern CLOCK_START=Pattern.compile("^(?:all day$|noon$|midnight$|(?:half|(?:a )?quarter) (?:past|to) |[0-9]|"+
            "(?:one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|twenty)\\b)",Pattern.CASE_INSENSITIVE);

    static boolean explicitIntent(String text) {
        String q=Conversation.request(text);
        return EXPLICIT.matcher(q).find() ||
                (q.matches("(?i)^"+VERB+" .+") && CALENDAR.matcher(q).find()) ||
                DATE_FIRST.matcher(CALENDAR.matcher(q).replaceFirst("")).matches();
    }

    static boolean looksLikeTime(String text) { return CLOCK_START.matcher(text).find(); }

    private static String timeSuffix(String time) { return time==null ? "" : " at "+time; }

    private static Matcher command(String text) {
        String spoken=CALENDAR.matcher(Conversation.request(text)).replaceFirst("").trim();
        Matcher first=DATE_FIRST.matcher(spoken);
        if (first.matches()) spoken=first.group(3)+" "+first.group(1)+timeSuffix(first.group(2));
        else {
            Matcher named=NAMED.matcher(spoken);
            if (named.matches()) {
                Matcher clock=TRAILING_TIME.matcher(named.group(2));
                if (clock.matches() && looksLikeTime(clock.group(2)))
                    spoken="add "+clock.group(1)+" "+named.group(1)+timeSuffix(clock.group(2));
                else spoken="add "+named.group(2)+" "+named.group(1);
            }
        }
        spoken=spoken.replaceFirst("(?i)(?<! at) all day$"," at all day");
        Matcher match=COMMAND.matcher(spoken);
        if (match.matches() && match.group(3)==null) {
            Matcher earlierTime=TRAILING_TIME.matcher(match.group(1));
            if (earlierTime.matches() && looksLikeTime(earlierTime.group(2))) {
                String duration=match.group(4)==null?"":" for "+match.group(4)+" minutes";
                return COMMAND.matcher("add "+earlierTime.group(1)+" "+match.group(2)+timeSuffix(earlierTime.group(2))+duration);
            }
        }
        return match.reset();
    }

    static boolean datedIntent(String text) { return command(text).matches(); }

    static String datePart(String text) {
        Matcher match=command(text);
        return match.matches() ? match.group(2).toLowerCase(Locale.ROOT) : "";
    }

    static String timePart(String text) {
        Matcher match=command(text);
        return match.matches() && match.group(3)!=null ? match.group(3) : "";
    }

    static String replaceDate(String text,LocalDate date) {
        Matcher match=command(text);
        if (!match.matches()) throw invalidTime();
        return "add "+match.group(1)+" "+date+
                (match.group(3)==null?"":" at "+match.group(3))+(match.group(4)==null?"":" for "+match.group(4)+" minutes");
    }

    static String replaceTime(String text,String time) {
        Matcher match=command(text);
        if (!match.matches()) throw invalidTime();
        return "add "+match.group(1)+" "+match.group(2)+" at "+time+
                (match.group(4)==null?"":" for "+match.group(4)+" minutes");
    }

    static String titleWithoutDate(String text) {
        Matcher title=TITLE.matcher(CALENDAR.matcher(Conversation.request(text)).replaceFirst("").trim());
        return title.matches() ? title.group(1).trim() : "";
    }

    static String revise(JSONObject proposal,String text) throws Exception {
        Matcher change=CHANGE.matcher(text);
        if (!change.matches()) return null;
        String detail=change.group(1).replaceFirst("(?i) instead$","").trim();
        LocalDateTime start=LocalDateTime.parse(proposal.getString("start"));
        boolean allDay=proposal.getBoolean("allDay");
        String title=proposal.getString("event");
        String duration=allDay?"":" for "+proposal.getInt("minutes")+" minutes";
        if (detail.toLowerCase(Locale.ROOT).matches(CalendarDates.DATE))
            return "add "+title+" "+detail+" at "+(allDay?"all day":start.toLocalTime().toString())+duration;
        if (looksLikeTime(detail))
            return "add "+title+" "+start.toLocalDate()+" at "+detail+(detail.equalsIgnoreCase("all day")?"":duration);
        return null;
    }

    private static final DateTimeFormatter SPOKEN=DateTimeFormatter.ofPattern("EEEE d MMMM 'at' h:mm a",Locale.UK);

    static JSONObject parse(String text, LocalDateTime now) throws Exception {
        Matcher match=command(text);
        if (!match.matches()) throw new IllegalArgumentException("When should the event take place?");
        LocalDate date=CalendarDates.parse(match.group(2),now.toLocalDate());
        String title=match.group(1).trim();
        if (title.length()>160) throw new IllegalArgumentException("Please keep the event title under 160 characters.");
        boolean allDay=match.group(3)==null || match.group(3).equalsIgnoreCase("all day");
        LocalDateTime start=date.atStartOfDay();
        if (!allDay) {
            String clock=match.group(3), spokenDate=match.group(2).toLowerCase(Locale.ROOT);
            LocalTime chosen;
            try { chosen=time(clock); }
            catch (IllegalArgumentException ambiguous) {
                if (ambiguous.getMessage()==null || !ambiguous.getMessage().contains("say a.m. or p.m.") ||
                        !spokenDate.matches("tonight|this (?:morning|afternoon|evening)")) throw ambiguous;
                chosen=time(clock+(spokenDate.equals("this morning")?" am":" pm"));
            }
            start=date.atTime(chosen);
        }
        int minutes=match.group(4)==null ? 60 : Integer.parseInt(match.group(4));
        if (minutes==0 || allDay && match.group(4)!=null)
            throw new IllegalArgumentException("Choose a timed event with a duration from 1 to 999 minutes.");
        if (date.isBefore(now.toLocalDate()) || !allDay && start.isBefore(now))
            throw new IllegalArgumentException("Choose a future time.");
        String label=allDay ? date.format(DateTimeFormatter.ofPattern("EEEE d MMMM",Locale.UK))+" all day" : start.format(SPOKEN);
        return new JSONObject().put("event",title).put("start",start.toString()).put("allDay",allDay)
                .put("minutes",minutes).put("label",label);
    }

    static LocalTime time(String input) {
        String value=input.toLowerCase(Locale.ROOT).replace(".","").trim().replaceAll("([ap])\\s+m$","$1m");
        value=value.replaceFirst(" in (?:the )?morning$"," am")
                .replaceFirst(" in (?:the )?(?:afternoon|evening)$"," pm");
        if (value.equals("noon")) return LocalTime.NOON;
        if (value.equals("midnight")) return LocalTime.MIDNIGHT;
        Matcher parts=Pattern.compile("^(.+?)(?:\\s*(am|pm))?$").matcher(value);
        if (!parts.matches()) throw invalidTime();
        String clock=parts.group(1).trim(), period=parts.group(2);
        int hour, minute=0;
        Matcher relative=Pattern.compile("^(half|(?:a )?quarter) (past|to) (.+)$").matcher(clock);
        boolean relativeTime=relative.matches();
        if (relativeTime) {
            hour=clockNumber(relative.group(3));
            minute=relative.group(1).equals("half") ? 30 : 15;
        } else if (clock.contains(":")) {
            String[] digits=clock.split(":",-1);
            if (digits.length!=2 || !digits[0].matches("\\d{1,2}") || !digits[1].matches("\\d{2}")) throw invalidTime();
            hour=Integer.parseInt(digits[0]);
            minute=Integer.parseInt(digits[1]);
        } else {
            try { hour=clockNumber(clock); }
            catch (IllegalArgumentException | ArithmeticException impossible) {
                int space=clock.indexOf(' ');
                if (space<0) throw invalidTime();
                hour=clockNumber(clock.substring(0,space));
                minute=clockNumber(clock.substring(space+1).replaceFirst("^(?:oh|zero) ",""));
            }
        }
        if (period!=null) {
            if (hour<1 || hour>12) throw invalidTime();
            hour=hour%12+("pm".equals(period)?12:0);
        } else if (hour>=1 && hour<=12 && !clock.contains(":")) {
            throw new IllegalArgumentException("Please say a.m. or p.m., or use a 24-hour time such as 19:00.");
        }
        LocalTime time=LocalTime.of(hour,minute);
        return relativeTime && relative.group(2).equals("to") ? time.minusMinutes(2L*minute) : time;
    }

    private static int clockNumber(String text) {
        return TimerDuration.number(text).intValueExact();
    }

    private static IllegalArgumentException invalidTime() {
        return new IllegalArgumentException("Please give a time such as 19:30 or seven thirty p.m.");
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
