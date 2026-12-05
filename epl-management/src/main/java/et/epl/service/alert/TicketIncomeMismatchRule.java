package et.epl.service.alert;

import et.epl.repository.TicketQueries;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Stage 15A rule (c): the TICKETS income recorded for a settled fixture (reference TKT-FX-{id}, reversals subtracted)
 * differs from the settlement's gross amount (e.g. the income was reversed or a second one was added). MEDIUM.
 */
@Component
public class TicketIncomeMismatchRule implements AlertRule {

    @Override
    public String code() {
        return "TICKET_INCOME_MISMATCH";
    }

    @Override
    public String title() {
        return "Ticket income differs from settlement";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        for (TicketQueries.FixtureTickets f : data.ticketFixtures()) {
            if (f.settled() && f.settledGross() != null && f.settledGross().compareTo(f.ticketIncome()) != 0) {
                alerts.add(new Alert(code() + ":fx" + f.fixtureId(), code(), title(), f.clubId(), f.clubName(), Severity.MEDIUM,
                        "Ticket income " + f.ticketIncome().toPlainString() + " vs settlement " + f.settledGross().toPlainString()
                                + ": " + f.match(),
                        "The TICKETS income recorded for this fixture does not equal the settled gross ticket revenue.",
                        f.settledGross().subtract(f.ticketIncome()).abs(), f.matchDate().toLocalDate(),
                        Alert.clubLink(f.clubId(), "tickets")));
            }
        }
        return alerts;
    }
}
