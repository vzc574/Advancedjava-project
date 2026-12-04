package et.epl.service;

import et.epl.dto.ClubMatch;
import et.epl.dto.FixtureRow;

/** Turns a fixture into "the match from one club's point of view". */
public final class ClubMatches {

    private ClubMatches() {
    }

    public static ClubMatch of(FixtureRow f, Integer clubId) {
        boolean home = f.homeClubId().equals(clubId);
        Integer goalsFor = f.isPlayed() ? (home ? f.homeScore() : f.awayScore()) : null;
        Integer goalsAgainst = f.isPlayed() ? (home ? f.awayScore() : f.homeScore()) : null;
        String result = f.isPlayed() ? StandingsCalculator.result(goalsFor, goalsAgainst) : null;
        return new ClubMatch(f.id(), f.week(), f.matchDate(), home ? f.awayClubId() : f.homeClubId(),
                home ? f.awayClubName() : f.homeClubName(), home, f.stadiumName(), goalsFor, goalsAgainst, result);
    }
}
