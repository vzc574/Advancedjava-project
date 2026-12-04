package et.epl.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** A player's complaint (player/player-complaint). The player comes from the logged-in user. */
@Getter
@Setter
@NoArgsConstructor
public class ComplaintForm {

    @NotBlank(message = "{validation.complaintForm.enterASubject}")
    @Size(max = 150, message = "{validation.complaintForm.theSubjectCanHaveAt}")
    private String subject;

    @NotBlank(message = "{validation.complaintForm.describeTheProblem}")
    @Size(max = 2000, message = "{validation.complaintForm.theDescriptionCanHaveAt}")
    private String description;

    @NotNull(message = "{validation.complaintForm.enterTheAmountOwed0}")
    @DecimalMin(value = "0.00", message = "{validation.complaintForm.theAmountCannotBeNegative}")
    @Digits(integer = 10, fraction = 2, message = "{validation.complaintForm.enterAValidAmountMax}")
    private BigDecimal amountOwed;
}
