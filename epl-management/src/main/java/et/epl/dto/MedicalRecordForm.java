package et.epl.dto;

import et.epl.entity.enums.InjurySeverity;
import et.epl.entity.enums.MedicalRecordType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/** Stage 16B: a new medical record, or the correction of one (type and date then stay). */
@Getter
@Setter
public class MedicalRecordForm {

    @NotNull(message = "{validation.required}")
    private MedicalRecordType type;

    @NotNull(message = "{validation.required}")
    @PastOrPresent(message = "{validation.medical.date}")
    private LocalDate recordDate;

    @Size(max = 60, message = "{validation.medical.bodyPart}")
    private String bodyPart;

    private InjurySeverity severity;

    @Size(max = 5000, message = "{validation.medical.text}")
    private String diagnosis;

    @Size(max = 5000, message = "{validation.medical.text}")
    private String treatment;

    private LocalDate expectedReturn;
}
