package et.epl.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** admin/fixtures: generate a whole season with the round-robin circle method (preview first). */
@Getter
@Setter
@NoArgsConstructor
public class FixtureGenerateForm {

    @NotBlank(message = "{validation.fixtureGenerateForm.theSeasonIsRequired}")
    @Pattern(regexp = "\\d{4}/\\d{2}", message = "{validation.fixtureGenerateForm.seasonLike202728}")
    private String season;

    @NotNull(message = "{validation.fixtureGenerateForm.theDateOfTheFirst}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate firstMatchDate;

    @NotNull(message = "{validation.fixtureGenerateForm.daysBetweenMatchWeeksAre}")
    @Min(value = 1, message = "{validation.fixtureGenerateForm.n1To30Days}")
    @Max(value = 30, message = "{validation.fixtureGenerateForm.n1To30Days}")
    private Integer daysBetweenWeeks = 7;

    /** Kick-off times, comma separated, e.g. "16:00,19:00": the matches of a week use them in turn. */
    @NotBlank(message = "{validation.fixtureGenerateForm.atLeastOneKickOff}")
    @Pattern(regexp = "\\s*([01]\\d|2[0-3]):[0-5]\\d\\s*(,\\s*([01]\\d|2[0-3]):[0-5]\\d\\s*)*",
            message = "{validation.fixtureGenerateForm.kickOffTimesLike16}")
    private String kickOffTimes = "16:00,19:00";

    @NotNull(message = "{validation.fixtureGenerateForm.chooseTheClubs}")
    @Size(min = 2, message = "{validation.fixtureGenerateForm.chooseAtLeast2Clubs}")
    private List<Integer> clubIds = new ArrayList<>();
}
