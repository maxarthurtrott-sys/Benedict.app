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

    private volatile boolean listening, voiceReady;
    private volatile JSONArray voices=new JSONArray();

    void deviceStatus(boolean listening,boolean voiceReady,JSONArray catalog) {
        this.listening=listening;
        this.voiceReady=voiceReady;
        this.voices=catalog;
    }

    private JSONArray pending() throws JSONException {
        return new JSONArray(prefs.getString("homePendingItems","[]"));
    }

    static void keepUnsentItems(SharedPreferences prefs) throws JSONException {
        JSONArray pending=new JSONArray(prefs.getString("homePendingItems","[]"));
        SharedPreferences.Editor editor=prefs.edit();
        for (String list : new String[]{"school","tasks"}) {
            JSONArray local=new JSONArray(prefs.getString(list,"[]"));
            editor.putString(list,applyChanges(local,pending,list).toString());
        }
        editor.remove("homePendingItems").remove("homePendingSettings").apply();
    }

    boolean paired() {
        return valid(prefs.getString("homeBridge",""),prefs.getString("homeKey",""));
    }

    synchronized void queue(String list,JSONObject item,boolean done) throws JSONException {
        JSONArray queue=pending();
        if (queue.length()>=100) throw new IllegalStateException("The voice queue is full. Open Benedict on your main phone to sync.");
        queue.put(new JSONObject().put("id",UUID.randomUUID().toString()).put("list",list)
                .put("item",item).put("done",done));
        prefs.edit().putString("homePendingItems",queue.toString()).apply();
        checkedAt=0;
    }

    synchronized void configure(JSONObject changes) throws JSONException {
        JSONObject patch=new JSONObject(prefs.getString("homePendingSettings","{}"));
        Iterator<String> keys=changes.keys();
        while (keys.hasNext()) {
            String key=keys.next();
            patch.put(key,changes.get(key));
        }
        SharedPreferences.Editor editor=prefs.edit();
        HomeControls.apply(editor,changes);
        if (paired()) editor.putString("homePendingSettings",patch.toString());
        editor.apply();
        checkedAt=0;
    }

    synchronized JSONArray items(String list) throws JSONException {
        return applyChanges(new JSONArray(prefs.getString(list.equals("school")?"syncedSchool":"syncedTasks","[]")),pending(),list);
    }

    synchronized boolean contains(String list,String id) throws JSONException {
        JSONArray entries=items(list);
        for (int i=0;i<entries.length();i++) if (id.equals(entries.getJSONObject(i).optString("id"))) return true;
        return false;
    }

    synchronized boolean refresh(boolean force) throws Exception {
        String url=prefs.getString("homeBridge","");
        String key=prefs.getString("homeKey","");
        if (!valid(url,key)) return false;
        long now=System.currentTimeMillis();
        if (!force && now-checkedAt<60000) return true;
        checkedAt=now;
        JSONObject snapshot;
        JSONObject patch=new JSONObject(prefs.getString("homePendingSettings","{}"));
        try {
            snapshot=request(url,key,new JSONObject().put("action","device").put("current",HomeControls.current(prefs))
                    .put("settings",patch).put("changes",pending()).put("voices",voices)
                    .put("listening",listening).put("voiceReady",voiceReady)
                    .put("appliedSettingsRevision",prefs.getLong("homeControlsRevision",0)));
        } catch (IllegalStateException oldBridge) {
            if (!"Unknown action".equals(oldBridge.getMessage())) throw oldBridge;
            snapshot=request(url,key,new JSONObject().put("action","pull"));
        }
        if (!url.equals(prefs.getString("homeBridge","")) || !key.equals(prefs.getString("homeKey",""))) return false;
        SharedPreferences.Editor editor=prefs.edit();
        cache(editor,snapshot);
        if (snapshot.optInt("protocol")>=2 && snapshot.has("received")) {
            Set<String> received=new HashSet<>();
            JSONArray receipt=snapshot.getJSONArray("received");
            for (int i=0;i<receipt.length();i++) received.add(receipt.getString(i));
            JSONArray local=pending(), kept=new JSONArray();
            for (int i=0;i<local.length();i++) if (!received.contains(local.getJSONObject(i).getString("id"))) kept.put(local.getJSONObject(i));
            editor.putString("homePendingItems",kept.toString()).remove("homePendingSettings");
            long revision=snapshot.optLong("settingsRevision");
            if (revision!=prefs.getLong("homeControlsRevision",-1)
                    || !url.equals(prefs.getString("homeControlsBridge","")) || patch.length()>0) {
                JSONObject settings=snapshot.optJSONObject("settings");
                if (settings!=null) HomeControls.apply(editor,settings);
                editor.putLong("homeControlsRevision",revision).putString("homeControlsBridge",url);
            }
        }
        editor.apply();
        return true;
    }

    static void cache(SharedPreferences prefs,JSONObject snapshot) throws JSONException {
        SharedPreferences.Editor editor=prefs.edit();
        cache(editor,snapshot);
        editor.apply();
    }

    private static void cache(SharedPreferences.Editor editor,JSONObject snapshot) throws JSONException {
        JSONArray pending=snapshot.optJSONArray("pending");
        JSONArray school=applyChanges(snapshot.getJSONArray("school"),pending,"school");
        JSONArray tasks=applyChanges(snapshot.getJSONArray("tasks"),pending,"tasks");
        editor.putString("syncedSchool",school.toString()).putString("syncedTasks",tasks.toString())
                .putInt("homeProtocol",snapshot.optInt("protocol",1)).putLong("homeLast",System.currentTimeMillis());
    }

    static JSONArray applyChanges(JSONArray source,JSONArray changes,String list) throws JSONException {
        if (changes==null || changes.length()==0) return source;
        Map<String,JSONObject> entries=new LinkedHashMap<>();
        for (int i=0;i<source.length();i++) {
            JSONObject item=source.getJSONObject(i);
            entries.put(item.getString("id"),item);
        }
        for (int i=0;i<changes.length();i++) {
            JSONObject change=changes.getJSONObject(i);
            if (!list.equals(change.optString("list"))) continue;
            JSONObject item=change.getJSONObject("item");
            String id=item.getString("id");
            if (change.optBoolean("done")) {
                JSONObject previous=entries.get(id);
                if (previous!=null) {
                    if ("school".equals(list)) entries.remove(id);
                    else entries.put(id,new JSONObject(previous.toString()).put("done",true));
                }
            } else if (!entries.containsKey(id)) entries.put(id,item);
        }
        JSONArray result=new JSONArray();
        for (JSONObject entry : entries.values()) result.put(entry);
        return result;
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
