package app.benedict.voice;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.regex.*;

final class TransitQuestion {
    static final String TOWN="Pardubice,Palackého";
    private static final Pattern ARRIVAL=Pattern.compile("^(?:(?:by )?what time|when|how soon) (?:can|could|will|would|do) i (?:get|be|get to|arrive|reach)(?: (?:to|in|at))? (.+)$");
    private static final Pattern LINE_ARRIVAL=Pattern.compile("^(?:what time|when) (?:does|will) (?:the )?(?:next )?(?:(?:line|bus) )?(\\d{1,3}) (?:get to|arrive at|reach) (.+)$");
    private static final Pattern ROUTE=Pattern.compile("^(?:.*\\b(?:bus|buses|trolleybus|route|journey|transport|line \\d+|get)\\b.*? (?:to|into) |(?:bus|buses|trolleybus|ride|get) )(home|school|town|.+)$");
    private static final Pattern FROM=Pattern.compile("^(.*?) from (.+)$");
    private static final Pattern LINE=Pattern.compile("\\b(?:line|number|bus) (\\d{1,3})\\b");

    final String destination, origin, line;
    final boolean arrival;

    private TransitQuestion(String destination,String origin,String line,boolean arrival) {
        this.destination=destination;
        this.origin=origin;
        this.line=line;
        this.arrival=arrival;
    }

    static TransitQuestion parse(String q) {
        Matcher lineArrival=LINE_ARRIVAL.matcher(q);
        boolean specific=lineArrival.matches();
        Matcher match=ARRIVAL.matcher(q);
        boolean arrival=specific || match.matches();
        if (!arrival) {
            match=ROUTE.matcher(q);
            if (!match.matches()) return null;
        }
        String place=(specific?lineArrival.group(2):match.group(1)).replaceFirst(" (?:by bus|right now|now|today)$","").trim();
        Matcher from=FROM.matcher(place);
        String origin="";
        if (from.matches()) {
            place=from.group(1).trim();
            origin=from.group(2).trim();
        }
        if (place.matches("departures?|times?|schedules?|timetable|stops?")) return null;
        if (place.matches("(?i)(?:the )?(?:town|town centre|town center|city centre|city center|downtown|palackeho|palackého)"))
            place="town";
        Matcher line=LINE.matcher(q);
        return new TransitQuestion(place,origin,specific?lineArrival.group(1):line.find()?line.group(1):"",arrival);
    }

    static String key(String name) {
        return Normalizer.normalize(Network.shortName(name),Normalizer.Form.NFD)
                .replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).replaceAll("[^\\p{Alnum}]+"," ").trim();
    }

    static String matchStop(String requested,Map<String,String> results) {
        String key=key(requested);
        for (String name : results.keySet()) if (key(name).equals(key)) return name;
        String only="";
        for (String name : results.keySet()) if (key(name).startsWith(key+" ")) {
            if (!only.isEmpty()) return "";
            only=name;
        }
        return only;
    }
}
