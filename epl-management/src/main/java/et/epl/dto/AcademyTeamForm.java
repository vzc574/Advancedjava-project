package et.epl.dto;

import et.epl.entity.enums.AgeGroup;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

/** Stage 17A: a new academy team (age group, season, optional head coach of the own club). */
@Getter
@Setter
public class AcademyTeamForm {

    @NotNull(message = "{validation.required}")
    private AgeGroup ageGroup;

    @NotNull(message = "{validation.required}")
    @Pattern(regexp = "\\d{4}/\\d{2}", message = "{validation.academy.season}")
    private String season;

    private Integer headCoachId;
}
