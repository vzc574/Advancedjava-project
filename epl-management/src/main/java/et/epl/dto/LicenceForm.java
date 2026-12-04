package et.epl.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import et.epl.entity.enums.LicenceStatus;

/** admin/clubs: the admin's licence decision. The note is always required. */
@Getter
@Setter
@NoArgsConstructor
public class LicenceForm {

    @NotNull(message = "{validation.licenceForm.chooseALicenceStatus}")
    private LicenceStatus status;

    @NotBlank(message = "{validation.licenceForm.aNoteIsRequired}")
    @Size(min = 5, max = 255, message = "{validation.licenceForm.write5To255Characters}")
    private String note;
}
