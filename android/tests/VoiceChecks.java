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
        timer("set a timer for five minutes",300000);
        timer("add a timer and half a minute",30000);
        timer("start a timer for forty seconds",40000);
        timer("put on a timer for one and a half hours",5400000);
        timer("start a countdown for two hours and thirty-five minutes",9300000);
        timer("set a timer for one hundred and twenty seconds",120000);
        timer("set a timer for a minute and a half",90000);
        timer("please start a quarter of an hour timer",900000);
        timer("set a timer for 1:15",75000);
        timer("set a timer for 1:20:45",4845000);
        timer("start timer for 2h30m15s",9015000);
        timer("set a timer for 0.75 minutes",45000);
        timer("set a timer for one point five minutes",90000);
        timer("timer for three quarters of an hour",2700000);
        timer("timer for 1 1/2 minutes",90000);
        assert TimerDuration.command("add a timer").isEmpty();
        assert CalendarWrite.datedIntent("add a timer workshop next Friday");
        assert TimerDuration.command("how much time is left on the timer")==null;
        assert TimerDuration.status("how much time is left on the timer");
        assert TimerDuration.cancel("stop the timer");
        assert TimerDuration.millis("five minutes, and ten seconds")==310000;
        assert TimerDuration.millis("0 seconds")==0;
        assert TimerDuration.millis("-3 minutes")==0;
        assert TimerDuration.millis("1:99")==0;
        assert TimerDuration.millis("999999999999999999 days")==0;
        assert TimerDuration.millis("five minutes tomorrow")==0;
        assert Assistant.greeting(LocalTime.of(9,0)).equals("Good morning, Max.");
        assert Assistant.greeting(LocalTime.of(19,0)).equals("Good evening, Max.");
        assert Assistant.farewell("Good buy.");
        assert Conversation.agrees("Okay.");
        assert Conversation.agrees("yes, please");
        assert Conversation.agrees("oukey");
        assert Conversation.agrees("sounds good");
        assert !Conversation.agrees("okay but make it seven");
        assert Conversation.request("Could you please put Dinner with Dad on my calendar, please?")
                .equals("put Dinner with Dad on my calendar");
        assert Conversation.thanks("thanks thats all");
        assert Conversation.thanks("thank you, benedict");
        assert Conversation.close("Thanks, that's all.");
        assert !Conversation.close("thanks for the bus, when is the next one");
        assert Conversation.interrupt("stop");
        assert Conversation.interrupt("Wait!");
        assert Conversation.interrupt("stop and wait");
        assert Conversation.alarmSpeech("coffee");
        assert Conversation.alarmSpeech("good morning");
        assert !Conversation.alarmSpeech("");
        assert !Conversation.alarmSpeech("[unk]");
        assert !Conversation.alarmSpeech("[unk] ...");
        assert !Conversation.interrupt("next stop");
        assert !Conversation.interrupt("please wait at the stop");
        assert Conversation.interrupt("hey benedict stop alarm");
        assert !Conversation.interrupt("the alarm will stop");
        assert Conversation.recommendationType("what are your top book recommendations").equals("books");
        assert Conversation.recommendationType("what is a good family movie for christmas").equals("christmas");
        assert Conversation.recommendation("christmas",0).contains("Arthur Christmas");
        assert !Conversation.recommendation("books",1).equals(Conversation.recommendation("books",0));
        TransitQuestion next=TransitQuestion.parse("what time is the next bus to town");
        assert next.destination.equals("town") && !next.arrival;
        TransitQuestion arrive=TransitQuestion.parse("what time can i be in town");
        assert arrive.destination.equals("town") && arrive.arrival;
        TransitQuestion line=TransitQuestion.parse("when is the next line 15 to palackeho from home");
        assert line.line.equals("15") && line.destination.equals("town") && line.origin.equals("home");
        TransitQuestion reach=TransitQuestion.parse("what time does the 15 reach palackeho");
        assert reach.arrival && reach.line.equals("15") && reach.destination.equals("town");
        assert TransitQuestion.parse("when is the next bus")==null;
        assert TransitQuestion.parse("bus departures")==null;
        assert TransitQuestion.matchStop("palackeho",Collections.singletonMap(TransitQuestion.TOWN,"town")).equals(TransitQuestion.TOWN);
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
        String townArrive=Network.journeys(plan,now,5,TransitQuestion.TOWN,true,"4").get(0);
        assert townArrive.startsWith("You could be at Palackého at ") && townArrive.contains("14:30");
        assert townArrive.contains("Line 4");
        assert Network.journeys(plan,now,5,TransitQuestion.TOWN,true,"15").isEmpty();
        leg.put("cancelled",true);
        assert Network.journeys(plan,now,5).isEmpty();
        System.out.println("Microphone, wake phrase, timer, Pi address, departures and routing checks passed.");
        if (args.length>0 && args[0].equals("--online")) {
            Map<String,String> from=Network.search("Hlavní nádraží"),to=Network.search("Masarykovo nám.");
            String station=from.get(Network.STATION);
            String square=to.get("Pardubice,Masarykovo nám.");
            if(station==null || square==null) throw new AssertionError("Missing Pardubice stop");
            System.out.println(Network.departures(station,Network.STATION));
            String centre=Network.search(TransitQuestion.TOWN).get(TransitQuestion.TOWN);
            if(centre==null) throw new AssertionError("Missing Pardubice town stop");
            System.out.println(Network.route(station,centre,0,TransitQuestion.TOWN,true,""));
            System.out.println(Network.departures(centre,TransitQuestion.TOWN));
            System.out.println(Network.route(station,square,5));
        }
    }
    private static void timer(String phrase,long millis) {
        String duration=TimerDuration.command(phrase);
        assert duration!=null && TimerDuration.millis(duration)==millis : phrase+" -> "+duration+
                " ("+(duration==null?"not recognized":TimerDuration.millis(duration))+")";
    }
}
