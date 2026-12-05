package et.epl.dto;

import et.epl.entity.enums.Position;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;

/** Stage 17A: change team, guardian data, school, position or consent of a youth player (name and birth date stay). */
@Getter
@Setter
public class AcademyPlayerEditForm {

    @NotNull(message = "{validation.required}")
    private Integer teamId;

    @NotNull(message = "{validation.required}")
    private Position position;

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

    private MultipartFile consentDocument;
}
