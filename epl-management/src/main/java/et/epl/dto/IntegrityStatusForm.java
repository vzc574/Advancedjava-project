package et.epl.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Stage 16A: tracking code of an integrity report (status check). */
@Getter
@Setter
public class IntegrityStatusForm {

    @NotBlank(message = "{validation.required}")
    @Size(max = 30, message = "{validation.integrity.code}")
    private String code;
}
