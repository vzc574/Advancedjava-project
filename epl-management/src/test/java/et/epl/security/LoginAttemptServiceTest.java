package et.epl.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginAttemptServiceTest {

    /** A clock the test can move forward. */
    static class TestClock extends Clock {
        Instant now = Instant.parse("2026-12-01T08:00:00Z");

        void plusMinutes(long minutes) {
            now = now.plus(Duration.ofMinutes(minutes));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void fiveFailuresBlockForFifteenMinutes() {
        TestClock clock = new TestClock();
        LoginAttemptService service = new LoginAttemptService(clock);

        for (int i = 1; i <= 4; i++) {
            assertFalse(service.loginFailed("director1"), "attempt " + i + " must not block");
        }
        assertFalse(service.isBlocked("director1"));
        assertTrue(service.loginFailed("director1"), "5th failure blocks");
        assertTrue(service.isBlocked("DIRECTOR1 "), "username is not case or space sensitive");
        assertEquals(15, service.minutesLeft("director1"));

        clock.plusMinutes(14);
        assertTrue(service.isBlocked("director1"));
        assertEquals(1, service.minutesLeft("director1"));

        clock.plusMinutes(1);
        assertFalse(service.isBlocked("director1"), "block ends after 15 minutes");
    }

    @Test
    void failuresOlderThanFifteenMinutesDoNotCount() {
        TestClock clock = new TestClock();
        LoginAttemptService service = new LoginAttemptService(clock);

        for (int i = 0; i < 4; i++) {
            service.loginFailed("gov");
        }
        clock.plusMinutes(16);
        assertFalse(service.loginFailed("gov"), "old failures have expired");
        assertFalse(service.isBlocked("gov"));
    }

    @Test
    void successfulLoginResetsTheCounter() {
        LoginAttemptService service = new LoginAttemptService(new TestClock());
        for (int i = 0; i < 4; i++) {
            service.loginFailed("admin");
        }
        service.loginSucceeded("admin");
        assertFalse(service.loginFailed("admin"), "counter starts again from 1");
    }

    @Test
    void otherUsersAreNotAffected() {
        LoginAttemptService service = new LoginAttemptService(new TestClock());
        for (int i = 0; i < 5; i++) {
            service.loginFailed("player1");
        }
        assertTrue(service.isBlocked("player1"));
        assertFalse(service.isBlocked("manager1"));
    }
}
