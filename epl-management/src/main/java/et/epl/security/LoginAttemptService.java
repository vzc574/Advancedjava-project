package et.epl.security;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Blocks a username for 15 minutes after 5 failed logins within 15 minutes.
 *
 * NOTE: the counters are kept IN MEMORY. They are lost when the application restarts
 * and are not shared if the application ever runs on more than one server.
 * That is fine for now; later this can move to a database table (login_attempts).
 */
@Component
public class LoginAttemptService {

    public static final int MAX_FAILURES = 5;
    public static final Duration WINDOW = Duration.ofMinutes(15);
    public static final Duration BLOCK_TIME = Duration.ofMinutes(15);

    private final Clock clock;
    private final Map<String, Deque<Instant>> failures = new HashMap<>();
    private final Map<String, Instant> blockedUntil = new HashMap<>();

    public LoginAttemptService() {
        this(Clock.systemUTC());
    }

    /** For tests: lets a test move the clock forward. */
    LoginAttemptService(Clock clock) {
        this.clock = clock;
    }

    /** Records a failed login. Returns true if the username is now blocked. */
    public synchronized boolean loginFailed(String username) {
        String key = key(username);
        Instant now = clock.instant();
        removeOld(now);
        Deque<Instant> times = failures.computeIfAbsent(key, k -> new ArrayDeque<>());
        times.addLast(now);
        if (times.size() >= MAX_FAILURES) {
            blockedUntil.put(key, now.plus(BLOCK_TIME));
            failures.remove(key);
            return true;
        }
        return false;
    }

    /** A correct login clears the counter. */
    public synchronized void loginSucceeded(String username) {
        String key = key(username);
        failures.remove(key);
        blockedUntil.remove(key);
    }

    public synchronized boolean isBlocked(String username) {
        Instant until = blockedUntil.get(key(username));
        if (until == null) {
            return false;
        }
        if (clock.instant().isBefore(until)) {
            return true;
        }
        blockedUntil.remove(key(username));
        return false;
    }

    /** Whole minutes (rounded up) until the block ends; 0 if not blocked. */
    public synchronized long minutesLeft(String username) {
        if (!isBlocked(username)) {
            return 0;
        }
        long seconds = Duration.between(clock.instant(), blockedUntil.get(key(username))).getSeconds();
        return Math.max(1, (seconds + 59) / 60);
    }

    /** Forgets failures older than the 15-minute window, so the maps do not grow forever. */
    private void removeOld(Instant now) {
        Instant limit = now.minus(WINDOW);
        failures.values().forEach(times -> {
            while (!times.isEmpty() && times.peekFirst().isBefore(limit)) {
                times.pollFirst();
            }
        });
        failures.values().removeIf(Deque::isEmpty);
        blockedUntil.values().removeIf(until -> !now.isBefore(until));
    }

    private static String key(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }
}
