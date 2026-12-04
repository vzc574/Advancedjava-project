package et.epl.dto;

import et.epl.entity.enums.Position;
import et.epl.entity.enums.PreferredFoot;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/** director/contracts "Register a new player": the player is PENDING until the league admin approves him. No club field. */
@Getter
@Setter
public class PlayerRegistrationForm {

    @NotBlank(message = "{validation.required}")
    @Size(max = 60, message = "{validation.size.max}")
    private String firstName;

    @NotBlank(message = "{validation.required}")
    @Size(max = 60, message = "{validation.size.max}")
    private String lastName;

    @NotNull(message = "{validation.date.required}")
    @Past(message = "{validation.player.dobPast}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dateOfBirth;

    @NotBlank(message = "{validation.required}")
    @Pattern(regexp = "[A-Za-z0-9/\\-]{4,40}", message = "{validation.player.nationalId}")
    private String nationalId;

    @Size(max = 60, message = "{validation.size.max}")
    private String nationality = "Ethiopian";

    @NotNull(message = "{validation.required}")
    private Position position;

    @NotNull(message = "{validation.required}")
    @Min(value = 1, message = "{validation.player.shirt}")
    @Max(value = 99, message = "{validation.player.shirt}")
    private Integer shirtNumber;

    private PreferredFoot preferredFoot;

    @Min(value = 120, message = "{validation.player.height}")
    @Max(value = 230, message = "{validation.player.height}")
    private Integer heightCm;

    @Min(value = 40, message = "{validation.player.weight}")
    @Max(value = 150, message = "{validation.player.weight}")
    private Integer weightKg;
}
