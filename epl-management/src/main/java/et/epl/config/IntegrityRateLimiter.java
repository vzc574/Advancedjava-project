package et.epl.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stage 16A: in-memory limit per IP for the public integrity forms (new report, status check): at most
 * app.integrity.rate-limit-per-hour POST requests per hour, else 429. Against spam and guessing tracking codes.
 * The IP is kept only in memory for the current hour, never stored with a report.
 */
@Component
public class IntegrityRateLimiter implements HandlerInterceptor {

    private static final int MAX_TRACKED = 20_000;

    private record Window(long hour, int count) {
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final int perHour;
    private final Clock clock;

    public IntegrityRateLimiter(@Value("${app.integrity.rate-limit-per-hour:10}") int perHour, Clock clock) {
        this.perHour = perHour;
        this.clock = clock;
    }

    public boolean tryAcquire(String ip) {
        long hour = clock.millis() / 3_600_000;
        if (windows.size() > MAX_TRACKED) {
            windows.entrySet().removeIf(e -> e.getValue().hour() < hour);
        }
        Window w = windows.compute(ip == null ? "?" : ip, (k, old) ->
                old == null || old.hour() != hour ? new Window(hour, 1) : new Window(hour, old.count() + 1));
        return w.count() <= perHour;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("POST".equals(request.getMethod()) && !tryAcquire(request.getRemoteAddr())) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        return true;
    }
}
