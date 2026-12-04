package et.epl.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** admin/clubs: create (id null) or edit a club. The logo is a separate multipart field. */
@Getter
@Setter
@NoArgsConstructor
public class ClubForm {

    private Integer id;

    @NotBlank(message = "{validation.clubForm.theClubNameIsRequired}")
    @Size(max = 120, message = "{validation.clubForm.atMost120Characters}")
    private String name;

    @NotBlank(message = "{validation.clubForm.theCityIsRequired}")
    @Size(max = 80, message = "{validation.clubForm.atMost80Characters}")
    private String city;

    /** Home stadium (optional, but a licence check fails without one). */
    private Integer stadiumId;

    @Size(max = 120, message = "{validation.clubForm.atMost120Characters}")
    private String president;

    @Min(value = 1900, message = "{validation.clubForm.foundedYear1900OrLater}")
    @Max(value = 2100, message = "{validation.clubForm.foundedYearIsNotValid}")
    private Integer foundedYear;
}
