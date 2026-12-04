package et.epl.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * director/club-profile: the requested logo (a separate file part), colours and short description.
 * Empty = keep the current value. There is NO name field: only the admin renames a club (admin/clubs).
 */
@Getter
@Setter
public class ClubProfileRequestForm {

    @Pattern(regexp = "^$|^#[0-9A-Fa-f]{6}$", message = "{validation.color}")
    private String primaryColor;

    @Pattern(regexp = "^$|^#[0-9A-Fa-f]{6}$", message = "{validation.color}")
    private String secondaryColor;

    @Size(max = 500, message = "{validation.size.max}")
    private String shortDescription;
}
