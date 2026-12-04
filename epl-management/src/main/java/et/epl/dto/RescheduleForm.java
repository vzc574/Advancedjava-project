package et.epl.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.time.LocalTime;

/** admin/fixtures: new date and kick-off of a fixture, with a required reason. */
@Getter
@Setter
@NoArgsConstructor
public class RescheduleForm {

    @NotNull(message = "{validation.rescheduleForm.theNewDateIsRequired}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate date;

    @NotNull(message = "{validation.rescheduleForm.theKickOffTimeIs}")
    @DateTimeFormat(pattern = "HH:mm")
    private LocalTime time;

    @NotBlank(message = "{validation.rescheduleForm.aReasonIsRequired}")
    @Size(min = 5, max = 255, message = "{validation.rescheduleForm.write5To255Characters}")
    private String reason;
}
