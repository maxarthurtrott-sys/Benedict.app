package app.benedict.voice;

import org.json.*;
import java.time.*;

public final class HomeChecks {
    public static void main(String[] args) throws Exception {
        LocalDateTime friday=LocalDateTime.of(2026,1,16,16,0);
        JSONObject cinema=CalendarWrite.parse("add calendar event Cinema tomorrow at seven thirty p.m. for 90 minutes",friday);
        assert cinema.getString("event").equals("Cinema");
        assert cinema.getString("start").equals("2026-01-17T19:30");
        assert cinema.getInt("minutes")==90 && !cinema.getBoolean("allDay");
        assert CalendarWrite.parse("add cinema tomorrow at 19:30 to my calendar",friday)
                .getString("start").equals("2026-01-17T19:30");
        assert CalendarWrite.parse("schedule biology test next Tuesday",friday).getBoolean("allDay");
        boolean ambiguous=false;
        try { CalendarWrite.parse("schedule cinema tomorrow at seven",friday); }
        catch (IllegalArgumentException expected) { ambiguous=true; }
        assert ambiguous;
        assert Routine.due(friday.withHour(7),true,"07:00","09:00",false,"17:00",false,"20:00").equals("morning");
        assert Routine.due(friday.plusDays(1).withHour(7),true,"07:00","09:00",false,"17:00",false,"20:00").isEmpty();
        assert Routine.due(friday.plusDays(1).withHour(9),true,"07:00","09:00",false,"17:00",false,"20:00").equals("morning");
        assert Routine.due(friday.withHour(17),false,"07:00","09:00",true,"17:00",false,"20:00").equals("study");
        assert Routine.due(friday.withHour(20),false,"07:00","09:00",false,"17:00",true,"20:00").equals("evening");
        assert HomeSync.valid("https://script.google.com/macros/s/abc_123/exec","aa".repeat(32));
        assert !HomeSync.valid("https://script.google.com.other.example/macros/s/a/exec","aa".repeat(32));
        assert !OnlineBrief.officialPage("https://user@www.example.com/");
        assert OnlineBrief.officialPage("https://www.example.com/ski/lifts");
        JSONArray cards=Study.fromNotes("Mitosis: Cell division that produces two genetically identical cells.\nATP is a molecule that carries energy.");
        Study quiz=new Study();
        assert quiz.start(cards).contains("2 flashcards");
        assert quiz.command("show answer").contains("Cell division");
        assert quiz.command("next card").contains("ATP");
        assert quiz.command("next card").contains("last card");
        JSONArray merged=HomeSync.merge(new JSONArray("[{\"id\":\"123\",\"title\":\"Old\"}]"),
                new JSONArray("[{\"id\":\"123\",\"title\":\"New\"},{\"id\":\"456\",\"title\":\"Other\"}]"));
        assert merged.length()==2 && "New".equals(merged.getJSONObject(0).getString("title"));
        JSONObject add=new JSONObject().put("list","tasks").put("item",
                new JSONObject().put("id","new").put("text","Pack"));
        JSONObject complete=new JSONObject().put("list","school").put("done",true)
                .put("item",new JSONObject().put("id","old"));
        JSONArray changes=new JSONArray().put(add).put(add).put(complete);
        assert HomeSync.applyChanges(new JSONArray(),changes,"tasks").length()==1;
        JSONArray old=new JSONArray().put(new JSONObject().put("id","old").put("title","Biology"));
        assert HomeSync.applyChanges(old,changes,"school").length()==0;
        assert CalendarWrite.time("eight a.m.").equals(LocalTime.of(8,0));
        assert CalendarWrite.time("ten thirty a.m.").equals(LocalTime.of(10,30));
        LocalDate today=LocalDate.of(2026,1,16);
        assert CalendarDates.requestedPart("what am i doing on the 29").equals("the 29");
        assert CalendarDates.dayOnly("the twenty ninth");
        assert CalendarDates.withMonth("the twenty ninth","march",today).equals(LocalDate.of(2026,3,29));
        assert CalendarDates.withMonth("the 29","next month",LocalDate.of(2028,1,27)).equals(LocalDate.of(2028,2,29));
        assert CalendarDates.requested("what am i doing on january 29th",today).equals(today.withDayOfMonth(29));
        assert CalendarDates.requested("what's on the twenty ninth of december",today).equals(LocalDate.of(2026,12,29));
        assert CalendarDates.requested("what am i doing the day after tomorrow",today).equals(today.plusDays(2));
        assert CalendarWrite.datedIntent("add Grandparents visiting tomorrow");
        assert CalendarWrite.timePart("add Grandparents visiting tomorrow").isEmpty();
        String allDay=CalendarWrite.replaceTime("add Grandparents visiting tomorrow","all day");
        assert CalendarWrite.parse(allDay,friday).getString("event").equals("Grandparents visiting");
        assert CalendarWrite.parse("add Cousin’s birthday tomorrow all day",friday).getBoolean("allDay");
        assert CalendarWrite.parse("add Train to Prague on Tuesday at eight forty five a.m.",friday)
                .getString("start").equals("2026-01-20T08:45");
        assert CalendarWrite.parse(CalendarWrite.replaceDate("add Dentist on the 29th at noon",today.withDayOfMonth(29)),friday)
                .getString("start").equals("2026-01-29T12:00");
        assert CalendarWrite.parse("add to my calendar Catch up with Luisa on February 3 at quarter to seven p.m.",friday)
                .getString("start").equals("2026-02-03T18:45");
        JSONObject dinner=CalendarWrite.parse("Could you put dinner with Dad on my calendar for Friday at six p.m. please?",friday);
        assert dinner.getString("event").equals("dinner with Dad");
        assert dinner.getString("start").equals("2026-01-23T18:00");
        assert CalendarWrite.explicitIntent("Can you put a maths test in my calendar for tomorrow");
        assert CalendarWrite.parse("On Friday at six p.m., put dinner with Dad on my calendar",friday)
                .getString("event").equals("dinner with Dad");
        assert CalendarWrite.parse("put dinner with Dad at six p.m. tomorrow",friday)
                .getString("start").equals("2026-01-17T18:00");
        assert CalendarWrite.parse("add an event for tomorrow called Dinner with Dad at six p.m.",friday)
                .getString("start").equals("2026-01-17T18:00");
        assert CalendarWrite.parse("could you add dinner tonight at seven",friday)
                .getString("start").equals("2026-01-16T19:00");
        String change=CalendarWrite.revise(dinner,"actually, make that half past seven p.m. instead");
        assert CalendarWrite.parse(change,friday).getString("start").equals("2026-01-23T19:30");
        String moved=CalendarWrite.revise(dinner,"move it to next Saturday");
        assert CalendarWrite.parse(moved,friday).getString("start").equals("2026-01-17T18:00");
        assert CalendarWrite.revise(dinner,"what about lunch") == null;
        ZoneId prague=ZoneId.of("Europe/Prague");
        ZonedDateTime fridayNight=friday.atZone(prague);
        LocalTime seven=LocalTime.of(7,0),nine=LocalTime.of(9,0);
        ZonedDateTime saturdayNine=friday.plusDays(1).toLocalDate().atTime(nine).atZone(prague);
        assert MorningAlarm.next(fridayNight,true,seven,nine,0).at==saturdayNine.toInstant().toEpochMilli();
        assert MorningAlarm.next(fridayNight,true,seven,nine,0).morning;
        long earlier=fridayNight.plusHours(1).toInstant().toEpochMilli();
        assert MorningAlarm.next(fridayNight,true,seven,nine,earlier).at==earlier;
        assert !MorningAlarm.next(fridayNight,true,seven,nine,earlier).morning;
        assert MorningAlarm.next(fridayNight,false,seven,nine,earlier-7_200_000).at==0;
        assert MorningAlarm.once(fridayNight,seven,"").getDayOfWeek()==DayOfWeek.SATURDAY;
        assert MorningAlarm.needsPeriod("set an alarm for seven tomorrow");
        assert !MorningAlarm.needsPeriod("set my morning alarm to seven");
        assert MorningAlarm.withPeriod("set an alarm for seven tomorrow","am").equals("set an alarm for seven am tomorrow");
        JSONObject oneTime=new JSONObject();
        String prompt=MorningAlarm.plan("wake me tomorrow at eight a.m.",fridayNight,oneTime);
        assert prompt.contains("Saturday 17 January at 8:00") && prompt.contains("confirm") : prompt;
        assert oneTime.getString("alarm").equals("once");
        assert oneTime.getLong("alarmAt")==saturdayNine.minusHours(1).toInstant().toEpochMilli();
        JSONObject repeats=new JSONObject();
        assert MorningAlarm.plan("set my weekend alarm to seven",fridayNight,repeats).contains("confirm");
        assert repeats.getString("alarmKey").equals("weekendAt") && repeats.getString("alarmTime").equals("07:00");
        assert MorningAlarm.needsPeriod("wake me tomorrow at eight");
        assert MorningAlarm.withPeriod("wake me tomorrow at eight","am").equals("wake me tomorrow at eight am");
        assert ClockPeriod.reply("PM").equals("pm");
        assert ClockPeriod.reply("P.M., please.").equals("pm");
        assert ClockPeriod.reply("p m").equals("pm");
        assert ClockPeriod.reply("pee em").equals("pm");
        assert ClockPeriod.reply("In the morning").equals("am");
        assert ClockPeriod.reply("Actually, in the morning instead.").equals("am");
        assert ClockPeriod.reply("I meant in the afternoon").equals("pm");
        assert ClockPeriod.reply("at night").equals("pm");
        assert ClockPeriod.reply("morning or evening").isEmpty();
        assert ClockPeriod.reply("six p.m.").isEmpty();
        assert ClockPeriod.replyDelayMillis(true)<ClockPeriod.replyDelayMillis(false);
        assert CalendarWrite.time("seven in the morning").equals(LocalTime.of(7,0));
        assert CalendarWrite.time("7pm").equals(LocalTime.of(19,0));
        assert CalendarWrite.time("seven at night").equals(LocalTime.of(19,0));
        String revised=MorningAlarm.withPeriod("wake me tomorrow at seven pm",ClockPeriod.reply("in the morning"));
        assert revised.equals("wake me tomorrow at seven am") : revised;
        JSONObject corrected=new JSONObject();
        assert MorningAlarm.plan(revised,fridayNight,corrected).contains("Saturday 17 January at 7:00 am");
        assert corrected.getLong("alarmAt")==saturdayNine.minusHours(2).toInstant().toEpochMilli();
        assert MorningAlarm.withPeriod("set an alarm for seven in the morning tomorrow","pm")
                .equals("set an alarm for seven pm tomorrow");
        ZonedDateTime sundayNight=saturdayNine.plusDays(1).withHour(21);
        long monday=LocalDate.of(2026,1,19).atTime(seven).atZone(prague).toInstant().toEpochMilli();
        assert MorningAlarm.next(sundayNight,true,seven,nine,0).at==monday;
        JSONObject model=new JSONObject().put("action","calendar_add").put("title","Dinner")
                .put("date","tomorrow").put("time","six p.m.");
        OllamaIntent grounded=OllamaIntent.parse(model.toString(),"pencil dinner in for tomorrow at six p.m.");
        assert grounded.dateToUse().equals("tomorrow") && grounded.time.equals("six p.m.");
        OllamaIntent ungrounded=OllamaIntent.parse(model.toString(),"pencil dinner in for tomorrow");
        assert ungrounded.time.isEmpty();
        assert OllamaIntent.parse(model.toString(),"pencil dinner in for the day after tomorrow").date.equals("the day after tomorrow");
        assert OllamaIntent.sensitive("my API key is private");
        assert !OllamaIntent.sensitive("what is on my calendar");
        assert OllamaIntent.mightBeARequest("could you pencil dinner into my diary");
        assert OllamaIntent.parse(new JSONObject().put("action","reply").put("reply","I have scheduled the alarm.").toString(),"set my alarm").generalReply().isEmpty();
        assert AlarmTone.briefAfterDismiss(true,true,false,true);
        assert !AlarmTone.briefAfterDismiss(true,false,false,true);
        assert !AlarmTone.briefAfterDismiss(true,true,true,true);
        assert !AlarmTone.briefAfterDismiss(true,true,false,false);
        boolean invalidAction=false;
        try { OllamaIntent.parse(new JSONObject().put("action","confirm").toString(),"okay"); }
        catch (JSONException invalid) { invalidAction=true; }
        assert invalidAction;
        AppUpdates.Release release=AppUpdates.parse(new JSONObject().put("version","1.4").put("code",5));
        assert release.code==5 && release.page().endsWith("/Benedict.app/home-benedict.html");
        boolean invalidRelease=false;
        try { AppUpdates.parse(new JSONObject().put("version","https://example.com").put("code",6)); }
        catch (IllegalArgumentException invalid) { invalidRelease=true; }
        assert invalidRelease;
        System.out.println("Calendar parsing and confirmation data, briefing scheduling, flashcards and sync checks passed.");
        if (args.length>0 && args[0].equals("--online")) {
            JSONObject places=Network.json("https://geocoding-api.open-meteo.com/v1/search?count=1&name=Pardubice");
            assert places.getJSONArray("results").getJSONObject(0).getString("name").equals("Pardubice");
            String feed=Network.online("https://feeds.bbci.co.uk/news/rss.xml",null,null,null,null);
            assert feed.contains("<item>") && feed.contains("<title>");
            JSONObject road=Network.json("https://routing.openstreetmap.de/routed-car/route/v1/driving/15.779,50.034;14.421,50.087?overview=false&steps=false");
            assert road.getJSONArray("routes").getJSONObject(0).getDouble("distance")>90000;
            System.out.println("Pardubice geocoding, BBC RSS and public road routing responded.");
        }
    }
}
