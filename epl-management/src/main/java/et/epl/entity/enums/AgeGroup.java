package et.epl.entity.enums;

import java.time.LocalDate;
import java.time.Period;

/**
 * MySQL ENUM column academy_teams.age_group (Stage 17A). U17 = UNDER 17 on 1 January of the season year (the first year
 * of "2026/27", i.e. 1 January 2026).
 */
public enum AgeGroup {
    U13(13), U15(15), U17(17), U20(20);

    private final int limit;

    AgeGroup(int limit) {
        this.limit = limit;
    }

    public int getLimit() {
        return limit;
    }

    /** 1 January of the season year: "2026/27" -> 2026-01-01. */
    public static LocalDate cutOff(String season) {
        return LocalDate.of(Integer.parseInt(season.substring(0, 4)), 1, 1);
    }

    /** Age in full years on the cut-off date of the season. */
    public static int ageOnCutOff(LocalDate dateOfBirth, String season) {
        LocalDate cut = cutOff(season);
        return dateOfBirth.isAfter(cut) ? 0 : Period.between(dateOfBirth, cut).getYears();
    }

    /** Eligible = under the limit on the cut-off date. */
    public boolean eligible(LocalDate dateOfBirth, String season) {
        return ageOnCutOff(dateOfBirth, season) < limit;
    }
}
