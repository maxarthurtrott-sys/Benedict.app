package app.benedict.voice;
import static android.media.AudioDeviceInfo.*;
import java.time.*;
import java.util.*;
import org.json.*;

public final class VoiceChecks {
    public static void main(String[] args) throws Exception {
        assert MicRoute.accepts(MicRoute.AUTO,TYPE_BUILTIN_MIC);
        assert MicRoute.accepts(MicRoute.PHONE,TYPE_BUILTIN_MIC);
        assert !MicRoute.accepts(MicRoute.PHONE,TYPE_BLUETOOTH_SCO);
        assert MicRoute.accepts(MicRoute.BLUETOOTH,TYPE_BLUETOOTH_SCO);
        assert MicRoute.accepts(MicRoute.BLUETOOTH,TYPE_BLE_HEADSET);
        assert !MicRoute.accepts(MicRoute.BLUETOOTH,TYPE_BLUETOOTH_A2DP);
        assert !MicRoute.accepts(MicRoute.BLUETOOTH,TYPE_BUILTIN_MIC);
        assert !MicRoute.accepts(MicRoute.BLUETOOTH,TYPE_UNKNOWN);
        assert MicRoute.accepts(MicRoute.WIRED,TYPE_USB_HEADSET);
        assert MicRoute.accepts(MicRoute.WIRED,TYPE_WIRED_HEADSET);
        assert !MicRoute.accepts(MicRoute.WIRED,TYPE_BUILTIN_MIC);
        assert Assistant.heard("quiet conversation",false)==null;
        assert Assistant.heard("hey benedict",false).equals("");
        assert Assistant.heard("hey benedict when is my bus",false).equals("when is my bus");
        assert Assistant.heard("what about the next one",true).equals("what about the next one");
        assert Assistant.minutes("set a timer for five minutes")==5;
        assert Assistant.minutes("a minute")==1;
        assert Network.privateIP("192.168.1.5");
        assert !Network.privateIP("192.168.1.5:11434");
        assert !Network.privateIP("8.8.8.8");
        assert !Network.privateIP("10.0.0.256");
        String timestamp="2026-03-19T13:00:00Z";
        Instant now=Instant.parse(timestamp);
        assert Network.timestamp(now.plusNanos(513334091)).equals(timestamp);
        JSONObject stop=new JSONObject().put("departure",timestamp);
        JSONObject departure=new JSONObject().put("tripId","id").put("place",stop)
                .put("agencyName","Dopravní podnik města Pardubic a.s.")
                .put("headsign","Pardubice,Hůrka").put("routeShortName","9");
        JSONObject data=new JSONObject().put("stopTimes",new JSONArray().put(departure).put(departure));
        List<String> board=Network.board(data,now);
        assert board.size()==1 && board.get(0).contains("Hůrka, scheduled") && board.get(0).contains("14:00");
        assert Network.board(data,now.plusSeconds(5)).isEmpty();
        departure.put("tripCancelled",true);
        assert Network.board(data,now).isEmpty();
        JSONObject leg=new JSONObject().put("mode","BUS").put("from",new JSONObject().put("name","Pardubice,A"))
                .put("startTime",timestamp).put("routeShortName","4");
        JSONObject plan=new JSONObject().put("itineraries",new JSONArray().put(
                new JSONObject().put("startTime",timestamp).put("endTime","2026-03-19T13:30:00Z")
                .put("legs",new JSONArray().put(leg))));
        assert Network.journeys(plan,now,5).get(0).contains("13:55");
        leg.put("cancelled",true);
        assert Network.journeys(plan,now,5).isEmpty();
        System.out.println("Microphone, wake phrase, timer, Pi address, departures and routing checks passed.");
        if (args.length>0 && args[0].equals("--online")) {
            Map<String,String> from=Network.search("Hlavní nádraží"),to=Network.search("Masarykovo nám.");
            String station=from.get(Network.STATION);
            String square=to.get("Pardubice,Masarykovo nám.");
            if(station==null || square==null) throw new AssertionError("Missing Pardubice stop");
            System.out.println(Network.departures(station,Network.STATION));
            System.out.println(Network.route(station,square,5));
        }
    }
}
