package et.epl.dto;

import et.epl.entity.enums.RefereeGrade;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Stage 16A: a new referee and his REFEREE account (admin/referees). */
@Getter
@Setter
public class RefereeCreateForm {

    @NotBlank(message = "{validation.required}")
    @Size(max = 120, message = "{validation.referee.fullName}")
    private String fullName;

    @NotBlank(message = "{validation.required}")
    @Pattern(regexp = "[A-Za-z0-9._-]{3,50}", message = "{validation.referee.username}")
    private String username;

    @Email(message = "{validation.referee.email}")
    @Size(max = 120, message = "{validation.referee.email}")
    private String email;

    @Size(max = 30, message = "{validation.referee.phone}")
    private String phone;

    @NotBlank(message = "{validation.required}")
    @Pattern(regexp = "[A-Za-z0-9-]{3,30}", message = "{validation.referee.licence}")
    private String licenceNo;

    @NotNull(message = "{validation.required}")
    private RefereeGrade grade;

    @NotBlank(message = "{validation.required}")
    @Size(max = 60, message = "{validation.referee.city}")
    private String homeCity;
}
