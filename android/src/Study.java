package app.benedict.voice;

import org.json.*;
import java.util.regex.*;

final class Study {
    private JSONArray cards=new JSONArray();
    private int index;
    private static final Pattern DEFINITION=Pattern.compile("^(.{2,65}?)(?::| – | — | = | is | are )\\s*(.{5,290})$",Pattern.CASE_INSENSITIVE);

    static JSONArray fromNotes(String notes) throws JSONException {
        JSONArray out=new JSONArray();
        for (String line : notes.split("\\r?\\n|(?<=[.!?])\\s+")) {
            Matcher entry=DEFINITION.matcher(line.trim().replaceFirst("^[-*•]\\s+",""));
            if (entry.matches()) {
                String term=entry.group(1).trim();
                String definition=entry.group(2).trim();
                if (term.matches(".*[A-Za-z].*"))
                    out.put(new JSONObject().put("question","What does the material say about "+term+"?")
                            .put("answer",definition));
            }
            if (out.length()==5) break;
        }
        return out;
    }

    String start(JSONArray generated) {
        cards=new JSONArray();
        for (int i=0;i<generated.length() && cards.length()<5;i++) {
            JSONObject card=generated.optJSONObject(i);
            if (card==null) continue;
            String question=card.optString("question").trim();
            String answer=card.optString("answer").trim();
            if (!question.isEmpty() && question.length()<=250 && !answer.isEmpty() && answer.length()<=500)
                cards.put(card);
        }
        index=0;
        return cards.length()==0 ? "I couldn’t make a card from these notes. Try including short definitions or connect Ollama." :
                "I have "+cards.length()+" flashcards. "+question()+" Say show answer when you’re ready.";
    }

    boolean active() { return index<cards.length(); }

    private String question() { return cards.optJSONObject(index).optString("question"); }

    String command(String q) {
        if (!active()) return null;
        if (q.matches("stop (?:quiz|studying)|end (?:the )?quiz")) {
            index=cards.length();
            return "Quiz ended.";
        }
        if (q.matches("(?:the )?next (?:card|question|flashcard)|next")) {
            index++;
            return active()?question():"That was the last card.";
        }
        if (q.matches("(?:(?:show|reveal|tell me) )?(?:the )?answer|i don.t know") || q.startsWith("my answer is ")) {
            String answer=cards.optJSONObject(index).optString("answer");
            return "The notes say, "+answer+" Say next card to continue.";
        }
        if (q.matches("repeat (?:the )?(?:card|question)")) return question();
        return null;
    }
}
