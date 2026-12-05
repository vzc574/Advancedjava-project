package et.epl.service.alert;

import et.epl.repository.TicketQueries;
import et.epl.service.ViewDates;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Stage 15A rule (d): one user confirmed many ticket payments by hand in a short time (at least {@link #MIN_COUNT}
 * within {@link #WINDOW_MINUTES} minutes): confirmations without a real payment create free tickets. MEDIUM.
 * One alert per user and day (the busiest window of that day).
 */
@Component
public class TicketManualConfirmationsRule implements AlertRule {

    static final int MIN_COUNT = 10;
    static final int WINDOW_MINUTES = 30;

    @Override
    public String code() {
        return "TICKET_MANUAL_CONFIRMATIONS";
    }

    @Override
    public String title() {
        return "Many manual ticket confirmations";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        Map<String, List<TicketQueries.Confirmation>> byUserDay = data.ticketConfirmations().stream()
                .collect(Collectors.groupingBy(c -> c.userId() + ":" + c.at().toLocalDate()));
        for (List<TicketQueries.Confirmation> list : byUserDay.values()) {
            List<TicketQueries.Confirmation> sorted = list.stream()
                    .sorted((a, b) -> a.at().compareTo(b.at())).toList();
            int best = 0;
            int start = 0;
            for (int end = 0; end < sorted.size(); end++) {
                while (sorted.get(start).at().plusMinutes(WINDOW_MINUTES).isBefore(sorted.get(end).at())) {
                    start++;
                }
                best = Math.max(best, end - start + 1);
            }
            if (best >= MIN_COUNT) {
                TicketQueries.Confirmation c = sorted.get(0);
                alerts.add(new Alert(code() + ":u" + c.userId() + ":" + c.at().toLocalDate(), code(), title(), c.clubId(),
                        c.clubName(), Severity.MEDIUM,
                        best + " manual ticket confirmations within " + WINDOW_MINUTES + " minutes by " + c.userName(),
                        "On " + ViewDates.date(c.at().toLocalDate()) + " " + c.userName() + " confirmed " + sorted.size()
                                + " ticket payment(s) by hand. Check the payment references.",
                        null, c.at().toLocalDate(), Alert.clubLink(c.clubId(), "tickets")));
            }
        }
        return alerts;
    }
}
