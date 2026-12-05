package et.epl.dto;

import et.epl.entity.enums.PreferredFoot;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

/**
 * Stage 17A: what the Stage 4 registration needs on top of the academy data (name, birth date and position are
 * taken from the academy record).
 */
@Getter
@Setter
public class AcademyPromoteForm {

    @NotBlank(message = "{validation.required}")
    @Pattern(regexp = "[A-Za-z0-9/\\-]{4,40}", message = "{validation.player.nationalId}")
    private String nationalId;

    @NotNull(message = "{validation.required}")
    @Min(value = 1, message = "{validation.academy.shirt}")
    @Max(value = 99, message = "{validation.academy.shirt}")
    private Integer shirtNumber;

    private PreferredFoot preferredFoot;
}
