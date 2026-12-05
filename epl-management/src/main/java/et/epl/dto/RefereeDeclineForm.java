package et.epl.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Stage 16A: a referee declines an assignment, with a reason. */
@Getter
@Setter
public class RefereeDeclineForm {

    @NotBlank(message = "{validation.required}")
    @Size(min = 5, max = 255, message = "{validation.referee.declineReason}")
    private String reason;
}
