package et.epl.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

/** "Sell" an ad space: buyer, price and the period it is sold for. */
@Getter
@Setter
@NoArgsConstructor
public class AdSaleForm {

    @NotBlank(message = "{validation.adSaleForm.enterTheBuyer}")
    @Size(max = 120, message = "{validation.adSaleForm.theBuyerCanHaveAt}")
    private String buyer;

    @NotNull(message = "{validation.adSaleForm.enterTheSoldPrice}")
    @DecimalMin(value = "0.01", message = "{validation.adSaleForm.thePriceMustBeMore}")
    @Digits(integer = 10, fraction = 2, message = "{validation.adSaleForm.enterAValidAmountMax}")
    private BigDecimal soldPrice;

    @NotNull(message = "{validation.adSaleForm.enterTheStartDate}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate soldFrom;

    @NotNull(message = "{validation.adSaleForm.enterTheEndDate}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate soldUntil;

    @AssertTrue(message = "{validation.adSaleForm.theEndDateMustBe}")
    public boolean isPeriodValid() {
        return soldFrom == null || soldUntil == null || !soldUntil.isBefore(soldFrom);
    }
}
