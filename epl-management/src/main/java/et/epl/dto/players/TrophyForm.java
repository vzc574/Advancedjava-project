package et.epl.dto.players;

import et.epl.entity.enums.TrophyType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** admin/trophies: create (id null) or edit a trophy. */
@Getter
@Setter
public class TrophyForm {

    private Integer id;

    @NotBlank(message = "{validation.trophy.name}")
    @Size(max = 120, message = "{validation.trophy.name}")
    private String name;

    @NotNull(message = "{validation.required}")
    private TrophyType type;

    @Size(max = 255, message = "{validation.trophy.description}")
    private String description;
}
