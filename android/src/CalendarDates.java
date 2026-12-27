package app.benedict.voice;

import java.time.*;
import java.util.Locale;
import java.util.regex.*;

final class CalendarDates {
    private static final String MONTH="january|february|march|april|may|june|july|august|september|october|november|december";
    private static final String WEEKDAY="monday|tuesday|wednesday|thursday|friday|saturday|sunday";
    private static final String[] ORDINALS=("first second third fourth fifth sixth seventh eighth ninth tenth eleventh twelfth "+
            "thirteenth fourteenth fifteenth sixteenth seventeenth eighteenth nineteenth twentieth thirtieth").split(" ");
    private static final String[] CARDINALS=("one two three four five six seven eight nine ten eleven twelve "+
            "thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty thirty").split(" ");
    private static final String ORDINAL=String.join("|",ORDINALS)+"|(?:twenty|thirty)[ -](?:first|second|third|fourth|fifth|sixth|seventh|eighth|ninth)";
    private static final String DAY="(?:\\d{1,2}(?:st|nd|rd|th|\\.)?|"+ORDINAL+")";
    private static final String MONTH_DAY="(?:(?:"+MONTH+") (?:the )?"+DAY+"|(?:the )?"+DAY+" (?:of )?(?:"+MONTH+"))(?: \\d{4})?";
    static final String DATE="(?:today|tonight|this (?:morning|afternoon|evening)|tomorrow|tommorow|(?:the )?day after tomorrow|(?:(?:next|this) )?(?:"+WEEKDAY+")|"+
            "\\d{4}-\\d{2}-\\d{2}|"+MONTH_DAY+"|the "+DAY+"|\\d{1,2}(?:st|nd|rd|th|\\.)|"+ORDINAL+")";
    private static final Pattern MONTH_FIRST=Pattern.compile("^("+MONTH+") (?:the )?("+DAY+")(?: (\\d{4}))?$");
    private static final Pattern DAY_FIRST=Pattern.compile("^(?:the )?("+DAY+") (?:of )?("+MONTH+")(?: (\\d{4}))?$");
    private static final Pattern QUESTION_DATE=Pattern.compile("(?:^|\\s)(?:on |for )?("+DATE+")$");
    private static final Pattern NUMBER_AFTER_ON=Pattern.compile("(?:^|\\s)(?:on|for) (\\d{1,2})$");

    static String requestedPart(String text) {
        Matcher match=QUESTION_DATE.matcher(text);
        if (match.find()) return match.group(1);
        match=NUMBER_AFTER_ON.matcher(text);
        return match.find() ? "the "+match.group(1) : "";
    }

    static boolean dayOnly(String value) {
        return value.matches("(?i)(?:the "+DAY+"|"+ORDINAL+"|\\d{1,2}(?:st|nd|rd|th|\\.))");
    }

    static LocalDate withMonth(String day,String answer,LocalDate today) {
        String value=answer.trim().toLowerCase(Locale.ROOT).replaceFirst("^(?:in |of |i mean )","");
        if (value.matches("(?:this|next) month")) {
            YearMonth month=YearMonth.from(today).plusMonths(value.startsWith("next")?1:0);
            return month.atDay(number(day.replaceFirst("^the ","")));
        }
        Matcher match=Pattern.compile("^("+MONTH+")(?: (\\d{4}))?$").matcher(value);
        return match.matches() ? namedMonth(match.group(1),day.replaceFirst("^the ",""),match.group(2),today) : null;
    }

    static LocalDate requested(String text, LocalDate today) {
        String part=requestedPart(text);
        return part.isEmpty() ? today : parse(part,today);
    }

    static boolean hasRequestedDate(String text) { return !requestedPart(text).isEmpty(); }

    static LocalDate parse(String text, LocalDate today) {
        String value=text.trim().toLowerCase(Locale.ROOT);
        if (value.matches("today|tonight|this (?:morning|afternoon|evening)")) return today;
        if ("tomorrow".equals(value) || "tommorow".equals(value)) return today.plusDays(1);
        if (value.endsWith("day after tomorrow")) return today.plusDays(2);
        if (value.matches("\\d{4}-\\d{2}-\\d{2}")) return LocalDate.parse(value);
        String weekday=value.replaceFirst("^(?:next|this) ","");
        if (weekday.matches(WEEKDAY)) {
            DayOfWeek target=DayOfWeek.valueOf(weekday.toUpperCase(Locale.ROOT));
            int delta=Math.floorMod(target.getValue()-today.getDayOfWeek().getValue(),7);
            return today.plusDays(delta==0 && !value.startsWith("this ") ? 7 : delta);
        }
        Matcher monthFirst=MONTH_FIRST.matcher(value), dayFirst=DAY_FIRST.matcher(value);
        if (monthFirst.matches()) return namedMonth(monthFirst.group(1),monthFirst.group(2),monthFirst.group(3),today);
        if (dayFirst.matches()) return namedMonth(dayFirst.group(2),dayFirst.group(1),dayFirst.group(3),today);
        int day=number(value.replaceFirst("^the ",""));
        if (day<1 || day>31) throw new DateTimeException("Invalid day of month");
        YearMonth candidate=YearMonth.from(today);
        while (day>candidate.lengthOfMonth() || candidate.atDay(day).isBefore(today)) candidate=candidate.plusMonths(1);
        return candidate.atDay(day);
    }

    private static LocalDate namedMonth(String name,String day,String year,LocalDate today) {
        Month month=Month.valueOf(name.toUpperCase(Locale.ROOT));
        int requested=number(day);
        if (requested<1 || requested>month.maxLength()) throw new DateTimeException("Invalid day of month");
        if (year!=null) return LocalDate.of(Integer.parseInt(year),month,requested);
        YearMonth candidate=YearMonth.of(today.getYear(),month);
        while (requested>candidate.lengthOfMonth() || candidate.atDay(requested).isBefore(today)) candidate=candidate.plusYears(1);
        return candidate.atDay(requested);
    }

    private static int number(String value) {
        if (value.matches("\\d{1,2}(?:st|nd|rd|th|\\.)?")) return Integer.parseInt(value.replaceAll("\\D",""));
        for (int i=0;i<ORDINALS.length;i++) {
            if (value.equals(ORDINALS[i]) || value.endsWith(" "+ORDINALS[i]) || value.endsWith("-"+ORDINALS[i])) {
                String digits=value.substring(0,value.length()-ORDINALS[i].length()).replace('-',' ')+CARDINALS[i];
                return TimerDuration.number(digits).intValueExact();
            }
        }
        throw new DateTimeException("Invalid date");
    }
}
