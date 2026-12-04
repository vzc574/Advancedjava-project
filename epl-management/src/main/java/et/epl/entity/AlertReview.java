package et.epl.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;

import java.time.LocalDateTime;

/**
 * Table: alert_reviews (INSERT ONLY). The government marked the alert with this key as reviewed.
 * club is null for league-level alerts (e.g. the league TV contract).
 */
@Entity
@Table(name = "alert_reviews")
@Getter
@Setter
@NoArgsConstructor
public class AlertReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "alert_key", nullable = false, unique = true, length = 120, updatable = false)
    private String alertKey;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id", updatable = false)
    private Club club;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reviewed_by", nullable = false, updatable = false)
    private User reviewedBy;

    @Column(name = "note", nullable = false, length = 255, updatable = false)
    private String note;

    @Generated
    @Column(name = "reviewed_at", insertable = false, updatable = false)
    private LocalDateTime reviewedAt;
}
