package app.benedict.voice;

import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

final class HomeSync {
    private final SharedPreferences prefs;
    private long checkedAt;

    HomeSync(SharedPreferences prefs) { this.prefs=prefs; }

    static boolean valid(String url,String key) {
        return url.matches("https://script\\.google\\.com/macros/s/[\\w-]+/exec") && key.matches("[a-fA-F0-9]{64}");
    }

    static JSONObject request(String url,String key,JSONObject body) throws Exception {
        if (!valid(url,key)) throw new IllegalArgumentException("Invalid bridge URL or Home key");
        body.put("key",key);
        JSONObject result=new JSONObject(Network.online(url,body.toString(),"text/plain;charset=UTF-8",null,null));
        if (!result.optBoolean("ok")) throw new IllegalStateException(result.optString("error","Bridge unavailable"));
        return result;
    }

    synchronized boolean refresh(boolean force) throws Exception {
        String url=prefs.getString("homeBridge","");
        String key=prefs.getString("homeKey","");
        if (!valid(url,key)) return false;
        long now=System.currentTimeMillis();
        if (!force && now-checkedAt<90000) return true;
        checkedAt=now;
        JSONObject snapshot=request(url,key,new JSONObject().put("action","pull"));
        if (!url.equals(prefs.getString("homeBridge","")) || !key.equals(prefs.getString("homeKey",""))) return false;
        cache(prefs,snapshot);
        return true;
    }

    static void cache(SharedPreferences prefs,JSONObject snapshot) throws JSONException {
        JSONArray school=snapshot.getJSONArray("school");
        JSONArray tasks=snapshot.getJSONArray("tasks");
        prefs.edit().putString("syncedSchool",school.toString()).putString("syncedTasks",tasks.toString())
                .putLong("homeLast",System.currentTimeMillis()).apply();
    }

    boolean send(String title,String link) throws Exception {
        String url=prefs.getString("homeBridge","");
        String key=prefs.getString("homeKey","");
        if (!valid(url,key)) return false;
        request(url,key,new JSONObject().put("action","link").put("url",link).put("title",title));
        return true;
    }

    static JSONArray merge(JSONArray local,JSONArray remote) {
        Map<String,JSONObject> entries=new LinkedHashMap<>();
        for (JSONArray source : new JSONArray[]{local,remote}) {
            for (int i=0;i<source.length();i++) {
                JSONObject item=source.optJSONObject(i);
                if (item!=null && !item.optString("id").isEmpty()) entries.put(item.optString("id"),item);
            }
        }
        JSONArray result=new JSONArray();
        for (JSONObject entry : entries.values()) result.put(entry);
        return result;
    }
}
