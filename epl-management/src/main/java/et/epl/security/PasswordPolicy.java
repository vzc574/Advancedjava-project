package et.epl.security;

import java.util.regex.Pattern;

/**
 * The password rule of the whole system: 8 to 72 characters (BCrypt uses only the first 72 bytes) with at least one
 * letter and one digit. Checked in the form (PasswordChangeForm @Pattern) AND in the services that set a password
 * (AccountService, FirstAdminCreator), so no code path can store a weak password.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 72;
    /** Used by the @Pattern of the forms: at least one letter and one digit. */
    public static final String REGEX = "^(?=.*[A-Za-z])(?=.*[0-9]).*$";
    private static final Pattern PATTERN = Pattern.compile(REGEX, Pattern.DOTALL);

    private PasswordPolicy() {
    }

    public static boolean isValid(String password) {
        return password != null && password.length() >= MIN_LENGTH && password.length() <= MAX_LENGTH
                && PATTERN.matcher(password).matches();
    }

    /** Throws when the password breaks the rule; the message never contains the password itself. */
    public static void check(String password) {
        if (!isValid(password)) {
            throw new WeakPasswordException();
        }
    }

    public static class WeakPasswordException extends RuntimeException {
        public WeakPasswordException() {
            super("The password must have 8 to 72 characters with letters and numbers.");
        }
    }
}
