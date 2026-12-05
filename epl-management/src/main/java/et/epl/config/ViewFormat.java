package et.epl.config;

import et.epl.service.Money;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;

/**
 * Formatting helpers for the Thymeleaf pages, used as ${@fmt.money(x)}, ${@fmt.date(d)}, ${@fmt.badge(status)} ...
 * Same output as formatMoney / formatDate / badge in js/main.js.
 */
@Component("fmt")
public class ViewFormat {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.ENGLISH);

    private static final Set<String> GREEN = Set.of("PAID", "APPROVED", "ACTIVE", "PLAYED", "RESOLVED", "COMPLETED",
            "REGISTERED", "SOLD", "LICENSED", "CREATE", "LOGIN", "WINNING", "WON", "ACCEPTED", "CONFIRMED", "VERIFIED");
    private static final Set<String> YELLOW = Set.of("PENDING", "PARTIAL", "IN_REVIEW", "REQUESTED", "SCHEDULED",
            "OPEN", "UPDATE", "APPROVE", "AWAITING_SELLER", "AWAITING_PLAYER", "MEDIUM", "POSTPONED", "LATE", "ASSIGNED", "SUBMITTED", "INVESTIGATING", "MINOR");
    private static final Set<String> RED = Set.of("UNPAID", "REJECTED", "DELETE",
            "REJECT", "OUTBID", "HIGH", "NOT_LICENSED", "MISMATCH", "RED", "DECLINED", "SEVERE");
    /** Stage 14 colours: injured / unavailable orange, suspended purple (cancelled and closed stay grey). */
    private static final Set<String> ORANGE = Set.of("INJURED", "UNAVAILABLE", "RECEIVED", "MODERATE");
    private static final Set<String> PURPLE = Set.of("SUSPENDED");

    /** "ETB 25,000" */
    public String money(BigDecimal amount) {
        return Money.format(amount);
    }

    /** "05/10/2026" */
    public String date(LocalDate date) {
        return date == null ? "-" : DATE.format(date);
    }

    /** "05/10/2026 16:00" */
    public String dateTime(LocalDateTime dateTime) {
        return dateTime == null ? "-" : DATE_TIME.format(dateTime);
    }

    /** 42.6 -> "43%" (0 decimals); null -> "-" */
    public String percent(BigDecimal value) {
        return value == null ? "-" : value.setScale(0, java.math.RoundingMode.HALF_UP).toPlainString() + "%";
    }

    /**
     * Width of a CSS bar in percent (0-100) for value compared with max: ${@fmt.bar(v, max)}.
     * A value above 0 always gets at least 2% so it stays visible.
     */
    public int bar(BigDecimal value, BigDecimal max) {
        if (value == null || max == null || max.signum() <= 0 || value.signum() <= 0) {
            return 0;
        }
        int pct = value.multiply(BigDecimal.valueOf(100)).divide(max, 0, java.math.RoundingMode.HALF_UP).intValue();
        return Math.max(2, Math.min(100, pct));
    }

    /** Same as bar() for whole numbers (counts). */
    public int bar(long value, long max) {
        return bar(BigDecimal.valueOf(value), BigDecimal.valueOf(max));
    }

    /** "/uploads/x.jpg" stays, null -> null; initials of a name for a logo placeholder: "Saint George" -> "SG" */
    public String initials(String name) {
        if (name == null || name.isBlank()) {
            return "?";
        }
        StringBuilder sb = new StringBuilder();
        for (String part : name.trim().split("\\s+")) {
            if (sb.length() < 2 && !part.isEmpty()) {
                sb.append(Character.toUpperCase(part.charAt(0)));
            }
        }
        return sb.toString();
    }

    /** Stage 15A: a ticket code in groups of four, easier to read out and type at the gate. */
    public String ticketCode(String code) {
        return et.epl.service.ticket.TicketPdfWriter.grouped(code);
    }

    /** a wage month (first day) -> "October 2026" (Amharic: the month name from messages_am.properties) */
    public String month(LocalDate firstDay) {
        return firstDay == null ? "-" : monthYear(firstDay, true);
    }

    /**
     * Month and year in the current language: English "October 2026" / "Oct 2026" (full / short),
     * other languages the full name from month.1 ... month.12 of the message files. Presentation only.
     */
    public static String monthYear(java.time.temporal.TemporalAccessor date, boolean full) {
        int m = date.get(java.time.temporal.ChronoField.MONTH_OF_YEAR);
        int y = date.get(java.time.temporal.ChronoField.YEAR);
        String english = java.time.Month.of(m).getDisplayName(
                full ? java.time.format.TextStyle.FULL : java.time.format.TextStyle.SHORT, Locale.ENGLISH);
        Locale locale = org.springframework.context.i18n.LocaleContextHolder.getLocale();
        String name = locale == null || "en".equals(locale.getLanguage()) ? english
                : et.epl.service.Msg.orElse("month." + m, english);
        return name + " " + y;
    }

    /** Kept in capitals by label(): TV, GK, DEF, MID, FWD */
    private static final Set<String> ACRONYMS = Set.of("TV", "GK", "DEF", "MID", "FWD");

    /**
     * The translated name of an enum value: messages key enum.&lt;Type&gt;.&lt;VALUE&gt; (e.g. enum.WageStatus.PARTIAL).
     * Without a key (or for a plain text): IN_REVIEW -> "In review", KIT_SUPPLIER -> "Kit supplier", TV -> "TV".
     */
    public String label(Object value) {
        if (value == null) {
            return "-";
        }
        if (value instanceof Enum<?> e) {
            return et.epl.service.Msg.orElse("enum." + e.getDeclaringClass().getSimpleName() + "." + e.name(), humanize(value));
        }
        return humanize(value);
    }

    private static String humanize(Object value) {
        if (ACRONYMS.contains(value.toString())) {
            return value.toString();
        }
        String text = value.toString().replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /** CSS class for a status badge: badge-green / -yellow / -red / -orange / -purple / -grey (presentation only). */
    public String badge(Object status) {
        String s = status == null ? "" : status.toString().toUpperCase(Locale.ROOT);
        if (ORANGE.contains(s)) {
            return "badge-orange";
        }
        if (PURPLE.contains(s)) {
            return "badge-purple";
        }
        if (GREEN.contains(s)) {
            return "badge-green";
        }
        if (YELLOW.contains(s)) {
            return "badge-yellow";
        }
        return RED.contains(s) ? "badge-red" : "badge-grey";
    }
}
