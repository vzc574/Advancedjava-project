package et.epl.dto;

import et.epl.entity.enums.RefereeGrade;
import et.epl.entity.enums.RefereeStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Stage 16A: grade, home city and status of a referee. */
@Getter
@Setter
public class RefereeEditForm {

    @NotNull(message = "{validation.required}")
    private RefereeGrade grade;

    @NotBlank(message = "{validation.required}")
    @Size(max = 60, message = "{validation.referee.city}")
    private String homeCity;

    @NotNull(message = "{validation.required}")
    private RefereeStatus status;
}
