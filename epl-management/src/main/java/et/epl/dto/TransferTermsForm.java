package et.epl.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The personal terms the buying club offers the player (after winning an auction, or in a direct offer).
 * Contract length 1-5 years and the commission limit are checked in TransferService.
 */
@Getter
@Setter
@NoArgsConstructor
public class TransferTermsForm {

    @NotNull(message = "{validation.transferTermsForm.enterTheMonthlyWage}")
    @DecimalMin(value = "0.01", message = "{validation.transferTermsForm.theMonthlyWageMustBe}")
    @Digits(integer = 10, fraction = 2, message = "{validation.transferTermsForm.enterAValidAmountMax}")
    private BigDecimal monthlyWage;

    @NotNull(message = "{validation.transferTermsForm.enterTheContractStartDate}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @NotNull(message = "{validation.transferTermsForm.enterTheContractEndDate}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    @DecimalMin(value = "0.00", message = "{validation.transferTermsForm.theReleaseClauseCannotBe}")
    @Digits(integer = 12, fraction = 2, message = "{validation.transferTermsForm.enterAValidAmountMax}")
    private BigDecimal releaseClause;

    /** Optional: a REGISTERED agent. */
    private Integer agentId;

    @DecimalMin(value = "0.00", message = "{validation.transferTermsForm.theCommissionCannotBeNegative}")
    @Digits(integer = 10, fraction = 2, message = "{validation.transferTermsForm.enterAValidAmountMax}")
    private BigDecimal agentCommission;
}
