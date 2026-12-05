package et.epl.entity;

import et.epl.entity.enums.InjurySeverity;
import et.epl.entity.enums.MedicalRecordType;
import et.epl.service.medical.MedicalEncryptedConverter;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Stage 16B: a medical record of a player (injury, illness, checkup, surgery). MOST SENSITIVE DATA.
 * diagnosis and treatment are stored encrypted (AES-GCM, {@link MedicalEncryptedConverter}); only MEDICAL staff of the
 * club and the player himself see them. club = the club whose medical staff wrote it (stays when the player leaves).
 */
@Entity
@Table(name = "medical_records")
@Getter
@Setter
@NoArgsConstructor
public class MedicalRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false, updatable = false)
    private Player player;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false, updatable = false)
    private Club club;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false)
    private MedicalRecordType type;

    @Column(name = "record_date", nullable = false, updatable = false)
    private LocalDate recordDate;

    @Column(name = "body_part", length = 60)
    private String bodyPart;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity")
    private InjurySeverity severity;

    @Convert(converter = MedicalEncryptedConverter.class)
    @Column(name = "diagnosis_encrypted", columnDefinition = "TEXT")
    private String diagnosis;

    @Convert(converter = MedicalEncryptedConverter.class)
    @Column(name = "treatment_encrypted", columnDefinition = "TEXT")
    private String treatment;

    @Column(name = "expected_return")
    private LocalDate expectedReturn;

    @Column(name = "actual_return")
    private LocalDate actualReturn;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false, updatable = false)
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** An injury, illness or surgery the player has not returned from yet. */
    public boolean isOpen() {
        return type != MedicalRecordType.CHECKUP && actualReturn == null;
    }
}
