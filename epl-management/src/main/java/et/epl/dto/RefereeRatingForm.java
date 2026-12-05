package et.epl.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** Stage 16A: the league's rating of one official in one match. */
@Getter
@Setter
public class RefereeRatingForm {

    @NotNull(message = "{validation.required}")
    private Integer refereeId;

    @NotNull(message = "{validation.required}")
    @DecimalMin(value = "1.0", message = "{validation.referee.score}")
    @DecimalMax(value = "10.0", message = "{validation.referee.score}")
    @Digits(integer = 2, fraction = 1, message = "{validation.referee.score}")
    private BigDecimal score;

    @Size(max = 500, message = "{validation.referee.notes}")
    private String notes;
}
