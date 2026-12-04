package et.epl.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** government/funding: a correcting row (NEGATIVE amount) for a wrong funding row, with a note. */
@Getter
@Setter
@NoArgsConstructor
public class FundingCorrectionForm {

    @NotNull(message = "{validation.fundingCorrectionForm.chooseTheFundingRowTo}")
    private Integer fundingId;

    @NotNull(message = "{validation.fundingCorrectionForm.theCorrectingAmountIsRequired}")
    @DecimalMax(value = "-0.01", message = "{validation.fundingCorrectionForm.aCorrectionIsANegative}")
    @Digits(integer = 12, fraction = 2, message = "{validation.fundingCorrectionForm.upTo12DigitsAnd}")
    private BigDecimal amount;

    @NotBlank(message = "{validation.fundingCorrectionForm.aNoteExplainingTheCorrection}")
    @Size(min = 5, max = 255, message = "{validation.fundingCorrectionForm.write5To255Characters}")
    private String note;
}
