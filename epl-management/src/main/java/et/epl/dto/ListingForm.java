package et.epl.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** market/transfer-market: "List a player". The longest duration is also checked against app.market.max-listing-days. */
@Getter
@Setter
@NoArgsConstructor
public class ListingForm {

    @NotNull(message = "{validation.listingForm.chooseThePlayer}")
    private Integer playerId;

    @NotNull(message = "{validation.listingForm.enterTheStartingPrice}")
    @DecimalMin(value = "0.01", message = "{validation.listingForm.theStartingPriceMustBe}")
    @Digits(integer = 12, fraction = 2, message = "{validation.listingForm.enterAValidAmountMax}")
    private BigDecimal startingPrice;

    @NotNull(message = "{validation.listingForm.chooseHowManyDaysThe}")
    @Min(value = 1, message = "{validation.listingForm.anAuctionRunsAtLeast}")
    @Max(value = 14, message = "{validation.listingForm.anAuctionRunsAtMost}")
    private Integer durationDays = 7;

    /** Empty = the default of application.properties. */
    @DecimalMin(value = "0.01", message = "{validation.listingForm.theMinimumIncrementMustBe}")
    @Digits(integer = 10, fraction = 2, message = "{validation.listingForm.enterAValidAmountMax}")
    private BigDecimal minIncrement;
}
