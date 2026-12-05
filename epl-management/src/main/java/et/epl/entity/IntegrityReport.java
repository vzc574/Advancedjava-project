package et.epl.entity;

import et.epl.entity.enums.IntegrityCategory;
import et.epl.entity.enums.IntegrityStatus;
import et.epl.service.integrity.EncryptedStringConverter;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * A report of match-fixing, bribery, betting or threats (Stage 16A). Table: integrity_reports.
 * The reporter's identity and contact are stored ENCRYPTED (AES-GCM, {@link EncryptedStringConverter}) in
 * reporter_contact_encrypted and shown only to ADMIN; reporter_user_id stays NULL (a plain user id would reveal who
 * reported to anybody who can read the table). Only status, outcome note and updated_at can change.
 */
@Entity
@Table(name = "integrity_reports")
@Getter
@Setter
@NoArgsConstructor
public class IntegrityReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "tracking_code", nullable = false, length = 20, updatable = false)
    private String trackingCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fixture_id", updatable = false)
    private Fixture fixture;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reporter_user_id", updatable = false)
    private User reporterUser;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "reporter_contact_encrypted", length = 1024, updatable = false)
    private String reporterContact;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, updatable = false)
    private IntegrityCategory category;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT", updatable = false)
    private String description;

    @Column(name = "evidence_path", length = 80, updatable = false)
    private String evidencePath;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private IntegrityStatus status = IntegrityStatus.RECEIVED;

    @Column(name = "outcome_note", length = 1000)
    private String outcomeNote;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
