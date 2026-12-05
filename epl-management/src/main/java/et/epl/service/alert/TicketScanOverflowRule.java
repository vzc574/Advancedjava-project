package et.epl.service.alert;

import et.epl.repository.TicketQueries;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Stage 15A rule (b): more tickets scanned at the gates than tickets sold (paid). Impossible through the application
 * (a ticket exists only for a paid seat and enters once), so it means changed data. HIGH.
 */
@Component
public class TicketScanOverflowRule implements AlertRule {

    @Override
    public String code() {
        return "TICKET_SCAN_OVERFLOW";
    }

    @Override
    public String title() {
        return "More tickets scanned than sold";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        for (TicketQueries.FixtureTickets f : data.ticketFixtures()) {
            if (f.scanned() > f.paidSeats()) {
                alerts.add(new Alert(code() + ":fx" + f.fixtureId(), code(), title(), f.clubId(), f.clubName(), Severity.HIGH,
                        f.scanned() + " scanned, " + f.paidSeats() + " sold: " + f.match(),
                        "The gates let in more tickets than were paid for. Check the ticket and order records.",
                        f.paidTotal(), f.matchDate().toLocalDate(), Alert.clubLink(f.clubId(), "tickets")));
            }
        }
        return alerts;
    }
}
