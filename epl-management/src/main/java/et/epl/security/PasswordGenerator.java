package et.epl.security;

import java.security.SecureRandom;

/**
 * Temporary passwords for new accounts and password resets: 12 characters from a cryptographically secure
 * random source, with at least one upper case letter, one lower case letter and one digit.
 * Letters that are easy to confuse (I, l, O, 0, 1) are left out because the password is read from the screen.
 */
public final class PasswordGenerator {

    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnpqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String ALL = UPPER + LOWER + DIGITS;
    private static final SecureRandom RANDOM = new SecureRandom();

    public static final int LENGTH = 12;

    private PasswordGenerator() {
    }

    public static String generate() {
        char[] c = new char[LENGTH];
        c[0] = pick(UPPER);
        c[1] = pick(LOWER);
        c[2] = pick(DIGITS);
        for (int i = 3; i < LENGTH; i++) {
            c[i] = pick(ALL);
        }
        for (int i = LENGTH - 1; i > 0; i--) {          // shuffle so the first three are not predictable
            int j = RANDOM.nextInt(i + 1);
            char t = c[i];
            c[i] = c[j];
            c[j] = t;
        }
        return new String(c);
    }

    private static char pick(String chars) {
        return chars.charAt(RANDOM.nextInt(chars.length()));
    }
}
