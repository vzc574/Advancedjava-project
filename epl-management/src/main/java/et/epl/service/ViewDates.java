package et.epl.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** dd/MM/yyyy for messages written by services (the templates use @fmt). */
public final class ViewDates {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private ViewDates() {
    }

    public static String date(LocalDate d) {
        return d == null ? "-" : DATE.format(d);
    }

    public static String dateTime(LocalDateTime d) {
        return d == null ? "-" : DATE_TIME.format(d);
    }
}
