package et.epl.dto;

import et.epl.entity.enums.Position;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;

/** Stage 17A: register a youth player. Birth certificate REQUIRED; consent needed for minors before selection. */
@Getter
@Setter
public class AcademyPlayerForm {

    @NotNull(message = "{validation.required}")
    private Integer teamId;

    @NotBlank(message = "{validation.required}")
    @Size(max = 60, message = "{validation.academy.name}")
    private String firstName;

    @NotBlank(message = "{validation.required}")
    @Size(max = 60, message = "{validation.academy.name}")
    private String lastName;

    @NotNull(message = "{validation.required}")
    @Past(message = "{validation.academy.birth}")
    private LocalDate dateOfBirth;

    @NotNull(message = "{validation.required}")
    private Position position;

    @NotNull(message = "{validation.required}")
    @PastOrPresent(message = "{validation.academy.joined}")
    private LocalDate joinedDate;

    @Size(max = 120, message = "{validation.academy.guardian}")
    private String guardianName;

    @Size(max = 30, message = "{validation.academy.phone}")
    @Pattern(regexp = "^$|^[+0-9 ()-]{7,30}$", message = "{validation.academy.phone}")
    private String guardianPhone;

    @Size(max = 120, message = "{validation.academy.school}")
    private String schoolName;

    private boolean consentGiven;

    @PastOrPresent(message = "{validation.academy.consentDate}")
    private LocalDate consentDate;

    private MultipartFile birthDocument;

    private MultipartFile consentDocument;
}
