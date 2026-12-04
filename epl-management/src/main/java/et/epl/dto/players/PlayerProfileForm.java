package et.epl.dto.players;

import et.epl.entity.enums.PreferredFoot;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Club-side profile editing of a player (director / manager of the player's club). */
@Getter
@Setter
public class PlayerProfileForm {

    @Min(value = 140, message = "{validation.profile.height}")
    @Max(value = 220, message = "{validation.profile.height}")
    private Integer heightCm;

    @Min(value = 40, message = "{validation.profile.weight}")
    @Max(value = 130, message = "{validation.profile.weight}")
    private Integer weightKg;

    private PreferredFoot preferredFoot;

    @Size(max = 500, message = "{validation.profile.bio}")
    private String bio;
}
