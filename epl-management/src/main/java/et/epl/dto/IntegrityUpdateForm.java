package et.epl.dto;

import et.epl.entity.enums.IntegrityStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Stage 16A: the admin changes the status of an integrity report, with a note. */
@Getter
@Setter
public class IntegrityUpdateForm {

    @NotNull(message = "{validation.required}")
    private IntegrityStatus status;

    @Size(max = 1000, message = "{validation.integrity.note}")
    private String note;
}
