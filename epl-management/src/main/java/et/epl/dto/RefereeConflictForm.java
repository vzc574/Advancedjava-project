package et.epl.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Stage 16A: a conflict of interest (refereeId only on the admin page; the portal uses the logged-in referee). */
@Getter
@Setter
public class RefereeConflictForm {

    private Integer refereeId;

    @NotNull(message = "{validation.required}")
    private Integer clubId;

    @NotBlank(message = "{validation.required}")
    @Size(min = 5, max = 255, message = "{validation.referee.conflictReason}")
    private String reason;
}
