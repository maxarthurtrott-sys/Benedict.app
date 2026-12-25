package app.benedict.voice;

import android.content.SharedPreferences;
import android.text.Html;
import android.util.Xml;
import org.json.*;
import org.xmlpull.v1.XmlPullParser;
import java.io.StringReader;
import java.net.URI;
import java.util.Locale;
import java.util.regex.*;

final class OnlineBrief {
    static final class Result {
        final String text, title, url;
        Result(String text,String title,String url) { this.text=text; this.title=title; this.url=url; }
    }

    private final SharedPreferences prefs;
    private static final String NEWS="https://feeds.bbci.co.uk/news/rss.xml";
    OnlineBrief(SharedPreferences prefs) { this.prefs=prefs; }

    private static JSONObject place(String name) throws Exception {
        JSONArray places=Network.json("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&name="+
                Network.encode(name)).optJSONArray("results");
        if (places==null || places.length()==0) throw new IllegalArgumentException("Place not found");
        return places.getJSONObject(0);
    }

    private static String point(JSONObject place) throws JSONException {
        return place.getDouble("longitude")+","+place.getDouble("latitude");
    }

    private String town() { return prefs.getString("briefTown","Pardubice"); }

    private static String weatherCode(int code) {
        if (code==0) return "clear";
        if (code<=3) return "cloudy";
        if (code<=48) return "foggy";
        if (code>=95) return "thunderstorms";
        if (code>=71 && code<=77 || code>=85 && code<=86) return "snow";
        return "rain or showers";
    }

    Result weather(boolean tomorrow) throws Exception {
        JSONObject location=place(town());
        String url="https://api.open-meteo.com/v1/forecast?latitude="+location.getDouble("latitude")+
                "&longitude="+location.getDouble("longitude")+
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=2";
        JSONObject daily=Network.json(url).getJSONObject("daily");
        int d=tomorrow?1:0;
        String rain=daily.getJSONArray("precipitation_probability_max").isNull(d) ? "" :
                ", with up to a "+daily.getJSONArray("precipitation_probability_max").getInt(d)+" percent chance of precipitation";
        String report=location.getString("name")+(tomorrow?" tomorrow":" today")+", "+
                weatherCode(daily.getJSONArray("weather_code").getInt(d))+
                ", from "+Math.round(daily.getJSONArray("temperature_2m_min").getDouble(d))+
                " to "+Math.round(daily.getJSONArray("temperature_2m_max").getDouble(d))+" degrees Celsius"+rain+".";
        return new Result(report,"Weather from Open-Meteo","https://open-meteo.com/");
    }

    static Result headlines() throws Exception {
        String rss=Network.online(NEWS,null,null,null,null);
        XmlPullParser xml=Xml.newPullParser();
        xml.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false);
        xml.setInput(new StringReader(rss));
        StringBuilder headlines=new StringBuilder("BBC News headlines. ");
        int count=0;
        boolean item=false;
        while (xml.next()!=XmlPullParser.END_DOCUMENT && count<3) {
            if (xml.getEventType()==XmlPullParser.START_TAG) {
                if ("item".equals(xml.getName())) item=true;
                if (item && "title".equals(xml.getName())) { headlines.append(xml.nextText().trim()).append(". "); count++; }
            } else if (xml.getEventType()==XmlPullParser.END_TAG && "item".equals(xml.getName())) item=false;
        }
        if (count==0) throw new IllegalStateException("Headlines unavailable");
        return new Result(headlines.toString().trim(),"BBC News","https://www.bbc.com/news");
    }

    Result distance(String target) throws Exception {
        JSONObject origin=place(town()), destination=place(target);
        JSONObject data=Network.json("https://routing.openstreetmap.de/routed-car/route/v1/driving/"+
                point(origin)+";"+point(destination)+"?overview=false&steps=false");
        JSONObject route=data.getJSONArray("routes").getJSONObject(0);
        long km=Math.round(route.getDouble("distance")/1000);
        long minutes=Math.round(route.getDouble("duration")/60);
        String url="https://www.google.com/maps/dir/?api=1&origin="+Network.encode(origin.getString("name"))+
                "&destination="+destination.getDouble("latitude")+","+destination.getDouble("longitude")+"&travelmode=driving";
        return new Result("From "+origin.getString("name")+" to "+destination.getString("name")+
                ", "+destination.optString("country")+", about "+km+" kilometers and "+minutes+
                " minutes by car. The estimate does not include live traffic.","Driving directions",url);
    }

    private static String plain(String html) {
        return Html.fromHtml(html,Html.FROM_HTML_MODE_COMPACT).toString().replaceAll("\\s+"," ").trim();
    }

    static boolean officialPage(String link) {
        try {
            URI uri=URI.create(link);
            String host=uri.getHost();
            return "https".equals(uri.getScheme()) && uri.getPort()==-1 && uri.getUserInfo()==null &&
                    host!=null && host.matches("(?i)[a-z0-9.-]+\\.[a-z]{2,63}") &&
                    !host.toLowerCase(Locale.ROOT).endsWith(".local");
        } catch (IllegalArgumentException invalid) { return false; }
    }

    Result skiStatus() throws Exception {
        String url=prefs.getString("skiUrl","");
        if (url.isEmpty()) return new Result("Set an official ski report in Settings so I can check the resort’s own site.","","");
        if (!officialPage(url)) throw new IllegalArgumentException("Invalid resort page");
        String html=Network.online(url,null,null,null,null)
                .replaceAll("(?is)<(script|style|template|noscript)\\b[^>]*>.*?</\\1>","");
        String visible=plain(html);
        Matcher status=Pattern.compile("(?i)(?:\\b\\d+\\s*(?:out of|/|of)\\s*\\d+\\s+(?:lifts|runs|slopes)\\s+(?:are\\s+)?(?:open|running|closed)\\b|\\b(?:all|no|some) (?:ski )?(?:lifts|runs|slopes) (?:are )?(?:open|closed|running)\\b|\\b(?:the )?(?:ski resort|ski area|ski lifts|lifts|slopes) (?:is|are) (?:currently |today |now )?(?:open|closed|running)\\b)").matcher(visible);
        String domain=URI.create(url).getHost();
        String wording=status.find() ? "The resort page at "+domain+" says “"+status.group()+".” Check the report date on that page." :
                "I checked "+domain+" and couldn’t verify the lift status from the text. Open the official report to check.";
        if (status.find()) wording="The official page shows more than one status. Check the report for individual lifts and its update time.";
        return new Result(wording,"Official ski conditions",url);
    }

    Result search(String query) throws Exception {
        String fallback="https://www.google.com/search?q="+Network.encode(query);
        String key=prefs.getString("searchKey","");
        if (key.isEmpty()) return new Result("Open these web results to check. Add a Brave Search key for spoken results.","Web search",fallback);
        String address="https://api.search.brave.com/res/v1/web/search?count=4&safesearch=moderate&q="+Network.encode(query);
        JSONObject web=new JSONObject(Network.online(address,null,null,"X-Subscription-Token",key)).optJSONObject("web");
        JSONArray results=web==null ? null : web.optJSONArray("results");
        if (results!=null) {
            for (int i=0;i<results.length();i++) {
                JSONObject result=results.getJSONObject(i);
                String url=result.optString("url");
                if (!officialPage(url)) continue;
                String title=plain(result.optString("title")), description=plain(result.optString("description"));
                String source=URI.create(url).getHost();
                return new Result("A web result from "+source+". "+title+". "+
                        description.substring(0,Math.min(description.length(),360)),title,url);
            }
        }
        return new Result("I didn’t find a result I could read. Try these search results.","Web search",fallback);
    }
}
