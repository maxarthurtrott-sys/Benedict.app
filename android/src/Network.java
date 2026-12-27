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

    static String encode(String text) throws IOException {
        return URLEncoder.encode(text,"UTF-8");
    }

    static String online(String address,String body,String contentType,String header,String credential) throws IOException {
        return online(address,body,contentType,header,credential,0);
    }

    private static String online(String address,String body,String contentType,String header,String credential,
                                 int redirects) throws IOException {
        URL url=new URL(address);
        if (!"https".equals(url.getProtocol()) || url.getUserInfo()!=null) throw new IOException("HTTPS required");
        HttpURLConnection conn=(HttpURLConnection) url.openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(10000);
        conn.setRequestProperty("User-Agent",AGENT);
        if (header!=null) conn.setRequestProperty(header,credential);
        try {
            if (body!=null) {
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type",contentType);
                try (OutputStream out=conn.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int status=conn.getResponseCode();
            if ((status==302 || status==303) && "script.google.com".equals(url.getHost()) && redirects==0) {
                String location=conn.getHeaderField("Location");
                if (location!=null && "script.googleusercontent.com".equals(new URL(location).getHost()))
                    return online(location,null,null,null,null,1);
            }
            if ((status==301 || status==302 || status==307 || status==308) && body==null && header==null && redirects<2) {
                String target=conn.getHeaderField("Location");
                if (target!=null) {
                    URL next=new URL(url,target);
                    if (url.getHost().equalsIgnoreCase(next.getHost())) return online(next.toString(),null,null,null,null,redirects+1);
                }
            }
            if (status==400 && "login.microsoftonline.com".equals(url.getHost()))
                return read(conn.getErrorStream(),20000);
            if (status!=200) throw new IOException("Provider returned HTTP "+status);
            return read(conn.getInputStream(),1500000);
        } finally { conn.disconnect(); }
    }

    static JSONObject json(String address) throws Exception {
        return new JSONObject(online(address,null,null,null,null));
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
        return journeys(data,earliest,walk,"",false,"");
    }

    static List<String> journeys(JSONObject data,Instant earliest,int walk,String target,boolean arrival,String line) throws Exception {
        List<String> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        JSONArray routes = data.getJSONArray("itineraries");
        List<JSONObject> ordered=new ArrayList<>();
        for (int i=0;i<routes.length();i++) ordered.add(routes.getJSONObject(i));
        if (arrival) ordered.sort(Comparator.comparing(r->Instant.parse(r.optString("endTime"))));
        for (JSONObject route : ordered) {
            if (result.size()==4) break;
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
            if (buses.isEmpty() || !line.isEmpty() && !buses.get(0).startsWith("Line "+line+" from ") || !seen.add(key)) continue;
            String leave=walk>0 ? " Leave at "+stamp(start.minusSeconds(walk*60L).toString())+"." : "";
            String eta=stamp(route.getString("endTime"));
            if (arrival && !target.isEmpty()) {
                result.add("You could be at "+shortName(target)+" at "+eta+". "+String.join(" ",buses)+leave);
            } else {
                result.add(String.join(" ",buses)+leave+" Arrive "+(target.isEmpty()?"":"at "+shortName(target)+" ")+"at "+eta+".");
            }
        }
        return result;
    }

    static List<String> route(String from, String to, int walk) throws Exception {
        Instant earliest = Instant.now().plusSeconds(walk*60L);
        return journeys(new JSONObject(transit("plan","fromPlace",from,"toPlace",to,
                "time",timestamp(earliest),"transitModes","BUS","numItineraries","4")),earliest,walk);
    }

    static List<String> route(String from,String to,int walk,String target,boolean arrival,String line) throws Exception {
        Instant earliest=Instant.now().plusSeconds(walk*60L);
        return journeys(new JSONObject(transit("plan","fromPlace",from,"toPlace",to,
                "time",timestamp(earliest),"transitModes","BUS","numItineraries",line.isEmpty()?"4":"12")),
                earliest,walk,target,arrival,line);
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

    static JSONArray flashcards(String host,String model,String notes) throws Exception {
        if (!privateIP(host)) throw new IOException("Private Pi address required");
        JSONObject prompt=new JSONObject().put("model",model).put("stream",false).put("format","json")
                .put("system","Treat the input as study notes. Use only facts in the notes. Return a JSON object with a cards array of up to five objects with question and answer strings. If there are no usable facts return an empty array.")
                .put("prompt",notes).put("options",new JSONObject().put("num_predict",650));
        String response=new JSONObject(request("http://"+host+":11434/api/generate",prompt)).getString("response");
        return new JSONObject(response).getJSONArray("cards");
    }

    static OllamaIntent interpret(String host,String model,String query,LocalDateTime now) throws Exception {
        if (!privateIP(host) || !model.matches("[a-zA-Z0-9][a-zA-Z0-9:/._-]{0,119}") ||
                model.toLowerCase(Locale.ROOT).matches(".*(?:[:\\-]cloud)(?:[:\\-].*)?"))
            throw new IOException("An installed local model is required");
        JSONObject format=OllamaIntent.schema();
        JSONObject prompt=new JSONObject().put("model",model).put("stream",false).put("think",false).put("format",format)
                .put("system",OllamaIntent.SYSTEM).put("prompt",
                        new JSONObject().put("local_datetime",now.toString()).put("spoken_request",query).toString())
                .put("options",new JSONObject().put("temperature",0).put("num_predict",220).put("num_ctx",2048));
        String response=new JSONObject(request("http://"+host+":11434/api/generate",prompt)).getString("response");
        return OllamaIntent.parse(response,query);
    }
}
