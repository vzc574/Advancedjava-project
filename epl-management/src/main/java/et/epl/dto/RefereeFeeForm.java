package et.epl.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Stage 16A: the admin marks a referee fee as paid, with the payment reference. */
@Getter
@Setter
public class RefereeFeeForm {

    @NotBlank(message = "{validation.required}")
    @Size(min = 3, max = 80, message = "{validation.referee.feeReference}")
    private String reference;
}
