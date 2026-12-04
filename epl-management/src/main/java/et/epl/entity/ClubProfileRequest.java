package et.epl.entity;

import et.epl.entity.enums.ProfileRequestStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
 * Table: club_profile_requests. A director asks for a new logo / colours / short description; the admin approves
 * (the values are copied to clubs) or rejects with a note. Never deleted. At most one PENDING request per club
 * (unique index on the generated column pending_club_id).
 */
@Entity
@Table(name = "club_profile_requests")
@Getter
@Setter
@NoArgsConstructor
public class ClubProfileRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false, updatable = false)
    private Club club;

    /** The NEW logo (already stored); null = keep the current logo. */
    @Column(name = "logo_url", length = 255)
    private String logoUrl;

    @Column(name = "primary_color", length = 7, columnDefinition = "CHAR(7)")
    private String primaryColor;

    @Column(name = "secondary_color", length = 7, columnDefinition = "CHAR(7)")
    private String secondaryColor;

    @Column(name = "short_description", length = 500)
    private String shortDescription;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ProfileRequestStatus status = ProfileRequestStatus.PENDING;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requested_by", nullable = false, updatable = false)
    private User requestedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private User reviewedBy;

    @Column(name = "review_note", length = 255)
    private String reviewNote;

    @Generated
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;
}
