package app.benedict.voice;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract.Instances;
import org.json.*;
import java.util.*;
import java.util.regex.*;
import java.time.*;
import java.time.format.DateTimeFormatter;

final class Assistant {
    private final Context app;
    final SharedPreferences prefs;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM",Locale.ENGLISH);
    private static final Pattern WAKE = Pattern.compile("^(?:(?:hey|hi|i|a|okay|ok|hello)\\s+)?benedict\\b[,\\s]*",Pattern.CASE_INSENSITIVE);
    private static final String[] NUMBERS = ("zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty").split(" ");
    private List<String> routes = Collections.emptyList();
    private Instant lookup = Instant.EPOCH;
    private int index;
    private volatile JSONObject draft;
    private volatile Instant expires;

    Assistant(Context app) {
        this.app = app;
        prefs = app.getSharedPreferences("benedict",Context.MODE_PRIVATE);
    }

    static String heard(String raw, boolean follow) {
        Matcher match = WAKE.matcher(raw.trim());
        if (!match.find() && !follow) return null;
        return match.replaceFirst("").trim();
    }

    static int minutes(String q) {
        String text = q.replaceAll("\\ban? minute\\b","one minute");
        for (int i=1;i<NUMBERS.length;i++) text = text.replaceAll("\\b"+NUMBERS[i]+"\\b",String.valueOf(i));
        Matcher m = Pattern.compile("\\b(\\d{1,3}|thirty|forty|fifty) minutes?\\b").matcher(text);
        if (!m.find()) return 0;
        switch (m.group(1)) {
            case "thirty": return 30;
            case "forty": return 40;
            case "fifty": return 50;
            default: return Integer.parseInt(m.group(1));
        }
    }

    static String day(LocalDate date) {
        if (LocalDate.now().equals(date)) return "today";
        if (LocalDate.now().plusDays(1).equals(date)) return "tomorrow";
        return date.format(DAY);
    }

    String calendar(boolean tomorrow) {
        if (app.checkSelfPermission(Manifest.permission.READ_CALENDAR)!=PackageManager.PERMISSION_GRANTED)
            return "Enable Calendar in settings to use this phone's events.";
        LocalDate date = LocalDate.now().plusDays(tomorrow ? 1 : 0);
        ZoneId zone = ZoneId.systemDefault();
        long start = date.atStartOfDay(zone).toInstant().toEpochMilli();
        long end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        Uri.Builder uri = Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(uri,start-86400000L);
        ContentUris.appendId(uri,end+86400000L);
        List<String> events = new ArrayList<>();
        try (Cursor cursor = app.getContentResolver().query(uri.build(),new String[]{
                Instances.TITLE,Instances.BEGIN,Instances.END,Instances.ALL_DAY},
                Instances.VISIBLE+"=1 AND ("+Instances.STATUS+" IS NULL OR "+Instances.STATUS+"!=2)",null,Instances.BEGIN+" ASC")) {
            if (cursor == null) return "Calendar unavailable.";
            while (cursor.moveToNext() && events.size()<4) {
                boolean all = cursor.getInt(3)==1;
                ZoneId source = all ? ZoneOffset.UTC : zone;
                ZonedDateTime begin = Instant.ofEpochMilli(cursor.getLong(1)).atZone(source);
                ZonedDateTime finish = Instant.ofEpochMilli(cursor.getLong(2)).atZone(source);
                if (begin.toLocalDate().isAfter(date) || !finish.isAfter(date.atStartOfDay(source)) ||
                        (!all && !tomorrow && finish.toInstant().isBefore(Instant.now()))) continue;
                String title = cursor.getString(0);
                if (title==null || title.trim().isEmpty()) title = "Busy";
                String at = all ? "all day" : !tomorrow && begin.toInstant().isBefore(Instant.now()) ? "now" : "at "+begin.format(CLOCK);
                events.add(title + ", " + at + ".");
                if (!tomorrow && title.toLowerCase(Locale.ROOT).matches(".*(grandparents|grandma|grandpa|weekend away|flight).*"))
                    events.add("Remember to pack before leaving.");
            }
        } catch (RuntimeException e) { return "I couldn't read the calendar on this phone."; }
        return events.isEmpty() ? "No more calendar events for "+day(date)+"." :
                "Calendar for "+day(date)+". "+String.join(" ",events);
    }

    private JSONArray list(String key) throws JSONException {
        return new JSONArray(prefs.getString(key,"[]"));
    }

    private String items(boolean school, String filter) throws JSONException {
        JSONArray array = list(school ? "school" : "tasks");
        List<String> result = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (int i=0; i<array.length() && result.size()<5; i++) {
            JSONObject item = array.getJSONObject(i);
            if (item.optBoolean("done")) continue;
            String title = item.optString(school ? "title" : "text").trim();
            String date = item.optString(school ? "date":"due","");
            if (title.isEmpty()) continue;
            if (!date.isEmpty()) {
                LocalDate due = LocalDate.parse(date);
                if (school && ((due.isBefore(today) && item.optString("type").equals("test")) ||
                        (filter.isEmpty() && due.isAfter(today.plusDays(7))))) continue;
                if (!filter.isEmpty() && !filter.equals(day(due))) continue;
                title += due.isBefore(today) ? ", overdue" : ", " + day(due);
            } else if (!filter.isEmpty()) continue;
            result.add(title+".");
        }
        return result.isEmpty() ? "" : (school ? "School. " : "Tasks. ") + String.join(" ",result);
    }

    synchronized int importLists(JSONObject file) throws JSONException {
        if (!"benedict".equals(file.optString("app"))) throw new JSONException("Wrong backup");
        JSONObject data = file.getJSONObject("data");
        SharedPreferences.Editor editor = prefs.edit();
        int added = 0;
        for (String key : new String[]{"school","tasks"}) {
            JSONArray source = new JSONArray(data.optString("benedict_"+key,"[]"));
            JSONArray local = list(key);
            Set<String> seen = new HashSet<>();
            for (int i=0;i<local.length();i++) seen.add(local.getJSONObject(i).optString("id"));
            for (int i=0;i<source.length();i++) {
                JSONObject raw = source.getJSONObject(i);
                String id = raw.optString("id","");
                if (id.isEmpty() || !seen.add(id) || raw.optBoolean("done")) continue;
                String title = key.equals("school") ? "title" : "text";
                String due = key.equals("school") ? "date" : "due";
                String date = raw.optString(due,"");
                if (!date.isEmpty()) LocalDate.parse(date);
                local.put(new JSONObject().put("id",id).put(title,raw.getString(title))
                        .put(due,date).put("type",raw.optString("type")));
                added++;
            }
            editor.putString(key,local.toString());
        }
        editor.apply();
        return added;
    }

    synchronized void clearFollowups() {
        draft = null;
        routes = Collections.emptyList();
    }

    private String bus(String q) throws Exception {
        if (q.matches("(?:(?:what|with|how) about |and )?(?:the )?(?:next|another|later)(?: bus| one)?")) {
            if (routes.isEmpty() || lookup.plusSeconds(120).isBefore(Instant.now()))
                return "Ask me for a fresh bus time first.";
            return ++index<routes.size() ? routes.get(index) : "That's the last result. Ask for a new search.";
        }
        routes = Collections.emptyList();
        index = 0;
        if (q.contains("home") || q.contains("school")) {
            boolean home = q.contains("home") && !q.contains("to school");
            String a = prefs.getString("home","");
            String b = prefs.getString("schoolStop","");
            if (a.isEmpty() || b.isEmpty()) return "Choose Home and School stops in settings first.";
            routes = Network.route(home?b:a,home?a:b,prefs.getInt("walk",5));
            lookup = Instant.now();
            return routes.isEmpty() ? "No suitable bus found. Check the stops and try again." : routes.get(0);
        }
        String station = prefs.getString("boardName",Network.STATION);
        routes = Network.departures(prefs.getString("board",""),station);
        lookup = Instant.now();
        index = Math.min(1,routes.size()-1);
        return routes.isEmpty() ? "No city departures found. Try selecting the stop again." :
                "From " + Network.shortName(station) + ". " + String.join(" ",routes.subList(0,index+1));
    }

    String answer(String phrase) throws Exception {
        String q = phrase.toLowerCase(Locale.ENGLISH).trim().replaceAll("[.?!]+$","");
        if (q.isEmpty() || q.matches("hello|hi|hey")) return "Hello. How can I help?";
        if (q.matches("confirm|yes|save|cancel|no|never mind")) {
            JSONObject proposal = draft;
            draft = null;
            if (proposal==null || expires.isBefore(Instant.now())) return "Nothing is waiting for confirmation.";
            if (q.matches("cancel|no|never mind")) return "Cancelled.";
            String key = proposal.has("title") ? "school" : "tasks";
            synchronized (this) {
                JSONArray entries = list(key);
                if (proposal.optBoolean("complete")) {
                    for (int i=0; i<entries.length(); i++) {
                        JSONObject item=entries.getJSONObject(i);
                        if (item.getString("id").equals(proposal.getString("id"))) {
                            item.put("done",true);
                            prefs.edit().putString(key,entries.toString()).apply();
                            return "Marked done on this phone.";
                        }
                    }
                    return "I couldn't find that item.";
                }
                entries.put(proposal);
                prefs.edit().putString(key,entries.toString()).apply();
            }
            return "Saved in "+key+" on this phone.";
        }
        draft = null;
        Matcher done = Pattern.compile("^(?:mark |complete |finish )(?:the )?(?:task )?(.+?)(?: as done| done| complete)?$").matcher(q);
        if (done.matches()) {
            List<JSONObject> matches=new ArrayList<>();
            for (String key : new String[]{"tasks","school"}) {
                JSONArray items=list(key);
                for (int i=0;i<items.length();i++) {
                    JSONObject item=items.getJSONObject(i);
                    if (!item.optBoolean("done") && done.group(1).equalsIgnoreCase(item.optString("title",item.optString("text"))))
                        matches.add(item);
                }
            }
            if (matches.size()!=1) return "Please say the exact name of one open item.";
            expires=Instant.now().plusSeconds(40);
            draft=matches.get(0).put("complete",true);
            return "Mark "+done.group(1)+" done? Say confirm or cancel.";
        }
        q=q.replaceFirst("^add (?:a |an )?(.+?) (test|assignment) (today|tomorrow)$","add $2 $1 $3");
        Matcher add = Pattern.compile("^(?:add (?:a |an )?(test|homework|assignment|task)(?: called)?|remind me to) (.+?)(?: (today|tomorrow))?$").matcher(q);
        if (add.matches()) {
            String type = add.group(1);
            boolean school = type!=null && !type.equals("task");
            String title = add.group(2);
            String date = add.group(3);
            if (school && date==null) return "Say add test, the subject, and today or tomorrow.";
            if (title.matches(".*\\bat \\w+.*")) return "I save untimed tasks. Use a timer for a timed alert.";
            expires = Instant.now().plusSeconds(40);
            draft = new JSONObject().put("id",UUID.randomUUID().toString()).put("type",type)
                    .put(school?"title":"text",title).put(school?"date":"due",date==null ? "" :
                            LocalDate.now().plusDays(date.equals("tomorrow")?1:0).toString());
            return "Save "+title+(date==null?"":" for "+date)+"? Say confirm or cancel.";
        }
        if (q.matches(".*\\b(briefing|brief me|good morning|start my day)\\b.*")) {
            String report = "Hello. Good "+(LocalTime.now().getHour()<12?"morning":LocalTime.now().getHour()<18?"afternoon":"evening")
                    +". It's "+LocalTime.now().format(CLOCK)+". "+calendar(false)+" "+items(true,"")+" "+items(false,"");
            if (prefs.getBoolean("commute",false) && LocalDate.now().getDayOfWeek().getValue()<=5 && LocalTime.now().getHour()<12) {
                try { report += " "+bus("bus to school"); } catch (Exception e) { report+=" Bus times are unavailable."; }
            }
            return report.trim();
        }
        if (q.matches(".*\\b(bus|buses|departures?|trolleybus|next one|another one|ride home|get home)\\b.*"))
            return bus(q);
        if (q.matches(".*\\b(what time|current time|the time|time is it)\\b.*") || q.equals("time"))
            return "It's "+LocalTime.now().format(CLOCK)+".";
        if (q.matches(".*\\b(today.s date|what day|what date)\\b.*")) return "It's "+LocalDate.now().format(DAY)+".";
        if (q.matches(".*\\b(calendar|next event|schedule|agenda|what.s next|what is next|what am i doing)\\b.*"))
            return calendar(q.contains("tomorrow"));
        boolean school = q.matches(".*\\b(school|study|homework|tests?|exams?|assignments?|due)\\b.*");
        if (school || q.matches(".*\\b(tasks?|to do list)\\b.*")) {
            String result = items(school,q.contains("tomorrow")?"tomorrow":q.contains("today")?"today":"");
            return result.isEmpty()?"No matching items saved on this phone.":result;
        }
        String host = prefs.getString("pi","");
        if (!host.isEmpty() && !q.matches(".*\\b(my|our|password|passcode|secret)\\b.*"))
            return Network.chat(host,prefs.getString("model",""),phrase);
        return "Try ‘Bus departures’, ‘Read my briefing’, ‘Add test maths tomorrow’, or ‘Set a timer for five minutes’.";
    }
}
