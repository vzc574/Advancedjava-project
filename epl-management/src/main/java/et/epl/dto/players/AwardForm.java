package et.epl.dto.players;

import et.epl.entity.enums.AwardType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

/** admin/awards: give an award (month only for PLAYER_OF_THE_MONTH). */
@Getter
@Setter
public class AwardForm {

    @NotNull(message = "{validation.required}")
    private AwardType award;

    @NotNull(message = "{validation.required}")
    private Integer playerId;

    @NotBlank(message = "{validation.season.required}")
    @Pattern(regexp = "\\d{4}/\\d{2}", message = "{validation.season.format}")
    private String season;

    @Min(value = 1, message = "{validation.award.month}")
    @Max(value = 12, message = "{validation.award.month}")
    private Integer month;
}
