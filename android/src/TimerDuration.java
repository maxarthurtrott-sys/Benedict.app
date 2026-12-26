package app.benedict.voice;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TimerDuration {
    private static final String REQUEST="(?:(?:set|start|add|create|make|put on|give me)(?: me)? )?";
    private static final String NAME="(?:timer|countdown)";
    private static final Pattern COMMAND=Pattern.compile("^"+REQUEST+"(?:(?:a|an|the|my) )?"+NAME+"(?: (.*))?$");
    private static final Pattern BEFORE=Pattern.compile("^"+REQUEST+"(?:(?:a|an) )?(.+) "+NAME+"$");
    private static final Pattern UNIT=Pattern.compile("(?<![a-z])(milliseconds?|msecs?|ms|seconds?|secs?|s|minutes?|mins?|m|hours?|hrs?|h|days?|d)(?=\\W|\\d|$)");
    private static final Pattern FRACTION=Pattern.compile("^(?:(.*) and )?(?:(?:a|an|one) )?(?:(half)|(?:(a|one|three) )?(quarter|quarters))(?: of)?(?: a| an)?$");
    private static final Pattern RATIO=Pattern.compile("^(?:(\\d+) )?(\\d+)/(\\d+)(?: of a| of an)?$");
    private static final String[] SMALL="zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split(" ");
    private static final String[] TENS="zero ten twenty thirty forty fifty sixty seventy eighty ninety".split(" ");
    private static final long DAY=86_400_000L;

    static String normalize(String text) {
        return text.toLowerCase(Locale.ENGLISH).trim().replaceAll("^[\\s,]*please[\\s,]+","")
                .replaceAll("[!?.,]+$","").replaceAll("[, ]+please$","").replaceAll("\\s+"," ");
    }

    /** Null means a different command. An empty string requests a duration in a follow-up. */
    static String command(String text) {
        String q=normalize(text);
        Matcher after=COMMAND.matcher(q);
        if (after.matches()) return after.group(1)==null ? "" : after.group(1);
        Matcher before=BEFORE.matcher(q);
        if (before.matches() && millis(before.group(1))>0) return before.group(1);
        return null;
    }

    static boolean cancel(String q) {
        return normalize(q).matches("(?:cancel|stop) (?:(?:the|my|a) )?"+NAME);
    }

    static boolean status(String q) {
        return normalize(q).matches("(?:how (?:much time|long)(?: is)? left (?:on|in)|time left (?:on|in)|check) (?:(?:the|my) )?"+NAME);
    }

    static long millis(String text) {
        String value=normalize(text).replaceAll("^(?:(?:for|of|and|to) )+","")
                .replaceAll("(?<=[a-z])-(?=[a-z])"," ").trim();
        try {
            if (value.matches("\\d+:\\d{2}(?::\\d{2})?")) {
                String[] parts=value.split(":");
                long total=Long.parseLong(parts[0]);
                for (int i=1;i<parts.length;i++) {
                    int segment=Integer.parseInt(parts[i]);
                    if (segment>=60) return 0;
                    total=Math.addExact(Math.multiplyExact(total,60),segment);
                }
                return Math.multiplyExact(total,1000);
            }
            BigDecimal result=BigDecimal.ZERO;
            Matcher units=UNIT.matcher(value);
            int end=0;
            long scale=0;
            while (units.find()) {
                String amount=afterJoin(value.substring(end,units.start()));
                scale=unitMillis(units.group());
                result=result.add(quantity(amount).multiply(BigDecimal.valueOf(scale)));
                end=units.end();
            }
            String tail=value.substring(end).trim();
            if (scale==0) return 0;
            if (!tail.isEmpty()) {
                if (!tail.startsWith("and ") || !FRACTION.matcher(afterJoin(tail)).matches()) return 0;
                result=result.add(quantity(afterJoin(tail)).multiply(BigDecimal.valueOf(scale)));
            }
            return result.setScale(0,RoundingMode.HALF_UP).longValueExact();
        } catch (IllegalArgumentException | ArithmeticException invalid) { return 0; }
    }

    private static String afterJoin(String text) {
        return text.trim().replaceFirst("^,?\\s*(?:and\\s+)?","").trim();
    }

    private static long unitMillis(String unit) {
        if (unit.equals("ms") || unit.startsWith("millis") || unit.startsWith("msec")) return 1;
        switch (unit.charAt(0)) {
            case 's': return 1000;
            case 'm': return 60_000;
            case 'h': return 3_600_000;
            default: return DAY;
        }
    }

    private static BigDecimal quantity(String text) {
        Matcher ratio=RATIO.matcher(text);
        if (ratio.matches()) {
            BigDecimal whole=ratio.group(1)==null ? BigDecimal.ZERO : new BigDecimal(ratio.group(1));
            return whole.add(new BigDecimal(ratio.group(2)).divide(new BigDecimal(ratio.group(3)),12,RoundingMode.HALF_UP));
        }
        Matcher fraction=FRACTION.matcher(text);
        if (fraction.matches()) {
            BigDecimal whole=fraction.group(1)==null ? BigDecimal.ZERO : number(fraction.group(1));
            return whole.add(new BigDecimal(fraction.group(2)!=null?"0.5":"three".equals(fraction.group(3))?"0.75":"0.25"));
        }
        return number(text);
    }

    static BigDecimal number(String text) {
        if (text.matches("(?:[0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)")) return new BigDecimal(text);
        if (text.equals("a") || text.equals("an")) return BigDecimal.ONE;
        String[] parts=text.split(" point ",-1);
        if (parts.length==2) {
            StringBuilder tail=new StringBuilder();
            for (String token : parts[1].split(" ")) {
                int digit=wordIndex(SMALL,token);
                if (digit<0 || digit>9) throw new IllegalArgumentException();
                tail.append(digit);
            }
            return number(parts[0]).add(new BigDecimal("0."+tail));
        }
        long total=0, group=0;
        boolean seen=false, component=false, lastTen=false;
        for (String word : text.split(" ")) {
            if ("and".equals(word) && seen && !component) continue;
            int small=wordIndex(SMALL,word), tens=wordIndex(TENS,word);
            if ("hundred".equals(word) && component && group>0 && group<100) {
                group*=100;
                component=lastTen=false;
            } else if (("thousand".equals(word) || "million".equals(word)) && group>0) {
                total=Math.addExact(total,Math.multiplyExact(group,"thousand".equals(word)?1000:1_000_000));
                group=0;
                component=lastTen=false;
            } else if (small>=0 && (!component || lastTen && small>0 && small<10)) {
                group+=small;
                component=true;
                lastTen=false;
            } else if (tens>=2 && !component) {
                group+=tens*10L;
                component=lastTen=true;
            } else throw new IllegalArgumentException();
            seen=true;
        }
        if (!seen) throw new IllegalArgumentException();
        return BigDecimal.valueOf(Math.addExact(total,group));
    }

    private static int wordIndex(String[] words,String target) {
        for (int i=0;i<words.length;i++) if (words[i].equals(target)) return i;
        return -1;
    }

    static String spoken(long millis) {
        List<String> parts=new ArrayList<>();
        long days=millis/DAY, hours=millis/3_600_000%24, minutes=millis/60_000%60;
        add(parts,days,"day");
        add(parts,hours,"hour");
        add(parts,minutes,"minute");
        BigDecimal seconds=BigDecimal.valueOf(millis%60_000,3).stripTrailingZeros();
        if (seconds.signum()>0) parts.add(seconds.toPlainString()+(seconds.compareTo(BigDecimal.ONE)==0 ? " second" : " seconds"));
        return String.join(", ",parts);
    }

    private static void add(List<String> parts,long value,String unit) {
        if (value>0) parts.add(value+" "+unit+(value==1?"":"s"));
    }
}
