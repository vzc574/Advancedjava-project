package et.epl.payment;

import et.epl.entity.enums.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What should be paid or recorded.
 *
 * @param purpose   WAGE, EXPENSE (money out of the club), COMMERCIAL (money into the club / league) or TICKETS (a fan's
 *                  ticket order, Stage 15A)
 * @param recordId  wage_payments / expenses / commercial_payments id
 * @param clubId    the paying (or receiving) club; null for league money
 * @param method    BANK, TELEBIRR, CHAPA, CASH, or null when the record has no method
 * @param reference the transaction number typed by the user (manual gateway); null for CASH
 * @param date      the payment date chosen by the user
 * @param payee     who gets the money (player, supplier, club) - for the gateway's description only
 */
public record PaymentRequest(PaymentPurpose purpose, Integer recordId, Integer clubId, BigDecimal amount, PaymentMethod method,
                             String reference, LocalDate date, String payee) {

    public enum PaymentPurpose { WAGE, EXPENSE, COMMERCIAL, TICKETS }
}
