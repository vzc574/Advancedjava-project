package et.epl.dto;

import et.epl.entity.enums.FitnessTestType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Stage 16B: one fitness test result (the unit follows from the test type). */
@Getter
@Setter
public class FitnessTestForm {

    @NotNull(message = "{validation.required}")
    private Integer playerId;

    @NotNull(message = "{validation.required}")
    @PastOrPresent(message = "{validation.medical.date}")
    private LocalDate testDate;

    @NotNull(message = "{validation.required}")
    private FitnessTestType testType;

    @NotNull(message = "{validation.required}")
    @DecimalMin(value = "0.01", message = "{validation.medical.value}")
    @DecimalMax(value = "999999.99", message = "{validation.medical.value}")
    @Digits(integer = 6, fraction = 2, message = "{validation.medical.value}")
    private BigDecimal value;
}
