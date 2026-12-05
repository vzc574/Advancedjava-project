package et.epl.dto;

import et.epl.entity.enums.IntegrityCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Stage 16A: an integrity report (the evidence file is a separate multipart parameter). */
@Getter
@Setter
public class IntegrityReportForm {

    @NotNull(message = "{validation.required}")
    private IntegrityCategory category;

    private Integer fixtureId;

    @NotBlank(message = "{validation.required}")
    @Size(min = 20, max = 5000, message = "{validation.integrity.description}")
    private String description;

    @Size(max = 200, message = "{validation.integrity.contact}")
    private String contact;

    /** Logged-in users only: also store who I am (encrypted, only the league admin sees it). */
    private boolean identify;
}
