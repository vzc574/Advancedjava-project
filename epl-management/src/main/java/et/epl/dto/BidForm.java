package et.epl.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** market/auction-room: a bid. The real rules are in BidService (inside a locked transaction). */
@Getter
@Setter
@NoArgsConstructor
public class BidForm {

    @NotNull(message = "{validation.bidForm.enterYourBid}")
    @DecimalMin(value = "0.01", message = "{validation.bidForm.theBidMustBeMore}")
    @Digits(integer = 12, fraction = 2, message = "{validation.bidForm.enterAValidAmountMax}")
    private BigDecimal amount;
}
