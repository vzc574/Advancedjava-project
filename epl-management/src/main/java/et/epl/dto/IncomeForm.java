package et.epl.dto;

import et.epl.entity.enums.IncomeSource;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

/** "Add income" on director/income. Club and recorded_by come from the logged-in user, not from the form. */
@Getter
@Setter
@NoArgsConstructor
public class IncomeForm {

    @NotNull(message = "{validation.incomeForm.chooseTheSource}")
    private IncomeSource source;

    @NotNull(message = "{validation.incomeForm.enterTheAmount}")
    @DecimalMin(value = "0.01", message = "{validation.incomeForm.theAmountMustBeMore}")
    @Digits(integer = 12, fraction = 2, message = "{validation.incomeForm.enterAValidAmountMax}")
    private BigDecimal amount;

    @NotNull(message = "{validation.incomeForm.enterTheDateTheMoney}")
    @PastOrPresent(message = "{validation.incomeForm.theDateCannotBeIn}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate date;

    @NotBlank(message = "{validation.incomeForm.everyIncomeNeedsABank}")
    @Size(max = 80, message = "{validation.incomeForm.theReferenceCanHaveAt}")
    private String reference;

    @Size(max = 255, message = "{validation.incomeForm.theDescriptionCanHaveAt}")
    private String description;
}
