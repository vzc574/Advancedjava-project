package et.epl.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/** Stage 16B: medical rules (admin/medical). */
@Getter
@Setter
public class MedicalSettingsForm {

    @NotNull(message = "{validation.required}")
    @Min(value = 1, message = "{validation.medical.months}")
    @Max(value = 24, message = "{validation.medical.months}")
    private Integer checkupMonths;

    @NotNull(message = "{validation.required}")
    @Min(value = 0, message = "{validation.medical.percent}")
    @Max(value = 100, message = "{validation.medical.percent}")
    private Integer checkupMinPercent;

    @NotNull(message = "{validation.required}")
    @Min(value = 1, message = "{validation.medical.years}")
    @Max(value = 30, message = "{validation.medical.years}")
    private Integer retentionYears;
}
