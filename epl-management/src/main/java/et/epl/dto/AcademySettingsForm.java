package et.epl.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/** Stage 17A: academy rules (admin/academy). */
@Getter
@Setter
public class AcademySettingsForm {

    @NotNull(message = "{validation.required}") @Min(value = 16, message = "{validation.academy.proAge}") @Max(value = 21, message = "{validation.academy.proAge}")
    private Integer minProAge;

    @NotNull(message = "{validation.required}") @Min(value = 18, message = "{validation.academy.compAge}") @Max(value = 30, message = "{validation.academy.compAge}")
    private Integer compMaxAge;

    @NotNull(message = "{validation.required}") @Min(value = 0, message = "{validation.academy.compPercent}") @Max(value = 20, message = "{validation.academy.compPercent}")
    private Integer compPercent;

    @NotNull(message = "{validation.required}") @Min(value = 0, message = "{validation.academy.minTeams}") @Max(value = 4, message = "{validation.academy.minTeams}")
    private Integer minTeams;
}
