package et.epl.event;

import java.time.LocalDate;

/** An ACTIVE contract ends in exactly 30 or 90 days (daily job, NotificationScheduler). */
public record ContractEndingSoonEvent(Integer contractId, Integer playerId, String playerName, Integer clubId, LocalDate endDate,
                                      int daysLeft) {
}
