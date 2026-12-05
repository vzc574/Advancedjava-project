package et.epl.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/** Stage 17A: a coach evaluation, 1-10 per area. */
@Getter
@Setter
public class AcademyEvaluationForm {

    @NotNull(message = "{validation.required}")
    @PastOrPresent(message = "{validation.academy.evalDate}")
    private LocalDate evalDate;

    @NotNull(message = "{validation.required}") @Min(value = 1, message = "{validation.academy.score}") @Max(value = 10, message = "{validation.academy.score}")
    private Integer technical;

    @NotNull(message = "{validation.required}") @Min(value = 1, message = "{validation.academy.score}") @Max(value = 10, message = "{validation.academy.score}")
    private Integer tactical;

    @NotNull(message = "{validation.required}") @Min(value = 1, message = "{validation.academy.score}") @Max(value = 10, message = "{validation.academy.score}")
    private Integer physical;

    @NotNull(message = "{validation.required}") @Min(value = 1, message = "{validation.academy.score}") @Max(value = 10, message = "{validation.academy.score}")
    private Integer mental;

    @Size(max = 500, message = "{validation.academy.notes}")
    private String notes;
}
