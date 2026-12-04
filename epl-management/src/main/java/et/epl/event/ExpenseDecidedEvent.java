package et.epl.event;

import java.math.BigDecimal;

/** An expense was APPROVED, REJECTED or marked PAID. reason: the rejection reason (else null). */
public record ExpenseDecidedEvent(Integer expenseId, Integer clubId, String status, BigDecimal amount, Integer requestedBy,
                                  Integer decidedBy, String reason) {
}
