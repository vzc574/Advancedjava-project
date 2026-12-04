package et.epl.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** The "Change password" form on /profile. */
@Getter
@Setter
@NoArgsConstructor
public class PasswordChangeForm {

    @NotBlank(message = "{validation.passwordChangeForm.enterYourCurrentPassword}")
    private String currentPassword;

    // BCrypt only uses the first 72 bytes, so longer passwords are refused
    @NotBlank(message = "{validation.passwordChangeForm.enterANewPassword}")
    @Size(min = 8, max = 72, message = "{validation.passwordChangeForm.theNewPasswordMustBe}")
    @jakarta.validation.constraints.Pattern(regexp = et.epl.security.PasswordPolicy.REGEX,
            message = "{validation.password.lettersAndDigits}")
    private String newPassword;

    @NotBlank(message = "{validation.passwordChangeForm.typeTheNewPasswordAgain}")
    private String confirmPassword;
}
