package et.epl.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** admin/match-sheet: the admin's adjusted rating of one player in one match (reason required). */
@Getter
@Setter
@NoArgsConstructor
public class RatingAdjustForm {

    @NotNull(message = "{validation.ratingAdjustForm.theRatingIsRequired}")
    @DecimalMin(value = "1.0", message = "{validation.ratingAdjustForm.rating10To10}")
    @DecimalMax(value = "10.0", message = "{validation.ratingAdjustForm.rating10To10}")
    @Digits(integer = 2, fraction = 1, message = "{validation.ratingAdjustForm.oneDecimalEG7}")
    private BigDecimal rating;

    @NotBlank(message = "{validation.ratingAdjustForm.aReasonIsRequired}")
    @Size(min = 5, max = 255, message = "{validation.ratingAdjustForm.write5To255Characters}")
    private String reason;
}
