package et.epl.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.time.LocalTime;

/** admin/fixtures: one fixture created by hand. The stadium defaults to the home club's stadium. */
@Getter
@Setter
@NoArgsConstructor
public class FixtureForm {

    @NotBlank(message = "{validation.fixtureForm.theSeasonIsRequired}")
    @Pattern(regexp = "\\d{4}/\\d{2}", message = "{validation.fixtureForm.seasonLike202627}")
    private String season;

    @NotNull(message = "{validation.fixtureForm.theMatchWeekIsRequired}")
    @Min(value = 1, message = "{validation.fixtureForm.week1OrLater}")
    @Max(value = 60, message = "{validation.fixtureForm.weekIsTooLarge}")
    private Integer week;

    @NotNull(message = "{validation.fixtureForm.chooseTheHomeClub}")
    private Integer homeClubId;

    @NotNull(message = "{validation.fixtureForm.chooseTheAwayClub}")
    private Integer awayClubId;

    @NotNull(message = "{validation.fixtureForm.theDateIsRequired}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate date;

    @NotNull(message = "{validation.fixtureForm.theKickOffTimeIs}")
    @DateTimeFormat(pattern = "HH:mm")
    private LocalTime time;

    /** Optional: another stadium than the home club's. */
    private Integer stadiumId;
}
