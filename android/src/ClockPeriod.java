package app.benedict.voice;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ClockPeriod {
    private static final String MORNING="(?:am|a m|a em|ay em|aye em|(?:(?:in|for) (?:the )?|this )?morning)";
    private static final String LATER="(?:pm|p m|p em|pee em|pe em|(?:(?:in|for) (?:the )?|this )?(?:afternoon|evening)|(?:at )?night)";
    private static final Pattern SUFFIX=Pattern.compile("(?:\\s+|(?<=\\d))("+MORNING+"|"+LATER+")$");

    private ClockPeriod() {}

    private static String words(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[,.!?]"," ").trim().replaceAll("\\s+"," ");
    }

    static String reply(String text) {
        String answer=words(text)
                .replaceFirst("^(?:(?:no|actually|i meant|i mean|it should be|make it|the answer is) )+","")
                .replaceFirst(" (?:please|thanks|thank you|instead)$","");
        if (answer.matches(MORNING)) return "am";
        if (answer.matches(LATER)) return "pm";
        return "";
    }

    static String normalizeTime(String text) {
        String clock=words(text);
        Matcher suffix=SUFFIX.matcher(clock);
        if (!suffix.find()) return clock;
        return clock.substring(0,suffix.start()).trim()+" "+reply(suffix.group(1));
    }

    static String replace(String text,String period) {
        String clock=normalizeTime(text).replaceFirst(" (?:am|pm)$","");
        return clock+" "+period;
    }

    static long replyDelayMillis(boolean waitingForPeriod) {
        return waitingForPeriod ? 120 : 380;
    }
}
