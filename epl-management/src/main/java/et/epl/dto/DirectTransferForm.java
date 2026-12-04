package et.epl.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** market/direct-transfer: an offer for a player without an auction (fee + the personal terms). */
@Getter
@Setter
@NoArgsConstructor
public class DirectTransferForm extends TransferTermsForm {

    @NotNull(message = "{validation.directTransferForm.chooseThePlayer}")
    private Integer playerId;

    @NotNull(message = "{validation.directTransferForm.enterTheTransferFee0}")
    @DecimalMin(value = "0.00", message = "{validation.directTransferForm.theFeeCannotBeNegative}")
    @Digits(integer = 12, fraction = 2, message = "{validation.directTransferForm.enterAValidAmountMax}")
    private BigDecimal fee;

    /** Required when the fee is 0 for a player who is under contract. */
    @Size(max = 255, message = "{validation.directTransferForm.theExplanationCanHaveAt}")
    private String feeExplanation;
}
