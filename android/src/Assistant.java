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
    final HomeSync homeSync;
    final Teams teams;
    final OnlineBrief online;
    final Study study=new Study();
    final SpokenReminders reminders;
    String linkUrl="", linkTitle="";
    long confirmedModelTimer;
    private String previousLink="", previousTitle="";
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM",Locale.ENGLISH);
    private static final Pattern WAKE = Pattern.compile("^(?:(?:hey|hi|i|a|okay|ok|hello|good morning|good afternoon|good evening)\\s+)?benedict\\b[,\\s]*",Pattern.CASE_INSENSITIVE);
    private List<String> routes = Collections.emptyList();
    private Instant lookup = Instant.EPOCH;
    private int index;
    private String recommendationType="";
    private int recommendationIndex;
    private volatile JSONObject draft;
    private volatile Instant expires;

    Assistant(Context app) {
        this.app = app;
        prefs = app.getSharedPreferences("benedict",Context.MODE_PRIVATE);
        homeSync=new HomeSync(prefs);
        reminders=new SpokenReminders(prefs);
        teams=new Teams(prefs);
        online=new OnlineBrief(prefs);
    }

    static String heard(String raw, boolean follow) {
        Matcher match = WAKE.matcher(raw.trim());
        if (!match.find() && !follow) return null;
        return match.replaceFirst("").trim();
    }

    static String greeting(LocalTime time) {
        return "Good "+Routine.period(time)+", Max.";
    }

    static boolean farewell(String phrase) {
        return phrase.toLowerCase(Locale.ROOT).trim().replaceAll("[.!?]+$","").matches("bye|good[ -]?bye|good buy|good night|see you");
    }

    static String day(LocalDate date) {
        if (LocalDate.now().equals(date)) return "today";
        if (LocalDate.now().plusDays(1).equals(date)) return "tomorrow";
        return date.format(DAY);
    }

    String calendar(boolean tomorrow) {
        return calendar(LocalDate.now().plusDays(tomorrow ? 1 : 0));
    }

    private String calendar(LocalDate date) {
        if (app.checkSelfPermission(Manifest.permission.READ_CALENDAR)!=PackageManager.PERMISSION_GRANTED)
            return "Enable Calendar in settings to use this phone's events.";
        boolean today=date.equals(LocalDate.now());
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
                        (!all && today && finish.toInstant().isBefore(Instant.now()))) continue;
                String title = cursor.getString(0);
                if (title==null || title.trim().isEmpty()) title = "Busy";
                String at = all ? "all day" : today && begin.toInstant().isBefore(Instant.now()) ? "now" : "at "+begin.format(CLOCK);
                events.add(title + ", " + at + ".");
                if (today && title.toLowerCase(Locale.ROOT).matches(".*(grandparents|grandma|grandpa|weekend away|flight).*"))
                    events.add("Remember to pack before leaving.");
            }
        } catch (RuntimeException e) { return "I couldn't read the calendar on this phone."; }
        return events.isEmpty() ? "No more calendar events for "+day(date)+"." :
                "Calendar for "+day(date)+". "+String.join(" ",events);
    }

    private JSONArray list(String key) throws JSONException {
        return new JSONArray(prefs.getString(key,"[]"));
    }

    private JSONArray available(boolean school) throws JSONException {
        String key=school ? "school" : "tasks";
        JSONArray shared=homeSync.items(key);
        if (school) shared=HomeSync.merge(shared,list("teamsItems"));
        return HomeSync.merge(list(key),shared);
    }

    private String items(boolean school, String filter) throws JSONException {
        JSONArray array = available(school);
        List<String> result = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (int i=0; i<array.length() && result.size()<5; i++) {
            JSONObject item = array.getJSONObject(i);
            if (item.optBoolean("done")) continue;
            String title = item.optString(school ? "title" : "text").trim();
            String date = item.optString(school ? "date":"due","");
            if (title.isEmpty()) continue;
            if (!date.isEmpty()) {
                LocalDate due;
                try { due=LocalDate.parse(date); } catch(DateTimeException invalid) { continue; }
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
        recommendationType="";
    }

    private static final class Stop {
        final String id, name;
        Stop(String id,String name) { this.id=id; this.name=name; }
    }

    private Stop findStop(String place) throws Exception {
        switch (place) {
            case "home": return new Stop(prefs.getString("home",""),prefs.getString("homeName","Home"));
            case "school": return new Stop(prefs.getString("schoolStop",""),prefs.getString("schoolStopName","School"));
            case "town":
                String town=prefs.getString("town","");
                if (!town.isEmpty()) return new Stop(town,prefs.getString("townName",TransitQuestion.TOWN));
                place=TransitQuestion.TOWN;
                break;
            case "departures":
                String board=prefs.getString("board","");
                String name=prefs.getString("boardName",Network.STATION);
                if (!board.isEmpty()) return new Stop(board,name);
                place=name;
                break;
        }
        Map<String,String> matches=Network.search(place);
        String name=TransitQuestion.matchStop(place,matches);
        return name.isEmpty()?new Stop("",place):new Stop(matches.get(name),name);
    }

    private String journey(TransitQuestion query) throws Exception {
        String from=query.origin;
        if (from.isEmpty()) from=query.destination.equals("home")?"school":
                query.destination.equals("school") || !prefs.getString("home","").isEmpty()?"home":"departures";
        Stop start=findStop(from), end=findStop(query.destination);
        if (start.id.isEmpty()) return start.name.equals("Home") || start.name.equals("School")
                ? "I need your "+from+" stop first. Choose it under Pardubice in Settings."
                : "I could not match the starting stop, "+Network.shortName(start.name)+". Which Pardubice stop are you leaving from?";
        if (end.id.isEmpty()) return query.destination.matches("home|school")
                ? "Please choose your "+query.destination+" stop in Settings."
                : "I could not match "+Network.shortName(end.name)+" to a Pardubice stop. What is the stop called?";
        if (start.id.equals(end.id)) return "Your starting stop is already "+Network.shortName(end.name)+".";
        int walk=query.origin.isEmpty()?prefs.getInt("walk",5):0;
        routes=Network.route(start.id,end.id,walk,end.name,query.arrival,query.line);
        index=0;
        lookup=Instant.now();
        return routes.isEmpty() ? "I could not find a matching bus from "+Network.shortName(start.name)+" to "+
                Network.shortName(end.name)+" in the routes returned." : routes.get(0);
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

    void refresh() {
        try { homeSync.refresh(false); } catch (Exception unavailable) {}
        try { teams.refresh(false); } catch (Exception unavailable) {}
    }

    private String studyTarget() throws Exception {
        JSONArray items=available(true);
        LocalDate today=LocalDate.now();
        JSONObject first=null;
        LocalDate firstDate=null;
        for (int i=0;i<items.length();i++) {
            JSONObject item=items.getJSONObject(i);
            if (item.optBoolean("done")) continue;
            LocalDate date;
            try { date=LocalDate.parse(item.optString("date")); } catch(DateTimeException invalid) { continue; }
            if (date.isBefore(today) || date.isAfter(today.plusDays(2)) || firstDate!=null && date.isAfter(firstDate)) continue;
            first=item;
            firstDate=date;
        }
        if (first==null) return "";
        String title=first.optString("title");
        return "Study reminder. "+title+" is due "+day(firstDate)+"."+
                (first.optString("notes").isEmpty() ? "" : " Ask me to quiz you on "+title+".");
    }

    private String quiz(String topic) throws Exception {
        JSONArray items=available(true);
        List<JSONObject> sources=new ArrayList<>();
        for (int i=0;i<items.length();i++) {
            JSONObject item=items.getJSONObject(i);
            String title=item.optString("title").toLowerCase(Locale.ROOT);
            if (!item.optBoolean("done") && !item.optString("notes").isEmpty() &&
                    (topic.isEmpty() || title.contains(topic))) sources.add(item);
        }
        if (sources.isEmpty()) return "Add study notes to the school item in Benedict or ask for a different subject.";
        if (sources.size()>1) return "Name one item to quiz on. For example, "+sources.get(0).optString("title")+".";
        String notes=sources.get(0).getString("notes");
        String host=prefs.getString("pi","");
        if (!host.isEmpty()) {
            try {
                JSONArray generated=Network.flashcards(host,prefs.getString("model",""),notes.substring(0,Math.min(9000,notes.length())));
                if (generated.length()>0) return study.start(generated);
            } catch (Exception unavailable) {}
        }
        return study.start(Study.fromNotes(notes));
    }

    private String result(OnlineBrief.Result result) {
        if (!result.url.isEmpty()) {
            linkUrl=previousLink=result.url;
            linkTitle=previousTitle=result.title;
        }
        return result.text;
    }

    String briefing(String requested) throws Exception {
        linkUrl=linkTitle="";
        if (requested.equals("study")) return studyTarget();
        LocalDate date=LocalDate.now();
        LocalTime time=LocalTime.now();
        String period=Routine.period(time);
        boolean weekend=Routine.weekend(date);
        String report=greeting(time)+" Here is your briefing for "+date.format(DAY)+". The time is "+time.format(CLOCK)+". ";
        if (requested.equals("evening") || period.equals("evening")) {
            report+=calendar(true)+" "+items(true,"tomorrow")+" "+items(false,"tomorrow");
        } else {
            report+=calendar(false)+" "+items(true,"")+" "+items(false,"");
        }
        if (prefs.getBoolean("commute",false) && !weekend && period.equals("morning")) {
            try { report+=" "+bus("bus to school"); } catch (Exception unavailable) { report+=" Bus times are unavailable."; }
        }
        if (prefs.getBoolean("briefWeather",true)) {
            try { report+=" "+online.weather(period.equals("evening")).text; }
            catch (Exception unavailable) { report+=" Weather is unavailable right now."; }
        }
        if (weekend && prefs.getBoolean("briefNews",true) && !period.equals("evening")) {
            try { report+=" "+OnlineBrief.headlines().text; }
            catch (Exception unavailable) { report+=" Headlines are unavailable right now."; }
        }
        return report.trim();
    }

    private synchronized boolean markLocalDone(String list,String id) throws JSONException {
        JSONArray entries=list(list);
        for (int i=0;i<entries.length();i++) {
            JSONObject item=entries.getJSONObject(i);
            if (id.equals(item.getString("id"))) {
                item.put("done",true);
                prefs.edit().putString(list,entries.toString()).apply();
                return true;
            }
        }
        return false;
    }

    private String spokenSetting(String q) throws JSONException {
        Matcher change=Pattern.compile("^(?:(turn on|turn off|enable|disable) (?:my |the )?(morning briefing|evening briefing|study reminder|weather|headlines|weekday bus)|(?:move|set|change) (?:my |the )?(weekday briefing|weekend briefing|evening briefing|study reminder) (?:to|for|at) (.+))$").matcher(q);
        if (!change.matches()) return null;
        JSONObject setting=new JSONObject();
        String label;
        if (change.group(1)!=null) {
            label=change.group(2);
            String key;
            switch (label) {
                case "morning briefing": key="morning"; break;
                case "evening briefing": key="evening"; break;
                case "study reminder": key="studyReminder"; break;
                case "weather": key="briefWeather"; break;
                case "headlines": key="briefNews"; break;
                default: key="commute";
            }
            boolean on=change.group(1).equals("turn on") || change.group(1).equals("enable");
            setting.put(key,on);
            homeSync.configure(setting);
            return label+" is "+(on?"on.":"off.");
        }
        label=change.group(3);
        String key=label.equals("weekday briefing")?"at":label.equals("weekend briefing")?"weekendAt":
                label.equals("evening briefing")?"eveningAt":"studyAt";
        LocalTime time;
        try {
            String spoken=change.group(4);
            try { time=CalendarWrite.time(spoken); }
            catch (IllegalArgumentException ambiguous) {
                if (!spoken.matches("(?:[1-9]|1[0-2]|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)"))
                    throw ambiguous;
                time=CalendarWrite.time(spoken+(key.equals("at") || key.equals("weekendAt")?" am":" pm"));
            }
        } catch (IllegalArgumentException | DateTimeException invalid) {
            return "Say the time, for example set weekend briefing to ten a.m.";
        }
        String enabled=key.equals("at") || key.equals("weekendAt")?"morning":key.equals("studyAt")?"studyReminder":"evening";
        homeSync.configure(setting.put(key,time.format(CLOCK)).put(enabled,true));
        return "I'll read the "+label+" at "+time.format(DateTimeFormatter.ofPattern("h:mm a",Locale.UK))+".";
    }

    private String askFor(String field,String value,String question) throws JSONException {
        expires=Instant.now().plusSeconds(45);
        draft=new JSONObject().put(field,value).put("question",question);
        return question;
    }

    private String calendarProposal(String command) throws Exception {
        String date=CalendarWrite.datePart(command);
        if (date.isEmpty()) {
            String title=CalendarWrite.titleWithoutDate(command);
            if (title.isEmpty() || title.matches("(?i)something|that|it|(?:(?:a|an) )?(?:calendar )?event"))
                return askFor("eventTitle","","What would you like to put on your calendar, Max?");
            if (title.length()>160) return "Please keep the event title under 160 characters.";
            return askFor("eventDate",title,"Which date should I use for "+title+"?");
        }
        if (CalendarDates.dayOnly(date))
            return askFor("eventMonth",command,"Which month do you mean for "+date+"?");
        String time=CalendarWrite.timePart(command);
        if (time.isEmpty())
            return askFor("eventTime",command,"What time should it start? You can also say all day.");
        try {
            JSONObject proposal=CalendarWrite.parse(command,LocalDateTime.now());
            long id=prefs.getLong("calendarId",-1);
            if (!CalendarWrite.writable(app).containsKey(id)) return "Please choose a writable calendar in Benedict Settings first.";
            expires=Instant.now().plusSeconds(45);
            draft=proposal.put("calendarId",id);
            return "Shall I add "+proposal.getString("event")+" on "+proposal.getString("label")+"? You can say okay to save it.";
        } catch (IllegalArgumentException | DateTimeException invalid) {
            if (invalid.getMessage()!=null && invalid.getMessage().contains("say a.m. or p.m."))
                return askFor("eventPeriod",command,"Did you mean a.m. or p.m., Max?");
            return "I could not use that date and time. Could you give me a future date and a clear time?";
        }
    }

    private String readCalendar(String question) throws JSONException {
        String date=CalendarDates.requestedPart(question);
        if (CalendarDates.dayOnly(date))
            return askFor("calendarMonth",date,"Which month do you mean for "+date+"?");
        try {
            return calendar(CalendarDates.requested(question,LocalDate.now()));
        } catch (DateTimeException | IllegalArgumentException invalid) {
            return "Which date would you like me to check?";
        }
    }

    private String timerProposal(String duration) throws JSONException {
        long millis=TimerDuration.millis(duration);
        if (millis<1) return askFor("timerLength","","How long should I set the timer for, Max?");
        expires=Instant.now().plusSeconds(45);
        draft=new JSONObject().put("modelTimer",millis);
        return "Set a timer for "+TimerDuration.spoken(millis)+"? You can say okay.";
    }

    private String interpret(String spoken,String q,boolean onlyAction) throws Exception {
        String host=prefs.getString("pi",""), model=prefs.getString("model","");
        if (host.isEmpty() || model.isEmpty() || OllamaIntent.sensitive(q) || spoken.length()>600) return null;
        OllamaIntent intent;
        try { intent=Network.interpret(host,model,spoken,LocalDateTime.now()); }
        catch (Exception offline) { return "I could not get a response from the Ollama model on your Pi, Max."; }
        String date=intent.dateToUse();
        String time=intent.time.replaceFirst("^at ","");
        switch (intent.action) {
            case "calendar_add":
                if (intent.title.isEmpty()) return calendarProposal("add");
                if (date.isEmpty()) {
                    String question=askFor("eventDate",intent.title,"Which date should I use for "+intent.title+"?");
                    if (CalendarWrite.looksLikeTime(time)) draft.put("eventClock",time);
                    return question;
                }
                return calendarProposal("add calendar event "+intent.title+" "+date+
                        (CalendarWrite.looksLikeTime(time)?" at "+time:""));
            case "calendar_read":
                if (date.isEmpty()) date=CalendarDates.requestedPart(q);
                if (date.isEmpty() && !intent.date.isEmpty())
                    return askFor("calendarReadDate","","Which date would you like me to check?");
                return readCalendar("calendar "+date);
            case "timer":
                return timerProposal(intent.duration);
            case "wake_alarm":
                String phrase="set an alarm for "+(date.matches("today|tomorrow")?date+" at ":"")+time;
                if (!CalendarWrite.looksLikeTime(time) || !date.isEmpty() && !date.matches("today|tomorrow"))
                    return askFor("alarmTime","set an alarm for ","What time would you like the alarm, Max?");
                return answer(phrase);
            case "reply":
                String reply=intent.generalReply();
                return onlyAction || reply.isEmpty() ? null : reply;
            default:
                return null;
        }
    }

    boolean waitingForClockPeriod() {
        JSONObject pending=draft;
        return pending!=null && (pending.has("alarmPeriod") || pending.has("eventPeriod"));
    }

    private String followup(JSONObject pending,String spoken,String q) throws Exception {
        if (pending==null || expires.isBefore(Instant.now())) return null;
        String period=ClockPeriod.reply(spoken);
        if (!period.isEmpty() && (pending.has("alarmPeriod") || pending.has("alarmRequest"))) {
            String request=pending.optString("alarmPeriod",pending.optString("alarmRequest"));
            return answer(MorningAlarm.withPeriod(request,period));
        }
        if (pending.has("calendarId") && pending.has("event")) {
            String revision=CalendarWrite.revise(pending,spoken);
            if (revision!=null) return calendarProposal(revision);
        }
        if (!pending.has("question")) return null;
        if (pending.has("timerLength") && TimerDuration.millis(q)>0) return timerProposal(q);
        if (pending.has("calendarReadDate") && CalendarDates.hasRequestedDate(q)) return readCalendar(q);
        if (pending.has("alarmTime") && q.matches("(?:(?:today|tomorrow) )?(?:at )?(?:[0-9].*|(?:one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|half|quarter|noon|midnight)\\b.*)"))
            return answer(pending.getString("alarmTime")+q.replaceFirst("^at ",""));
        if (pending.has("schoolDate")) {
            String date=q.replaceFirst("^(?:on|for) ","");
            if (date.matches(CalendarDates.DATE))
                return answer("add "+pending.getString("schoolType")+" "+pending.getString("schoolDate")+" "+date);
        }
        if (pending.has("schoolMonth")) {
            try {
                LocalDate date=CalendarDates.withMonth(pending.getString("schoolMonth"),q,LocalDate.now());
                if (date!=null) return answer("add "+pending.getString("schoolType")+" "+pending.getString("schoolTitle")+" "+date);
            } catch (DateTimeException invalid) {
                draft=pending;
                return "That month does not have that date. Which month did you mean?";
            }
        }
        if (pending.has("eventTitle") && q.matches(".+[a-z0-9].*") &&
                !q.matches("^(?:what|when|where|who|why|how|tell me|read|stop|start|set|sync|turn|add|put|schedule|make|create)\\b.*"))
            return calendarProposal("add "+spoken);
        if (pending.has("eventDate")) {
            String date=spoken.replaceFirst("(?i)^(?:on|for) ","").replaceFirst("^(?=\\d{1,2}(?: |$))","the ");
            String command="add "+pending.getString("eventDate")+" "+date;
            if (!CalendarWrite.datedIntent(command)) return null;
            if (pending.has("eventClock") && CalendarWrite.timePart(command).isEmpty())
                command=CalendarWrite.replaceTime(command,pending.getString("eventClock"));
            return calendarProposal(command);
        }
        if (pending.has("eventMonth") || pending.has("calendarMonth")) {
            String command=pending.optString("eventMonth");
            String day=command.isEmpty() ? pending.getString("calendarMonth") : CalendarWrite.datePart(command);
            try {
                LocalDate date=CalendarDates.withMonth(day,q,LocalDate.now());
                if (date==null) return null;
                return command.isEmpty() ? calendar(date) : calendarProposal(CalendarWrite.replaceDate(command,date));
            } catch (DateTimeException invalid) {
                String field=command.isEmpty()?"calendarMonth":"eventMonth";
                return askFor(field,pending.getString(field),"That month does not have that date. Which month did you mean?");
            }
        }
        if (pending.has("eventPeriod") && !period.isEmpty()) {
            String command=pending.getString("eventPeriod");
            String time=ClockPeriod.replace(CalendarWrite.timePart(command),period);
            return calendarProposal(CalendarWrite.replaceTime(command,time));
        }
        if (pending.has("eventTime") || pending.has("eventPeriod")) {
            String time=spoken.replaceFirst("(?i)^at ","");
            if (CalendarWrite.looksLikeTime(time))
                return calendarProposal(CalendarWrite.replaceTime(pending.optString("eventTime",pending.optString("eventPeriod")),time));
        }
        return null;
    }

    String answer(String phrase) throws Exception {
        linkUrl=linkTitle="";
        confirmedModelTimer=0;
        String spoken=Conversation.request(phrase);
        String q=spoken.toLowerCase(Locale.ENGLISH).replaceAll("[.?!]+$","");
        if (farewell(q)) { draft=null; return "Goodbye, Max."; }
        if (Conversation.close(q)) {
            draft=null;
            return Conversation.thanks(q) ? "You are welcome, Max." : "Of course, Max.";
        }
        if (q.isEmpty() || q.matches("hello|hi|hey|good (?:morning|afternoon|evening)"))
            return greeting(LocalTime.now())+" How may I help you?";
        if (q.matches("(?:send|share)(?: the| that| this| last)? link(?: to (?:my )?phone)?")) {
            if (previousLink.isEmpty()) return "Find a link first.";
            linkUrl=previousLink; linkTitle=previousTitle;
            return homeSync.send(previousTitle,previousLink) ? "Sent to your Benedict app." : "Connect Home sync in Settings to send links to your phone.";
        }
        if (q.matches("sync(?: home| school| teams)?(?: now)?")) {
            List<String> results=new ArrayList<>();
            if (prefs.contains("homeBridge")) {
                try { if (homeSync.refresh(true)) results.add("Benedict synced."); }
                catch (Exception unavailable) { results.add("Benedict sync failed."); }
            }
            if (prefs.contains("teamsRefresh")) {
                try { if (teams.refresh(true)) results.add("Teams assignments updated."); }
                catch (Exception unavailable) { results.add("Could not update Teams. Check the school connection in Settings."); }
            }
            return results.isEmpty()?"Connect Benedict or Teams in Settings first.":String.join(" ",results);
        }
        String studyReply=study.command(q);
        if (studyReply!=null) return studyReply;
        Matcher quiz=Pattern.compile("^(?:quiz me|make (?:me )?(?:some )?flashcards|start (?:a )?quiz)(?: (?:on|for|about) (.+))?$").matcher(q);
        if (quiz.matches()) return quiz(quiz.group(1)==null?"":quiz.group(1));
        boolean agreement=Conversation.agrees(q);
        if (agreement || Conversation.declines(q) || q.matches("confirm|save")) {
            JSONObject proposal = draft;
            draft = null;
            if (proposal==null || expires.isBefore(Instant.now()))
                return agreement ? "Of course, Max." : "Nothing is waiting for confirmation.";
            if (Conversation.declines(q)) return "Cancelled.";
            if (proposal.has("question")) {
                draft=proposal;
                return proposal.getString("question");
            }
            if (proposal.has("modelTimer")) {
                confirmedModelTimer=proposal.getLong("modelTimer");
                return "I have set your timer for "+TimerDuration.spoken(confirmedModelTimer)+".";
            }
            if (proposal.has("alarm")) return MorningAlarm.confirm(app,homeSync,proposal);
            if (proposal.optBoolean("spokenReminder")) {
                return reminders.add(proposal,Instant.now(),ZoneId.systemDefault())
                        ? "I'll remind you to "+proposal.getString("event")+" on "+proposal.getString("label")+"."
                        : "Choose another time. The reminder could not be saved.";
            }
            if (proposal.has("event")) {
                long id=proposal.getLong("calendarId");
                try {
                    return CalendarWrite.save(app,id,proposal) ? "Added "+proposal.getString("event")+" to your calendar."
                            : "The writable calendar is unavailable or the event time passed. Check Settings and try again.";
                } catch (IllegalArgumentException invalid) { return invalid.getMessage(); }
            }
            String key = proposal.has("title") ? "school" : "tasks";
            boolean complete = proposal.optBoolean("complete");
            String id=proposal.getString("id");
            if (homeSync.paired() && (!complete || homeSync.contains(key,id))) {
                try { homeSync.queue(key,proposal,complete); }
                catch (IllegalStateException full) { return full.getMessage(); }
                if (!complete) return "Saved. It will sync to your main Benedict.";
                markLocalDone(key,id);
                return "Marked done. It will sync to your main Benedict.";
            }
            if (complete) return markLocalDone(key,id) ? "Marked done on this phone." : "I couldn't find that item.";
            synchronized (this) {
                JSONArray entries=list(key);
                entries.put(proposal);
                prefs.edit().putString(key,entries.toString()).apply();
            }
            return "Saved in "+key+" on this phone.";
        }
        JSONObject pending=draft;
        draft = null;
        String follow=followup(pending,spoken,q);
        if (follow!=null) return follow;
        if (CalendarWrite.explicitIntent(q)) return calendarProposal(spoken);
        if (q.matches("^(?:set|add|start) (?:(?:an?|the|my) )?(?:(?:wake|morning|weekday|weekend) )?alarm$")) {
            String prefix=q.contains("weekend")?"set weekend alarm for ":q.contains("weekday")?"set weekday alarm for ":
                    q.contains("morning")?"set morning alarm for ":"set an alarm for ";
            return askFor("alarmTime",prefix,"What time would you like the alarm, Max?");
        }
        if (MorningAlarm.needsPeriod(q))
            return askFor("alarmPeriod",q,"Did you mean a.m. or p.m., Max?");
        JSONObject alarmProposal=new JSONObject();
        String wake=MorningAlarm.command(app,q,alarmProposal);
        if (wake!=null) {
            if (alarmProposal.has("alarm")) {
                expires=Instant.now().plusSeconds(45);
                draft=alarmProposal;
            }
            return wake;
        }
        String control=spokenSetting(q);
        if (control!=null) return control;
        if (q.startsWith("remind me to ") && q.contains(" at ")) {
            String reminder=spoken.replaceFirst("(?i)^remind me to ","schedule ");
            try {
                JSONObject proposal=CalendarWrite.parse(reminder,LocalDateTime.now());
                if (proposal.optBoolean("allDay")) return "What day and time would you like the reminder?";
                expires=Instant.now().plusSeconds(45);
                draft=proposal.put("spokenReminder",true);
                return "Remind you to "+proposal.getString("event")+" on "+proposal.getString("label")+"? Say confirm or cancel.";
            } catch (IllegalArgumentException | DateTimeException invalid) {
                return "What day and time would you like the reminder?";
            }
        }
        Matcher done = Pattern.compile("^(?:mark |complete |finish )(?:the )?(?:task )?(.+?)(?: as done| done| complete)?$").matcher(q);
        if (done.matches()) {
            List<JSONObject> matches=new ArrayList<>();
            for (String key : new String[]{"tasks","school"}) {
                JSONArray items=HomeSync.merge(list(key),homeSync.items(key));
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
        String days=CalendarDates.DATE;
        q=q.replaceFirst("^add (?:a |an )?(.+?) (test|assignment|homework) (?:on |for )?("+days+")$","add $2 $1 $3");
        Matcher add = Pattern.compile("^(?:add (?:a |an )?(test|homework|assignment|task)(?: called)?|remind me to) (.+?)(?: ("+days+"))?$").matcher(q);
        if (add.matches()) {
            String type = add.group(1);
            boolean school = type!=null && !type.equals("task");
            String title = add.group(2);
            String date = add.group(3);
            if (school && date==null) {
                String question=askFor("schoolDate",title,"Which day is "+title+" due?");
                draft.put("schoolType",type);
                return question;
            }
            if (title.length()>160) return "Keep the title under 160 characters.";
            String due="";
            if (school && date!=null && CalendarDates.dayOnly(date)) {
                String question=askFor("schoolMonth",date,"Which month do you mean for "+date+"?");
                draft.put("schoolTitle",title).put("schoolType",type);
                return question;
            }
            if (date!=null) {
                try {
                    LocalDate day=CalendarDates.parse(date,LocalDate.now());
                    if (day.isBefore(LocalDate.now())) return "Which future date should I use?";
                    due=day.toString();
                }
                catch (IllegalArgumentException | DateTimeException invalid) { return "Choose a future due date."; }
            }
            expires = Instant.now().plusSeconds(40);
            draft = new JSONObject().put("id",UUID.randomUUID().toString()).put("type",type)
                    .put(school?"title":"text",title).put(school?"date":"due",due);
            return "Save "+title+(date==null?"":" for "+date)+"? Say confirm or cancel.";
        }
        if (q.startsWith("add ") || q.startsWith("put ") && CalendarWrite.datedIntent(spoken)) return calendarProposal(spoken);
        boolean triedModel=OllamaIntent.mightBeARequest(q) && pending==null;
        if (triedModel) {
            String inferred=interpret(spoken,q,true);
            if (inferred!=null) return inferred;
        }
        if (q.matches(".*\\b(briefing|brief me|start my day)\\b.*"))
            return briefing(q.contains("evening")?"evening":"");
        Matcher search=Pattern.compile("^(?:search(?: the web)?(?: for)?|look up|find online) (.+)$").matcher(q);
        if (search.matches()) return result(online.search(search.group(1)));
        String category=Conversation.recommendationType(q);
        if (!category.isEmpty()) {
            recommendationType=category;
            recommendationIndex=0;
            return Conversation.recommendation(category,0);
        }
        if (!recommendationType.isEmpty() && q.matches("another (?:one|book|film|movie)|one more|anything else|any others")) {
            return Conversation.recommendation(recommendationType,++recommendationIndex);
        }
        recommendationType="";
        if (q.matches(".*\\b(weather|forecast)\\b.*")) return result(online.weather(q.contains("tomorrow")));
        if (q.matches(".*\\b(headlines|top stories|news)\\b.*")) return result(OnlineBrief.headlines());
        if (q.matches(".*\\b(?:(?:my|the) ski resort|ski area report|lift status|snow report)\\b.*"))
            return result(online.skiStatus());
        if (q.matches(".*\\b(ski resort|ski area|ski lifts|ski slopes)\\b.*"))
            return result(online.search(q+" official lift conditions"));
        Matcher distance=Pattern.compile("^(?:how far (?:is it |is |away is )?to |(?:driving )?distance to |how far (?:away )?is )(.+?)(?: away)?$").matcher(q);
        if (distance.matches()) return result(online.distance(distance.group(1)));
        TransitQuestion trip=TransitQuestion.parse(q);
        if (trip!=null) return journey(trip);
        if (q.matches(".*\\b(bus|buses|departures?|trolleybus|next one|another one|ride home|get home)\\b.*"))
            return bus(q);
        if (q.matches(".*\\b(what time|current time|the time|time is it)\\b.*") || q.equals("time"))
            return "It's "+LocalTime.now().format(CLOCK)+".";
        if (q.matches(".*\\b(today.s date|what day|what date)\\b.*")) return "It's "+LocalDate.now().format(DAY)+".";
        if (q.matches(".*\\bteams\\b.*")) {
            JSONArray assignments=list("teamsItems");
            if (!prefs.contains("teamsRefresh")) return "Connect Teams in Settings first.";
            if (assignments.length()==0) return "There are no Teams assignments in the last synced list.";
            List<String> upcoming=new ArrayList<>();
            for (int i=0;i<assignments.length() && upcoming.size()<5;i++) {
                JSONObject item=assignments.getJSONObject(i);
                LocalDate due=LocalDate.parse(item.getString("date"));
                if (q.contains("today") && !due.equals(LocalDate.now()) ||
                        q.contains("tomorrow") && !due.equals(LocalDate.now().plusDays(1))) continue;
                upcoming.add(item.getString("title")+", "+day(due)+".");
            }
            return upcoming.isEmpty()?"No matching Teams assignments.":String.join(" ",upcoming);
        }
        if (q.matches(".*\\b(calendar|next event|schedule|agenda|what.s next|what is next|what am i doing|what do i have|what have i got)\\b.*") ||
                q.matches(".*\\b(?:what(?:'s| is) on|do i have (?:anything|plans|something))\\b.*") && CalendarDates.hasRequestedDate(q))
            return readCalendar(q);
        boolean school = q.matches(".*\\b(school|study|homework|tests?|exams?|assignments?|due)\\b.*");
        if (school || q.matches(".*\\b(tasks?|to do list)\\b.*")) {
            String result = items(school,q.contains("tomorrow")?"tomorrow":q.contains("today")?"today":"");
            return result.isEmpty()?"No matching items saved on this phone.":result;
        }
        if (pending!=null && pending.has("question") && expires.isAfter(Instant.now())) {
            draft=pending;
            return pending.getString("question");
        }
        if (q.matches("^(?:play|put on) (?:a song|some music|music|the radio).*"))
            return "I heard you, Max. Home Benedict cannot play music or radio.";
        if (q.matches("^(?:call|phone|text|message|send (?:a )?(?:text|message)) .+"))
            return "I heard you, Max. Home Benedict cannot make calls or send messages.";
        if (!triedModel) {
            String inferred=interpret(spoken,q,false);
            if (inferred!=null) return inferred;
        }
        return "I heard you, Max. I do not have a way to help with that request yet.";
    }
}
