package et.epl.dto;

import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/** Stage 16B: a clearance (return to play when linked to an injury, pre-season checkup when linked to a CHECKUP). */
@Getter
@Setter
public class MedicalClearanceForm {

    private Integer recordId;

    private boolean cleared = true;

    private LocalDate validUntil;

    @Size(max = 255, message = "{validation.medical.note}")
    private String note;
}
