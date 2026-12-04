package et.epl.event;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A wage payment (full or partial) was recorded. Published by WagePaymentService, delivered after the commit. */
public record SalaryPaidEvent(Integer wagePaymentId, Integer playerId, String playerName, Integer clubId, LocalDate month,
                              BigDecimal amount, BigDecimal remaining, String status, Integer paidBy) {
}
