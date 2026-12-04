package et.epl.event;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A player has unpaid wages for at least 2 months (daily job, NotificationScheduler). */
public record WageOverdueEvent(Integer playerId, String playerName, Integer clubId, String clubName, int monthsUnpaid,
                               BigDecimal amountOwed, LocalDate oldestMonth) {
}
