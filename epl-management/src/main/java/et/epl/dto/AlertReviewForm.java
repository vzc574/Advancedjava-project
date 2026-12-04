package et.epl.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** government/reports: mark one alert as reviewed (insert only). */
@Getter
@Setter
@NoArgsConstructor
public class AlertReviewForm {

    @NotBlank(message = "{validation.alertReviewForm.theAlertIsMissing}")
    @Size(max = 120)
    private String alertKey;

    @NotBlank(message = "{validation.alertReviewForm.aReviewNoteIsRequired}")
    @Size(min = 5, max = 255, message = "{validation.alertReviewForm.write5To255Characters}")
    private String note;
}
