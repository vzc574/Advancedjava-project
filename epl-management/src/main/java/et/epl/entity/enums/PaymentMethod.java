package et.epl.entity.enums;

/**
 * MySQL ENUM column wage_payments.payment_method and expenses.payment_method.
 * Mapped with @Enumerated(EnumType.STRING): the names below are exactly the database values.
 */
public enum PaymentMethod {
    BANK, TELEBIRR, CHAPA, CASH
}
