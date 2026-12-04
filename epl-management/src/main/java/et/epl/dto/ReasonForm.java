package et.epl.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A required reason / note: income reversal, expense rejection, complaint resolution. */
@Getter
@Setter
@NoArgsConstructor
public class ReasonForm {

    @NotBlank(message = "{validation.reasonForm.aReasonIsRequired}")
    @Size(min = 5, max = 255, message = "{validation.reasonForm.write5To255Characters}")
    private String reason;
}
