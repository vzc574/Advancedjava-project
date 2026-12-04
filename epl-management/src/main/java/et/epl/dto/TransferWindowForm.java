package et.epl.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/** admin/transfer-approvals: a new transfer window. */
@Getter
@Setter
@NoArgsConstructor
public class TransferWindowForm {

    @NotBlank(message = "{validation.transferWindowForm.enterTheSeasonEG}")
    @Pattern(regexp = "\\d{4}/\\d{2}", message = "{validation.transferWindowForm.theSeasonLooksLike2026}")
    private String season;

    @NotBlank(message = "{validation.transferWindowForm.enterANameEG}")
    @Size(max = 80, message = "{validation.transferWindowForm.theNameCanHaveAt}")
    private String name;

    @NotNull(message = "{validation.transferWindowForm.enterTheFirstDayOf}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @NotNull(message = "{validation.transferWindowForm.enterTheLastDayOf}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;
}
