package et.epl.service.ticket;

import java.util.Optional;

/** Ethiopian mobile numbers: +2519XXXXXXXX or 09XXXXXXXX (spaces and dashes allowed), stored as +2519XXXXXXXX. */
public final class PhoneNumbers {

    public static final String PATTERN = "^(\\+2519|09)\\d{8}$";

    private PhoneNumbers() {
    }

    public static Optional<String> normalise(String input) {
        if (input == null) {
            return Optional.empty();
        }
        String s = input.replaceAll("[\\s-]", "");
        if (!s.matches(PATTERN)) {
            return Optional.empty();
        }
        return Optional.of(s.startsWith("09") ? "+2519" + s.substring(2) : s);
    }

    /** "+251911223344" -> "+251 91 *** **44" (for messages, never the whole number). */
    public static String masked(String phone) {
        if (phone == null || phone.length() < 6) {
            return "-";
        }
        return phone.substring(0, 4) + " " + phone.substring(4, 6) + " *** **" + phone.substring(phone.length() - 2);
    }
}
