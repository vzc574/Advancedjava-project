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
 * Stage 15A: a simple in-memory limit per IP address for the public ticket pages that create or look up something
 * (buy, pay, find my tickets, order pages): at most app.tickets.rate-limit-per-minute requests per minute, else 429.
 * QR images and PDFs of an order are not counted (one order page loads several). One server only (memory).
 */
@Component
public class TicketRateLimiter implements HandlerInterceptor {

    private static final int MAX_TRACKED = 20_000;

    private record Window(long minute, int count) {
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final int perMinute;
    private final Clock clock;

    public TicketRateLimiter(@Value("${app.tickets.rate-limit-per-minute:20}") int perMinute, Clock clock) {
        this.perMinute = perMinute;
        this.clock = clock;
    }

    /** True if this IP may make one more counted request now. */
    public boolean tryAcquire(String ip) {
        long minute = clock.millis() / 60_000;
        if (windows.size() > MAX_TRACKED) {
            windows.entrySet().removeIf(e -> e.getValue().minute() < minute);
        }
        Window w = windows.compute(ip == null ? "?" : ip, (k, old) ->
                old == null || old.minute() != minute ? new Window(minute, 1) : new Window(minute, old.count() + 1));
        return w.count() <= perMinute;
    }

    static boolean counted(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (path.endsWith(".png") || path.endsWith(".pdf")) {
            return false;
        }
        return "POST".equals(request.getMethod()) || path.startsWith("/tickets/order/");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (counted(request) && !tryAcquire(request.getRemoteAddr())) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        return true;
    }
}
