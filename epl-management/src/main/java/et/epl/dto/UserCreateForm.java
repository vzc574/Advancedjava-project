package et.epl.dto;

import et.epl.entity.enums.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * New user account. No password field: the system makes a temporary one.
 * clubId is only read on /admin/users - a director always creates users for his own club.
 */
@Getter
@Setter
@NoArgsConstructor
public class UserCreateForm {

    @NotBlank(message = "{validation.userCreateForm.enterTheFullName}")
    @Size(max = 120, message = "{validation.userCreateForm.theNameCanHaveAt}")
    private String fullName;

    @NotBlank(message = "{validation.userCreateForm.enterAUsername}")
    @Pattern(regexp = "[A-Za-z0-9._-]{3,60}", message = "{validation.userCreateForm.username3To60Letters}")
    private String username;

    @Email(message = "{validation.userCreateForm.enterAValidEMail}")
    @Size(max = 120, message = "{validation.userCreateForm.theEMailCanHave}")
    private String email;

    @Size(max = 30, message = "{validation.userCreateForm.thePhoneCanHaveAt}")
    private String phone;

    @NotNull(message = "{validation.userCreateForm.chooseTheRole}")
    private Role role;

    private Integer clubId;

    /** Required for PLAYER accounts: an ACTIVE player of the club without an account. */
    private Integer playerId;
}
