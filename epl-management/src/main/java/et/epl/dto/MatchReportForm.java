package et.epl.dto;

import et.epl.entity.enums.CardType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/** Stage 16A: the MAIN referee's match report. Empty card rows (no player) are ignored. */
@Getter
@Setter
public class MatchReportForm {

    @NotNull(message = "{validation.required}")
    @Min(value = 0, message = "{validation.referee.score.goals}")
    @Max(value = 30, message = "{validation.referee.score.goals}")
    private Integer homeScore;

    @NotNull(message = "{validation.required}")
    @Min(value = 0, message = "{validation.referee.score.goals}")
    @Max(value = 30, message = "{validation.referee.score.goals}")
    private Integer awayScore;

    @Size(max = 5000, message = "{validation.referee.reportText}")
    private String incidents;

    @Size(max = 5000, message = "{validation.referee.reportText}")
    private String crowdIssues;

    @Valid
    private List<CardRow> cards = new ArrayList<>();

    @Getter
    @Setter
    public static class CardRow {

        private Integer playerId;

        @Min(value = 1, message = "{validation.referee.minute}")
        @Max(value = 130, message = "{validation.referee.minute}")
        private Integer minute;

        private CardType type;

        @Size(max = 150, message = "{validation.referee.cardReason}")
        private String reason;

        public boolean isEmpty() {
            return playerId == null;
        }
    }
}
