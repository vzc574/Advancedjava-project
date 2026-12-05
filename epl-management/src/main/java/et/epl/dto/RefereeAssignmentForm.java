package et.epl.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/** Stage 16A: the four officials of a fixture (referee ids). */
@Getter
@Setter
public class RefereeAssignmentForm {

    @NotNull(message = "{validation.required}")
    private Integer main;

    @NotNull(message = "{validation.required}")
    private Integer assistant1;

    @NotNull(message = "{validation.required}")
    private Integer assistant2;

    @NotNull(message = "{validation.required}")
    private Integer fourth;
}
