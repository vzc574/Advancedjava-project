package et.epl.entity;

import et.epl.entity.enums.FixtureStatus;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * A league match. Scores and attendance stay null until the match is played.
 * Table: fixtures
 */
@Entity
@Table(name = "fixtures")
@Getter
@Setter
@NoArgsConstructor
public class Fixture {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "season", nullable = false, length = 9)
    private String season;

    @Column(name = "week", nullable = false)
    private Integer week;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "home_club_id", nullable = false)
    private Club homeClub;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "away_club_id", nullable = false)
    private Club awayClub;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stadium_id")
    private Stadium stadium;

    @Column(name = "match_date", nullable = false)
    private LocalDateTime matchDate;

    @Column(name = "home_score")
    private Integer homeScore;

    @Column(name = "away_score")
    private Integer awayScore;

    @Column(name = "attendance")
    private Integer attendance;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private FixtureStatus status = FixtureStatus.SCHEDULED;

    /** Stage 11: who entered the result, when, and why it was edited (null until a result is entered). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "result_entered_by")
    private User resultEnteredBy;

    @Column(name = "result_entered_at")
    private LocalDateTime resultEnteredAt;

    @Column(name = "result_edit_reason", length = 255)
    private String resultEditReason;

    /** Reason of the last reschedule or postponement. */
    @Column(name = "schedule_note", length = 255)
    private String scheduleNote;

    /** Stage 15A: the home club's director opened the ticket sale of this fixture (director/ticketing). */
    @Column(name = "ticket_sales_open", nullable = false)
    private Boolean ticketSalesOpen = Boolean.FALSE;
}
