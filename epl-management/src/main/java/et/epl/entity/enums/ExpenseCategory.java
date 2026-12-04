package et.epl.entity.enums;

/**
 * MySQL ENUM column expenses.category (budgets.category stores the same names as text).
 * Mapped with @Enumerated(EnumType.STRING): the names below are exactly the database values.
 */
public enum ExpenseCategory {
    WAGES, TRAVEL, HOTEL, TRANSPORT, NUTRITION, EQUIPMENT, STADIUM, MEDICAL, ADMIN, OTHER, TRANSFER, AGENT_FEE;

    /**
     * Categories a manager or director may request by hand. TRANSFER and AGENT_FEE expenses are only
     * created by the league approval of a transfer (TransferApprovalService).
     */
    public static ExpenseCategory[] requestable() {
        return java.util.Arrays.stream(values()).filter(c -> c != TRANSFER && c != AGENT_FEE).toArray(ExpenseCategory[]::new);
    }
}
