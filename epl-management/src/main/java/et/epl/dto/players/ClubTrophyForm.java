package et.epl.dto.players;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

/** admin/trophies: a club won a trophy in a season (one winner per trophy and season). */
@Getter
@Setter
public class ClubTrophyForm {

    @NotNull(message = "{validation.required}")
    private Integer trophyId;

    @NotNull(message = "{validation.required}")
    private Integer clubId;

    @NotBlank(message = "{validation.season.required}")
    @Pattern(regexp = "\\d{4}/\\d{2}", message = "{validation.season.format}")
    private String season;
}
