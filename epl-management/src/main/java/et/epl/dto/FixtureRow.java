package et.epl.dto;

import et.epl.entity.enums.FixtureStatus;

import java.time.LocalDateTime;

/** One fixture for display (public fixtures page, home page, dashboards). matchDate is Ethiopian local time. */
public record FixtureRow(
        Integer id,
        String season,
        Integer week,
        LocalDateTime matchDate,
        Integer homeClubId,
        String homeClubName,
        Integer awayClubId,
        String awayClubName,
        Integer homeScore,
        Integer awayScore,
        String stadiumName,
        FixtureStatus status) {

    public boolean isPlayed() {
        return status == FixtureStatus.PLAYED && homeScore != null && awayScore != null;
    }

    /** "2 - 1" for a played match, "vs" otherwise. */
    public String scoreText() {
        return isPlayed() ? homeScore + " - " + awayScore : "vs";
    }
}
