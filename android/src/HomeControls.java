package app.benedict.voice;

import android.content.SharedPreferences;
import org.json.*;

final class HomeControls {
    private static final String[] SWITCHES={"morning","studyReminder","evening","commute","briefWeather","briefNews","screen","dim"};
    private static final boolean[] DEFAULT_SWITCHES={false,false,false,false,true,true,true,false};
    private static final String[] TIMES={"at","weekendAt","studyAt","eveningAt"};
    private static final String[] DEFAULT_TIMES={"07:00","09:00","17:00","20:00"};
    private static final String[] STOPS={"board","home","schoolStop"};

    static JSONObject current(SharedPreferences prefs) throws JSONException {
        JSONObject out=new JSONObject();
        for (int i=0;i<SWITCHES.length;i++) out.put(SWITCHES[i],prefs.getBoolean(SWITCHES[i],DEFAULT_SWITCHES[i]));
        for (int i=0;i<TIMES.length;i++) out.put(TIMES[i],prefs.getString(TIMES[i],DEFAULT_TIMES[i]));
        for (String stop : STOPS)
            out.put(stop,new JSONObject().put("id",prefs.getString(stop,"")).put("name",prefs.getString(stop+"Name","")));
        return out.put("voiceName",prefs.getString("voiceName","")).put("speechRate",prefs.getFloat("speechRate",0.93f))
                .put("briefTown",prefs.getString("briefTown","Pardubice"))
                .put("skiUrl",prefs.getString("skiUrl","")).put("walk",prefs.getInt("walk",5));
    }

    static void apply(SharedPreferences.Editor editor,JSONObject settings) {
        for (String key : SWITCHES) if (settings.opt(key) instanceof Boolean) editor.putBoolean(key,settings.optBoolean(key));
        for (String key : TIMES) {
            String time=settings.optString(key);
            if (time.matches("(?:[01]\\d|2[0-3]):[0-5]\\d")) editor.putString(key,time);
        }
        for (String key : STOPS) {
            JSONObject stop=settings.optJSONObject(key);
            if (stop==null) continue;
            String id=stop.optString("id"), name=stop.optString("name");
            if (id.isEmpty() && name.isEmpty() || id.length()<=160 && name.startsWith("Pardubice,"))
                editor.putString(key,id).putString(key+"Name",name);
        }
        double rate=settings.optDouble("speechRate");
        if (rate>=0.7 && rate<=1.4) editor.putFloat("speechRate",(float)rate);
        int walk=settings.optInt("walk",-1);
        if (walk>=0 && walk<=60) editor.putInt("walk",walk);
        String voice=settings.optString("voiceName");
        if (settings.has("voiceName") && voice.length()<=120) editor.putString("voiceName",voice);
        String town=settings.optString("briefTown");
        if (!town.isEmpty() && town.length()<=100) editor.putString("briefTown",town);
        String ski=settings.optString("skiUrl");
        if (settings.has("skiUrl") && ski.length()<=500 && (ski.isEmpty() || OnlineBrief.officialPage(ski))) editor.putString("skiUrl",ski);
    }
}
