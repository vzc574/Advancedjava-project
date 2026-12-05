package et.epl.entity;

import et.epl.entity.enums.AcademyPlayerStatus;
import et.epl.entity.enums.Position;
import et.epl.service.academy.AcademyEncryptedConverter;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Stage 17A: a youth player (mostly a MINOR). No public profile. Guardian data encrypted (AcademyEncryptedConverter); birth certificate and consent document in the PRIVATE folder. */
@Entity
@Table(name = "academy_players")
@Getter
@Setter
@NoArgsConstructor
public class AcademyPlayer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false, updatable = false)
    private Club club;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "team_id", nullable = false)
    private AcademyTeam team;

    @Column(name = "first_name", nullable = false, length = 60, updatable = false)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 60, updatable = false)
    private String lastName;

    @Column(name = "date_of_birth", nullable = false, updatable = false)
    private LocalDate dateOfBirth;

    @Column(name = "birth_document_path", nullable = false, length = 80, updatable = false)
    private String birthDocumentPath;

    @Convert(converter = AcademyEncryptedConverter.class)
    @Column(name = "guardian_name_encrypted", columnDefinition = "TEXT")
    private String guardianName;

    @Convert(converter = AcademyEncryptedConverter.class)
    @Column(name = "guardian_phone_encrypted", columnDefinition = "TEXT")
    private String guardianPhone;

    @Column(name = "school_name", length = 120)
    private String schoolName;

    @Enumerated(EnumType.STRING)
    @Column(name = "position", nullable = false)
    private Position position;

    @Column(name = "joined_date", nullable = false, updatable = false)
    private LocalDate joinedDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private AcademyPlayerStatus status;

    @Column(name = "consent_given", nullable = false)
    private boolean consentGiven;

    @Column(name = "consent_date")
    private LocalDate consentDate;

    @Column(name = "consent_document_path", length = 80)
    private String consentDocumentPath;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "promoted_player_id")
    private Player promotedPlayer;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public String fullName() {
        return firstName + " " + lastName;
    }
}
