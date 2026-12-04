package et.epl.service;

import et.epl.entity.enums.TransferStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransferRulesTest {

    @Test
    void allowedPaths() {
        assertThat(TransferRules.canMove(TransferStatus.AWAITING_SELLER, TransferStatus.AWAITING_PLAYER)).isTrue();
        assertThat(TransferRules.canMove(TransferStatus.AWAITING_PLAYER, TransferStatus.PENDING)).isTrue();
        assertThat(TransferRules.canMove(TransferStatus.PENDING, TransferStatus.APPROVED)).isTrue();
        assertThat(TransferRules.canMove(TransferStatus.PENDING, TransferStatus.REJECTED)).isTrue();
    }

    @Test
    void invalidTransitionsAreRejected() {
        assertThat(TransferRules.canMove(TransferStatus.AWAITING_SELLER, TransferStatus.APPROVED)).isFalse();   // skip player + league
        assertThat(TransferRules.canMove(TransferStatus.AWAITING_PLAYER, TransferStatus.APPROVED)).isFalse();
        assertThat(TransferRules.canMove(TransferStatus.APPROVED, TransferStatus.REJECTED)).isFalse();         // final
        assertThat(TransferRules.canMove(TransferStatus.REJECTED, TransferStatus.PENDING)).isFalse();
        assertThat(TransferRules.canMove(TransferStatus.CANCELLED, TransferStatus.AWAITING_PLAYER)).isFalse();
        assertThat(TransferRules.canMove(TransferStatus.PENDING, TransferStatus.AWAITING_PLAYER)).isFalse();    // no going back
        assertThatThrownBy(() -> TransferRules.checkMove(TransferStatus.APPROVED, TransferStatus.CANCELLED))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("APPROVED to CANCELLED");
    }

    @Test
    void commissionLimit() {
        BigDecimal fee = new BigDecimal("2000000");
        assertThat(TransferRules.commissionAllowed(fee, new BigDecimal("200000"), 10)).isTrue();      // exactly 10%
        assertThat(TransferRules.commissionAllowed(fee, new BigDecimal("200000.01"), 10)).isFalse();
        assertThat(TransferRules.commissionAllowed(BigDecimal.ZERO, new BigDecimal("1"), 10)).isFalse(); // no fee, no commission
        assertThat(TransferRules.commissionAllowed(fee, null, 10)).isTrue();
        assertThat(TransferRules.commissionAbove(fee, new BigDecimal("100000.01"), 5)).isTrue();       // warning above 5%
        assertThat(TransferRules.commissionAbove(fee, new BigDecimal("100000"), 5)).isFalse();
    }

    @Test
    void contractRunsOneToFiveYears() {
        LocalDate today = LocalDate.of(2026, 12, 3);
        LocalDate start = LocalDate.of(2027, 1, 1);
        TransferRules.checkContractDates(start, start.plusYears(1), today);
        TransferRules.checkContractDates(start, start.plusYears(5), today);
        assertThatThrownBy(() -> TransferRules.checkContractDates(start, start.plusYears(1).minusDays(1), today))
                .hasMessageContaining("at least 1 year");
        assertThatThrownBy(() -> TransferRules.checkContractDates(start, start.plusYears(5).plusDays(1), today))
                .hasMessageContaining("at most 5 years");
        assertThatThrownBy(() -> TransferRules.checkContractDates(today.minusDays(1), today.plusYears(2), today))
                .hasMessageContaining("past");
    }

    @Test
    void minimumNextBid() {
        BigDecimal start = new BigDecimal("1000000");
        BigDecimal step = new BigDecimal("10000");
        assertThat(TransferRules.minNextBid(start, null, step)).isEqualByComparingTo("1000000");
        assertThat(TransferRules.minNextBid(start, new BigDecimal("1250000"), step)).isEqualByComparingTo("1260000");
    }
}
