package et.epl.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

/** director/contracts "New contract" for a registered player of the own club without a running contract. */
@Getter
@Setter
public class PlayerContractForm {

    @NotNull(message = "{validation.required}")
    private Integer playerId;

    @NotNull(message = "{validation.date.required}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @NotNull(message = "{validation.date.required}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    @NotNull(message = "{validation.required}")
    @DecimalMin(value = "1.00", message = "{validation.amount.positive}")
    @Digits(integer = 10, fraction = 2, message = "{validation.amount.format}")
    private BigDecimal monthlyWage;

    @DecimalMin(value = "0.00", message = "{validation.amount.notNegative}")
    @Digits(integer = 10, fraction = 2, message = "{validation.amount.format}")
    private BigDecimal signingBonus;

    @DecimalMin(value = "0.00", message = "{validation.amount.notNegative}")
    @Digits(integer = 12, fraction = 2, message = "{validation.amount.format}")
    private BigDecimal releaseClause;

    @Size(max = 255, message = "{validation.size.max}")
    private String bonusTerms;
}
