package et.epl.service.alert;

import et.epl.repository.TicketQueries;
import et.epl.service.ViewDates;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Stage 15A rule (a): a fixture PLAYED more than 3 days ago sold tickets but its ticket revenue was not settled
 * (no income recorded, stadium share not requested). MEDIUM.
 */
@Component
public class TicketUnsettledRule implements AlertRule {

    static final int DAYS = 3;

    @Override
    public String code() {
        return "TICKET_UNSETTLED";
    }

    @Override
    public String title() {
        return "Ticket revenue not settled";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        for (TicketQueries.FixtureTickets f : data.ticketFixtures()) {
            if ("PLAYED".equals(f.status()) && !f.settled() && f.paidTotal().signum() > 0
                    && f.matchDate().toLocalDate().isBefore(data.today().minusDays(DAYS))) {
                alerts.add(new Alert(code() + ":fx" + f.fixtureId(), code(), title(), f.clubId(), f.clubName(), Severity.MEDIUM,
                        "Tickets sold but not settled: " + f.match(),
                        f.paidSeats() + " ticket(s) paid, played on " + ViewDates.date(f.matchDate().toLocalDate())
                                + "; no settlement after " + DAYS + " days.",
                        f.paidTotal(), f.matchDate().toLocalDate(), Alert.clubLink(f.clubId(), "tickets")));
            }
        }
        return alerts;
    }
}
