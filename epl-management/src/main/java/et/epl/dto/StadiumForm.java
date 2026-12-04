package et.epl.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** admin/stadiums: create (id null) or edit a stadium. The photo is a separate multipart field. */
@Getter
@Setter
@NoArgsConstructor
public class StadiumForm {

    private Integer id;

    @NotBlank(message = "{validation.stadiumForm.theStadiumNameIsRequired}")
    @Size(max = 120, message = "{validation.stadiumForm.atMost120Characters}")
    private String name;

    @NotBlank(message = "{validation.stadiumForm.theCityIsRequired}")
    @Size(max = 80, message = "{validation.stadiumForm.atMost80Characters}")
    private String city;

    @Size(max = 120, message = "{validation.stadiumForm.atMost120Characters}")
    private String ownerName;

    @Min(value = 0, message = "{validation.stadiumForm.capacityCannotBeNegative}")
    @Max(value = 200000, message = "{validation.stadiumForm.capacityIsTooLarge}")
    private Integer capacity;

    @NotNull(message = "{validation.stadiumForm.theRentalFeeIsRequired}")
    @DecimalMin(value = "0.00", message = "{validation.stadiumForm.theRentalFeeCannotBe}")
    @Digits(integer = 10, fraction = 2, message = "{validation.stadiumForm.upTo10DigitsAnd}")
    private BigDecimal rentalFee = BigDecimal.ZERO;

    @NotNull(message = "{validation.stadiumForm.theRevenueShareIsRequired}")
    @DecimalMin(value = "0.00", message = "{validation.stadiumForm.n0To100}")
    @DecimalMax(value = "100.00", message = "{validation.stadiumForm.n0To100}")
    @Digits(integer = 3, fraction = 2, message = "{validation.stadiumForm.upTo2Decimals}")
    private BigDecimal revenueSharePercent = BigDecimal.ZERO;
}
