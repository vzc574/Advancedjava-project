package et.epl.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.LinkedHashMap;
import java.util.Map;

/** Stage 16A: referee rules and fees (admin/referees). fees: setting key -> amount in ETB. */
@Getter
@Setter
public class RefereeSettingsForm {

    private boolean homeCityRule;

    @NotNull(message = "{validation.required}")
    @Min(value = 0, message = "{validation.referee.restDays}")
    @Max(value = 14, message = "{validation.referee.restDays}")
    private Integer restDays;

    @NotNull(message = "{validation.required}")
    @Min(value = 1, message = "{validation.referee.maxSameClub}")
    @Max(value = 30, message = "{validation.referee.maxSameClub}")
    private Integer maxSameClub;

    @NotNull(message = "{validation.required}")
    @Min(value = 1, message = "{validation.referee.publishHours}")
    @Max(value = 168, message = "{validation.referee.publishHours}")
    private Integer publishHours;

    private boolean ratingsVisible;

    private Map<String, String> fees = new LinkedHashMap<>();
}
