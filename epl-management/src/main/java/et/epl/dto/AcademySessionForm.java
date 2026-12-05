package et.epl.dto;

import et.epl.entity.enums.AcademySessionType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/** Stage 17A: a training or match session; a match has an opponent and (later) a score like "2-1". */
@Getter
@Setter
public class AcademySessionForm {

    @NotNull(message = "{validation.required}")
    private Integer teamId;

    @NotNull(message = "{validation.required}")
    private LocalDate sessionDate;

    @NotNull(message = "{validation.required}")
    private AcademySessionType type = AcademySessionType.TRAINING;

    @Size(max = 120, message = "{validation.academy.opponent}")
    private String opponent;

    @Pattern(regexp = "^$|^\\d{1,2}-\\d{1,2}$", message = "{validation.academy.score}")
    private String score;
}
