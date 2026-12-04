package et.epl.event;

import java.math.BigDecimal;

/** A manager or director requested an expense (status PENDING). */
public record ExpenseSubmittedEvent(Integer expenseId, Integer clubId, String category, BigDecimal amount, Integer requestedBy,
                                    boolean highRisk) {
}
