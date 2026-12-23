package app.benedict.voice;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.net.*;
import java.nio.charset.StandardCharsets;

final class Network {
    private static final String AGENT = "BenedictVoice/1.0 (https://github.com/maxarthurtrott-sys/Benedict.app)";
    static final ZoneId PRAGUE = ZoneId.of("Europe/Prague");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    static final String STATION = "Pardubice,Hlavní nádraží";

    static String read(InputStream raw, int limit) throws IOException {
        try (InputStream input = raw; ByteArrayOutputStream data = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int count;
            while ((count = input.read(buf)) >= 0) {
                if (data.size() + count > limit) throw new IOException("Too much data");
                data.write(buf, 0, count);
            }
            return data.toString("UTF-8");
        }
    }

    private static String request(String address, JSONObject json) throws Exception {
        URL url = new URL(address);
        HttpURLConnection conn = (HttpURLConnection) (json == null ?
                url.openConnection() : url.openConnection(Proxy.NO_PROXY));
        conn.setRequestProperty("User-Agent", AGENT);
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(json == null ? 12000 : 45000);
        try {
            if (json != null) {
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type","application/json");
                conn.setDoOutput(true);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(json.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            if (conn.getResponseCode() != 200) throw new IOException("Provider unavailable");
            return read(conn.getInputStream(), 4000000);
        } finally { conn.disconnect(); }
    }

    private static String transit(String endpoint, String... params) throws Exception {
        StringBuilder url = new StringBuilder("https://api.transitous.org/api/v1/" + endpoint + "?");
        for (int i=0; i<params.length; i+=2) {
            if (i>0) url.append('&');
            url.append(params[i]).append('=').append(URLEncoder.encode(params[i+1],"UTF-8"));
        }
        return request(url.toString(),null);
    }

    static Map<String,String> search(String query) throws Exception {
        if (!query.toLowerCase(Locale.ROOT).startsWith("pardubice")) query = "Pardubice, " + query;
        JSONArray result = new JSONArray(transit("geocode","text",query,"type","STOP"));
        Map<String,String> stops = new LinkedHashMap<>();
        for (int i=0; i<result.length(); i++) {
            JSONObject stop = result.getJSONObject(i);
            String name = stop.optString("name");
            if (name.startsWith("Pardubice,") && stop.has("modes") && stop.getJSONArray("modes").toString().contains("\"BUS\"")) {
                stops.put(name,stop.getString("id"));
            }
        }
        return stops;
    }

    static String stamp(String raw) {
        ZonedDateTime date = Instant.parse(raw).atZone(PRAGUE);
        return (date.toLocalDate().equals(LocalDate.now(PRAGUE)) ? "" :
                date.format(DateTimeFormatter.ofPattern("EEE ",Locale.ENGLISH))) + date.format(CLOCK);
    }

    static List<String> board(JSONObject data, Instant now) throws Exception {
        List<String> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        JSONArray times = data.getJSONArray("stopTimes");
        for (int i=0; i<times.length() && result.size()<4; i++) {
            JSONObject t = times.getJSONObject(i), place = t.getJSONObject("place");
            String when = place.optString("departure","");
            if (when.isEmpty() || t.optBoolean("cancelled") || t.optBoolean("tripCancelled")
                    || place.optBoolean("cancelled") || "NOT_ALLOWED".equals(place.optString("pickupType"))
                    || "NOT_ALLOWED".equals(t.optString("pickupDropoffType"))
                    || !t.optString("agencyName").contains("Dopravní podnik města Pardubic")
                    || Instant.parse(when).isBefore(now) || !seen.add(t.optString("tripId") + when)) continue;
            result.add("Line " + t.optString("routeShortName",t.optString("displayName")) + " to " +
                    shortName(t.optString("headsign")) + (t.optBoolean("realTime") ? ", estimated " : ", scheduled ") + stamp(when) + ".");
        }
        return result;
    }

    static String shortName(String name) { return name.replaceFirst("^Pardubice,","").replace(",",", "); }

    // MOTIS accepts whole-second UTC timestamps. Nanosecond fractions can return the wrong service day.
    static String timestamp(Instant time) { return Instant.ofEpochSecond(time.getEpochSecond()).toString(); }

    static List<String> departures(String id, String name) throws Exception {
        if (id.isEmpty()) id = search(name).get(name);
        if (id == null) throw new IOException("Select this stop again");
        String raw = transit("stoptimes", "stopId",id,"n","36","time", timestamp(Instant.now()));
        return board(new JSONObject(raw),Instant.now());
    }

    static List<String> journeys(JSONObject data, Instant earliest, int walk) throws Exception {
        List<String> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        JSONArray routes = data.getJSONArray("itineraries");
        for (int i=0; i<routes.length() && result.size()<4; i++) {
            JSONObject route = routes.getJSONObject(i);
            Instant start = Instant.parse(route.getString("startTime"));
            if (start.isBefore(earliest)) continue;
            JSONArray legs = route.getJSONArray("legs");
            List<String> buses = new ArrayList<>();
            String key = "";
            for (int j=0; j<legs.length(); j++) {
                JSONObject leg = legs.getJSONObject(j);
                if (leg.optString("mode").equals("WALK")) continue;
                if (leg.optBoolean("cancelled") || !leg.optString("mode").equals("BUS")) {
                    buses.clear(); break;
                }
                if (buses.isEmpty()) key = leg.optString("tripId") + leg.getString("startTime");
                buses.add((buses.isEmpty() ? "Line " : "Change to line ") +
                        leg.optString("routeShortName",leg.optString("displayName")) + " from " +
                        shortName(leg.getJSONObject("from").getString("name")) +
                        (leg.optBoolean("realTime") ? ", estimated " : ", scheduled ") + stamp(leg.getString("startTime")) + ".");
            }
            if (buses.isEmpty() || !seen.add(key)) continue;
            result.add(String.join(" ",buses) + " Leave at " + stamp(start.minusSeconds(walk*60L).toString())
                    + ". Arrive at " + stamp(route.getString("endTime")) + ".");
        }
        return result;
    }

    static List<String> route(String from, String to, int walk) throws Exception {
        Instant earliest = Instant.now().plusSeconds(walk*60L);
        return journeys(new JSONObject(transit("plan","fromPlace",from,"toPlace",to,
                "time",timestamp(earliest),"transitModes","BUS","numItineraries","4")),earliest,walk);
    }

    static boolean privateIP(String host) {
        if (!host.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) return false;
        String[] parts = host.split("\\.");
        for (String part : parts) if (Integer.parseInt(part)>255 || part.matches("0[0-9]+")) return false;
        return parts[0].equals("10") || host.startsWith("192.168.") ||
                (parts[0].equals("172") && Integer.parseInt(parts[1])>=16 && Integer.parseInt(parts[1])<=31);
    }

    static boolean installed(String host,String model) throws Exception {
        if (!privateIP(host) || !model.matches("[a-zA-Z0-9][a-zA-Z0-9:/._-]{0,119}") || model.endsWith("cloud")) return false;
        // A non-null body is only used for chat. The discovery request contains no user data.
        JSONArray models = new JSONObject(request("http://"+host+":11434/api/tags",null)).getJSONArray("models");
        for (int i=0;i<models.length();i++) {
            JSONObject item = models.getJSONObject(i);
            if (item.has("remote_host") || item.has("remote_model")) continue;
            String name = item.getString("name");
            if (name.equals(model) || name.equals(model+":latest")) return true;
        }
        return false;
    }

    static String chat(String host,String model,String query) throws Exception {
        if (!privateIP(host)) throw new IOException();
        JSONObject prompt = new JSONObject().put("model",model).put("stream",false).put("prompt",query)
                .put("system","You are Benedict, a voice assistant. Answer in two short sentences. You cannot see accounts, look up live facts or perform actions.")
                .put("options",new JSONObject().put("num_predict",130));
        return new JSONObject(request("http://"+host+":11434/api/generate",prompt)).getString("response").trim();
    }
}
