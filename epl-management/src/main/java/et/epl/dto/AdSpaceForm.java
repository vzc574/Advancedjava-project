package et.epl.dto;

import et.epl.entity.enums.AdLocation;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** New advertising space. */
@Getter
@Setter
@NoArgsConstructor
public class AdSpaceForm {

    @NotNull(message = "{validation.adSpaceForm.chooseTheLocation}")
    private AdLocation location;

    @NotNull(message = "{validation.adSpaceForm.enterTheListPrice}")
    @DecimalMin(value = "0.01", message = "{validation.adSpaceForm.thePriceMustBeMore}")
    @Digits(integer = 10, fraction = 2, message = "{validation.adSpaceForm.enterAValidAmountMax}")
    private BigDecimal price;
}
