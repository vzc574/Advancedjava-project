package et.epl.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** admin/discipline: an extra ban (e.g. violent conduct) or a reduction (e.g. appeal), reason required. */
@Getter
@Setter
@NoArgsConstructor
public class ManualBanForm {

    @NotNull(message = "{validation.manualBanForm.chooseAPlayer}")
    private Integer playerId;

    @NotNull(message = "{validation.manualBanForm.numberOfMatchesIsRequired}")
    @Min(value = 1, message = "{validation.manualBanForm.n1To20Matches}")
    @Max(value = 20, message = "{validation.manualBanForm.n1To20Matches}")
    private Integer matches;

    @NotBlank(message = "{validation.manualBanForm.aReasonIsRequired}")
    @Size(min = 5, max = 255, message = "{validation.manualBanForm.write5To255Characters}")
    private String reason;
}
