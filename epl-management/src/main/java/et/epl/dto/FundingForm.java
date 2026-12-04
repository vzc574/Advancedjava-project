package et.epl.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

/** government/funding: one government funding payment to a club (insert only). */
@Getter
@Setter
@NoArgsConstructor
public class FundingForm {

    @NotNull(message = "{validation.fundingForm.chooseAClub}")
    private Integer clubId;

    @NotNull(message = "{validation.fundingForm.theAmountIsRequired}")
    @DecimalMin(value = "0.01", message = "{validation.fundingForm.theAmountMustBeMore}")
    @Digits(integer = 12, fraction = 2, message = "{validation.fundingForm.upTo12DigitsAnd}")
    private BigDecimal amount;

    @NotNull(message = "{validation.fundingForm.theDateIsRequired}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate date;

    @NotBlank(message = "{validation.fundingForm.theBudgetYearIsRequired}")
    @Pattern(regexp = "\\d{4}/\\d{2}", message = "{validation.fundingForm.budgetYearLike202627}")
    private String budgetYear;

    @NotBlank(message = "{validation.fundingForm.thePurposeIsRequired}")
    @Size(max = 255, message = "{validation.fundingForm.atMost255Characters}")
    private String purpose;
}
