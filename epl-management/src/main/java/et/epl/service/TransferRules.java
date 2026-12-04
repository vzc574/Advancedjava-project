package et.epl.service;

import et.epl.entity.enums.TransferStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * The fixed rules of a transfer (pure logic, no database).
 *
 * <pre>
 * AWAITING_SELLER --seller accepts--> AWAITING_PLAYER --player accepts--> PENDING --league--> APPROVED
 *        |                                  |                                |
 *        +-- seller rejects -> REJECTED     +-- player rejects -> REJECTED   +-- league rejects -> REJECTED
 *        +-- buyer cancels  -> CANCELLED    +-- buyer cancels  -> CANCELLED (direct offers only)
 * </pre>
 * APPROVED, REJECTED and CANCELLED are final.
 */
public final class TransferRules {

    private TransferRules() {
    }

    private static final Map<TransferStatus, Set<TransferStatus>> ALLOWED = Map.of(
            TransferStatus.AWAITING_SELLER, EnumSet.of(TransferStatus.AWAITING_PLAYER, TransferStatus.REJECTED, TransferStatus.CANCELLED),
            TransferStatus.AWAITING_PLAYER, EnumSet.of(TransferStatus.PENDING, TransferStatus.REJECTED, TransferStatus.CANCELLED),
            TransferStatus.PENDING, EnumSet.of(TransferStatus.APPROVED, TransferStatus.REJECTED, TransferStatus.CANCELLED),
            TransferStatus.APPROVED, EnumSet.noneOf(TransferStatus.class),
            TransferStatus.REJECTED, EnumSet.noneOf(TransferStatus.class),
            TransferStatus.CANCELLED, EnumSet.noneOf(TransferStatus.class));

    public static boolean canMove(TransferStatus from, TransferStatus to) {
        return from != null && to != null && ALLOWED.get(from).contains(to);
    }

    /** Throws a BusinessRuleException for a change that is not on the allowed paths. */
    public static void checkMove(TransferStatus from, TransferStatus to) {
        if (!canMove(from, to)) {
            throw new BusinessRuleException(Msg.t("error.transfer.aTransferCannotGoFrom", from, to));
        }
    }

    /** commission &lt;= fee x maxPercent / 100 (a commission needs a fee). */
    public static boolean commissionAllowed(BigDecimal fee, BigDecimal commission, int maxPercent) {
        if (commission == null || commission.signum() == 0) {
            return true;
        }
        if (commission.signum() < 0) {
            return false;
        }
        return commission.multiply(BigDecimal.valueOf(100)).compareTo(fee.multiply(BigDecimal.valueOf(maxPercent))) <= 0;
    }

    /** commission &gt; fee x percent / 100 (admin warning). */
    public static boolean commissionAbove(BigDecimal fee, BigDecimal commission, int percent) {
        return commission != null && commission.signum() > 0
                && commission.multiply(BigDecimal.valueOf(100)).compareTo(fee.multiply(BigDecimal.valueOf(percent))) > 0;
    }

    /** The new contract: starts today or later, runs 1 to 5 years. */
    public static void checkContractDates(LocalDate start, LocalDate end, LocalDate today) {
        if (start == null || end == null) {
            throw new BusinessRuleException(Msg.t("error.transfer.enterTheContractStartAnd"));
        }
        if (start.isBefore(today)) {
            throw new BusinessRuleException(Msg.t("error.transfer.theNewContractCannotStart"));
        }
        if (end.isBefore(start.plusYears(1))) {
            throw new BusinessRuleException(Msg.t("error.transfer.theContractMustRunAt"));
        }
        if (end.isAfter(start.plusYears(5))) {
            throw new BusinessRuleException(Msg.t("error.transfer.theContractCanRunAt"));
        }
    }

    /** The smallest next bid: the starting price, or the highest bid + the increment. */
    public static BigDecimal minNextBid(BigDecimal startingPrice, BigDecimal highest, BigDecimal increment) {
        return highest == null ? startingPrice : startingPrice.max(highest.add(increment));
    }
}
