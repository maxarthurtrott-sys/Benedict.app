package app.benedict.voice;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

final class Conversation {
    static String request(String raw) {
        return raw.trim().replaceAll("\\s+"," ")
                .replaceFirst("(?i)^(?:please[, ]+)?(?:can you|could you|would you|will you|i['’]?d like you to|i would like you to) ", "")
                .replaceFirst("(?i)^please[, ]+", "").replaceFirst("(?i)^just (?=add |put |set |schedule |create |start )","").replaceFirst("[?!]+$", "")
                .replaceFirst("(?i)[, ]+please[.]*$", "").trim();
    }

    static boolean agrees(String text) {
        String q=text.trim().toLowerCase(Locale.ROOT).replaceAll("[,.?!]+"," ").trim().replaceAll("\\s+"," ");
        return q.matches("(?:ok|okay|okey|oukey|yes|yeah|yep|sure|all right|alright|go ahead|sounds good|that(?:['’]?s| is) (?:right|fine))(?: (?:please|do it|save it|add it|set it|go ahead))?");
    }

    static boolean declines(String text) {
        return text.matches("cancel|no|no thanks|no, thanks|never mind|nevermind|don['’]?t (?:save|add|set) it");
    }

    static boolean thanks(String q) {
        return q.matches("^(?:(?:many )?thanks|thank you|cheers|okay thanks|ok thanks|alright thanks|all right thanks)(?:[,. ]+(?:benedict|very much|so much|a lot|that(?:['’]?s| is) all|i['’]?m good))*$");
    }

    static boolean close(String phrase) {
        String q=phrase.trim().toLowerCase(Locale.ROOT).replaceAll("[.?!]+$","");
        return thanks(q) || q.matches("that.s all|all done|i.m good");
    }

    static final List<String> INTERRUPT_CUES=Collections.unmodifiableList(Arrays.asList(
            "stop","wait","stop and wait","hey benedict stop","hey benedict wait","hey benedict pause",
            "hey benedict stop alarm","hey benedict stop the alarm","hi benedict stop","hi benedict wait",
            "hi benedict pause","hi benedict stop alarm","hi benedict stop the alarm"));

    static boolean interrupt(String raw) {
        String words=raw.trim().toLowerCase(Locale.ROOT).replaceAll("[,.?!]+"," ").trim().replaceAll("\\s+"," ");
        return INTERRUPT_CUES.contains(words);
    }

    static boolean alarmSpeech(String raw) {
        return raw.replace("[unk]","").codePoints().anyMatch(Character::isLetterOrDigit);
    }

    static String recommendationType(String q) {
        if (q.matches(".*\\b(books?|novels?|read|reading)\\b.*") &&
                q.matches(".*\\b(recommend(?:ation|ations)?|good|top|best|suggest(?:ion|ions)?|should i)\\b.*"))
            return "books";
        if (q.matches(".*\\b(movies?|films?|watch)\\b.*") &&
                q.matches(".*\\b(recommend(?:ation|ations)?|good|top|best|suggest(?:ion|ions)?|should i)\\b.*"))
            return q.matches(".*\\b(christmas|festive|holiday)\\b.*") ? "christmas" : "films";
        return "";
    }

    static String recommendation(String type,int index) {
        String[] suggestions;
        switch (type) {
            case "books":
                suggestions=new String[]{
                        "For a mystery, I recommend The Westing Game by Ellen Raskin. For fantasy, try Howl's Moving Castle by Diana Wynne Jones. For science fiction, try Project Hail Mary by Andy Weir.",
                        "Another book to try is The Hobbit by J. R. R. Tolkien. It is an adventure with dry humour and a reluctant hero.",
                        "If you want a short fantasy novel, try A Wizard of Earthsea by Ursula K. Le Guin. It follows a young wizard learning the cost of his choices."};
                break;
            case "christmas":
                suggestions=new String[]{
                        "For a family Christmas movie, I recommend Arthur Christmas. It's an animated adventure about delivering one last present before morning.",
                        "The Muppet Christmas Carol is another choice. It mixes a ghost story with jokes and a warm ending.",
                        "Klaus is a quieter Christmas pick. It's an animated story about a postman and an unlikely friendship."};
                break;
            default:
                suggestions=new String[]{
                        "For a family film, I recommend Paddington 2. It's funny, warm, and works for a range of ages.",
                        "Another family film is The Mitchells versus the Machines. Try it if you want an animated comedy with a lot of energy.",
                        "For a quieter family adventure, try Kiki's Delivery Service. It's about a young witch finding her place in a new town."};
        }
        return index<suggestions.length ? suggestions[index] : "Those are my picks for now, Max. Would you like a different kind?";
    }
}
