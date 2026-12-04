package et.epl.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A contract that ends soon. monthlyWage is null on the manager dashboard (managers never see wages). */
public record ContractEnding(
        String playerName,
        LocalDate endDate,
        long daysLeft,
        BigDecimal monthlyWage) {
}
