package et.epl.dto;

import et.epl.entity.enums.CardType;
import et.epl.entity.enums.GoalType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * admin/match-sheet/{fixtureId}: the whole result of one match.
 * home / away: one row per squad player (role "" = not on the sheet, STARTER or SUB).
 * goals / cards: rows without a player are ignored (empty rows of the form).
 * All football rules (11 starters, goals = score, cards ...) are checked in MatchResultService.
 */
@Getter
@Setter
@NoArgsConstructor
public class MatchSheetForm {

    @NotNull(message = "{validation.matchSheetForm.theHomeScoreIsRequired}")
    @Min(value = 0, message = "{validation.matchSheetForm.score0To30}")
    @Max(value = 30, message = "{validation.matchSheetForm.score0To30}")
    private Integer homeScore;

    @NotNull(message = "{validation.matchSheetForm.theAwayScoreIsRequired}")
    @Min(value = 0, message = "{validation.matchSheetForm.score0To30}")
    @Max(value = 30, message = "{validation.matchSheetForm.score0To30}")
    private Integer awayScore;

    @Min(value = 0, message = "{validation.matchSheetForm.attendanceCannotBeNegative}")
    @Max(value = 200000, message = "{validation.matchSheetForm.attendanceIsTooLarge}")
    private Integer attendance;

    @Valid
    private List<LineupRow> home = new ArrayList<>();

    @Valid
    private List<LineupRow> away = new ArrayList<>();

    @Valid
    private List<GoalRow> goals = new ArrayList<>();

    @Valid
    private List<CardRow> cards = new ArrayList<>();

    /** Required only when a saved result is edited. */
    @Size(max = 255, message = "{validation.matchSheetForm.atMost255Characters}")
    private String editReason;

    /** Stage 16B: admin override (reason) to select players without a valid pre-season checkup. */
    @Size(max = 255, message = "{validation.matchSheetForm.atMost255Characters}")
    private String checkupOverride;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class LineupRow {
        private Integer playerId;
        /** "", "STARTER" or "SUB". */
        private String role = "";
        @Min(value = 0, message = "{validation.matchSheetForm.minutes0To120}")
        @Max(value = 120, message = "{validation.matchSheetForm.minutes0To120}")
        private Integer minutes;
        @Min(value = 0, message = "{validation.matchSheetForm.shotsOnTargetCannotBe}")
        @Max(value = 50, message = "{validation.matchSheetForm.tooManyShotsOnTarget}")
        private Integer shotsOnTarget;
        @Min(value = 0, message = "{validation.matchSheetForm.savesCannotBeNegative}")
        @Max(value = 50, message = "{validation.matchSheetForm.tooManySaves}")
        private Integer saves;

        public boolean onSheet() {
            return "STARTER".equals(role) || "SUB".equals(role);
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class GoalRow {
        private Integer minute;
        private Integer scorerId;
        private Integer assistId;
        private GoalType type = GoalType.NORMAL;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class CardRow {
        private Integer playerId;
        private Integer minute;
        private CardType type = CardType.YELLOW;
    }
}
