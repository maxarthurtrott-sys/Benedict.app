package app.benedict.voice;

import android.content.SharedPreferences;
import android.text.Html;
import org.json.*;
import java.util.UUID;
import java.time.*;

final class Teams {
    private static final String LOGIN="https://login.microsoftonline.com/organizations/oauth2/v2.0/";
    private static final String SCOPE="https://graph.microsoft.com/EduAssignments.ReadBasic offline_access";
    private static final String GRAPH="https://graph.microsoft.com/v1.0/education/me/assignments";

    private final SharedPreferences prefs;
    private long checkedAt;

    Teams(SharedPreferences prefs) { this.prefs=prefs; }

    static JSONObject start(String client) throws Exception {
        UUID.fromString(client);
        JSONObject code=oauth("devicecode","client_id="+client+"&scope="+Network.encode(SCOPE));
        if (!code.has("device_code")) throw new IllegalStateException("Microsoft could not start sign-in");
        return code;
    }

    private static JSONObject oauth(String path,String form) throws Exception {
        return new JSONObject(Network.online(LOGIN+path,form,"application/x-www-form-urlencoded",null,null));
    }

    static JSONObject poll(String client,JSONObject code) throws Exception {
        return oauth("token","client_id="+client+
                "&grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Adevice_code&device_code="+
                Network.encode(code.getString("device_code")));
    }

    static JSONArray assignments(String token,ZoneId zone) throws Exception {
        Instant now=Instant.ofEpochSecond(Instant.now().getEpochSecond());
        String url=GRAPH+"?$top=50&$select=id,displayName,dueDateTime,status,instructions,webUrl"+
                "&$orderby=dueDateTime%20asc&$filter="+Network.encode("dueDateTime ge "+now.minus(Duration.ofDays(7))+
                        " and dueDateTime le "+now.plus(Duration.ofDays(30)));
        JSONArray items=new JSONArray();
        for (int page=0;page<4 && !url.isEmpty();page++) {
            if (!url.startsWith(GRAPH+"?")) throw new IllegalStateException("Unexpected Microsoft Graph link");
            JSONObject result=new JSONObject(Network.online(url,null,null,"Authorization","Bearer "+token));
            JSONArray data=result.getJSONArray("value");
            for (int i=0;i<data.length();i++) {
                JSONObject item=data.getJSONObject(i);
                String title=item.optString("displayName").trim();
                String when=item.optString("dueDateTime");
                String status=item.optString("status");
                if (title.isEmpty() || when.isEmpty() || "draft".equals(status) || "inactive".equals(status)) continue;
                JSONObject instructions=item.optJSONObject("instructions");
                String notes=instructions==null ? "" : instructions.optString("content");
                if (instructions!=null && "html".equalsIgnoreCase(instructions.optString("contentType")))
                    notes=Html.fromHtml(notes,Html.FROM_HTML_MODE_COMPACT).toString();
                items.put(new JSONObject().put("id","teams:"+item.getString("id"))
                        .put("title",title+" from Teams").put("type","assignment")
                        .put("date",Instant.parse(when).atZone(zone).toLocalDate().toString())
                        .put("notes",notes.substring(0,Math.min(20000,notes.length()))));
            }
            url=result.optString("@odata.nextLink");
        }
        return items;
    }

    synchronized boolean refresh(boolean force) throws Exception {
        String client=prefs.getString("teamsClient","");
        String refresh=prefs.getString("teamsRefresh","");
        if (client.isEmpty() || refresh.isEmpty()) return false;
        long now=System.currentTimeMillis();
        if (!force && now-checkedAt<1200000) return true;
        checkedAt=now;
        JSONObject token=oauth("token","client_id="+client+"&grant_type=refresh_token&refresh_token="+Network.encode(refresh));
        String access=token.optString("access_token");
        if (access.isEmpty()) throw new IllegalStateException("Reconnect Teams in Settings.");
        JSONArray list=assignments(access,ZoneId.systemDefault());
        if (!refresh.equals(prefs.getString("teamsRefresh",""))) return false;
        prefs.edit().putString("teamsItems",list.toString()).putString("teamsRefresh",token.optString("refresh_token",refresh))
                .putLong("teamsLast",System.currentTimeMillis()).apply();
        return true;
    }
}
