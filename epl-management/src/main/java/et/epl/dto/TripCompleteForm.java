package et.epl.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;

/** "Complete trip": what the hotel and the transport really cost, with their receipts. */
@Getter
@Setter
@NoArgsConstructor
public class TripCompleteForm {

    @NotNull(message = "{validation.tripCompleteForm.enterTheActualHotelCost}")
    @DecimalMin(value = "0.00", message = "{validation.tripCompleteForm.theCostCannotBeNegative}")
    @Digits(integer = 10, fraction = 2, message = "{validation.tripCompleteForm.enterAValidAmount}")
    private BigDecimal actualHotelCost;

    @NotNull(message = "{validation.tripCompleteForm.enterTheActualTransportCost}")
    @DecimalMin(value = "0.00", message = "{validation.tripCompleteForm.theCostCannotBeNegative}")
    @Digits(integer = 10, fraction = 2, message = "{validation.tripCompleteForm.enterAValidAmount}")
    private BigDecimal actualTransportCost;

    private MultipartFile hotelReceipt;

    private MultipartFile transportReceipt;

    /** Required when the trip is over budget. */
    @Size(max = 255, message = "{validation.tripCompleteForm.theExplanationCanHaveAt}")
    private String explanation;
}
