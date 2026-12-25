package app.benedict.voice;

import android.content.SharedPreferences;
import org.json.*;
import java.time.*;

final class SpokenReminders {
    private final SharedPreferences prefs;

    SpokenReminders(SharedPreferences prefs) { this.prefs=prefs; }

    private JSONArray entries() throws JSONException {
        return new JSONArray(prefs.getString("spokenReminders","[]"));
    }

    synchronized boolean add(JSONObject proposal,Instant now,ZoneId zone) throws JSONException {
        LocalDateTime start=LocalDateTime.parse(proposal.getString("start"));
        if (zone.getRules().getValidOffsets(start).size()!=1 || !start.atZone(zone).toInstant().isAfter(now)) return false;
        JSONArray list=entries();
        if (list.length()>=100) return false;
        list.put(new JSONObject().put("time",start.atZone(zone).toInstant().toEpochMilli()).put("text",proposal.getString("event")));
        return prefs.edit().putString("spokenReminders",list.toString()).commit();
    }

    synchronized String takeDue(Instant time) {
        try {
            JSONArray list=entries(), keep=new JSONArray();
            String next="";
            for (int i=0;i<list.length();i++) {
                JSONObject reminder=list.getJSONObject(i);
                long age=time.toEpochMilli()-reminder.getLong("time");
                if (age<0 || !next.isEmpty() && age<=Duration.ofHours(2).toMillis()) keep.put(reminder);
                else if (age<=Duration.ofHours(2).toMillis())
                    next=(age>60000?"Missed reminder. ":"Reminder. ")+reminder.getString("text")+".";
            }
            if (list.length()!=keep.length() && !prefs.edit().putString("spokenReminders",keep.toString()).commit()) return "";
            return next;
        } catch (JSONException malformed) { return ""; }
    }
}
