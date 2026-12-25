package app.benedict.voice;

import java.time.*;

final class Routine {
    static boolean weekend(LocalDate date) { return date.getDayOfWeek().getValue()>5; }

    static String period(LocalTime time) {
        return time.getHour()<12 ? "morning" : time.getHour()<18 ? "afternoon" : "evening";
    }

    static String due(LocalDateTime now,boolean morning,String weekday,String weekend,
                      boolean study,String studyAt,boolean evening,String eveningAt) {
        LocalTime time=now.toLocalTime().withSecond(0).withNano(0);
        if (morning && time.equals(LocalTime.parse(weekend(now.toLocalDate())?weekend:weekday))) return "morning";
        if (study && time.equals(LocalTime.parse(studyAt))) return "study";
        if (evening && time.equals(LocalTime.parse(eveningAt))) return "evening";
        return "";
    }
}
