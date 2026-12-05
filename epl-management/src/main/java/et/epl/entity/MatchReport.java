package et.epl.entity;

import et.epl.entity.enums.MatchReportStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** The MAIN referee's report of a match (Stage 16A), one per fixture. Only the admin's verification changes it. */
@Entity
@Table(name = "match_reports")
@Getter
@Setter
@NoArgsConstructor
public class MatchReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "fixture_id", nullable = false, updatable = false)
    private Fixture fixture;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "referee_id", nullable = false, updatable = false)
    private Referee referee;

    @Column(name = "submitted_at", nullable = false, updatable = false)
    private LocalDateTime submittedAt;

    @Column(name = "home_score", nullable = false, updatable = false)
    private Integer homeScore;

    @Column(name = "away_score", nullable = false, updatable = false)
    private Integer awayScore;

    @Column(name = "incidents", columnDefinition = "TEXT", updatable = false)
    private String incidents;

    @Column(name = "crowd_issues", columnDefinition = "TEXT", updatable = false)
    private String crowdIssues;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private MatchReportStatus status = MatchReportStatus.SUBMITTED;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "verified_by")
    private User verifiedBy;

    @Column(name = "verified_at")
    private LocalDateTime verifiedAt;

    @OneToMany(mappedBy = "report", cascade = CascadeType.PERSIST)
    @OrderBy("minute")
    private List<MatchReportCard> cards = new ArrayList<>();
}
