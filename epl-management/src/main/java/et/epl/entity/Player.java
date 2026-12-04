package et.epl.entity;

import et.epl.entity.enums.PlayerStatus;
import et.epl.entity.enums.PreferredFoot;
import et.epl.entity.enums.Position;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A registered player. New players are PENDING until a league admin approves them.
 * Table: players
 */
@Entity
@Table(name = "players")
@Getter
@Setter
@NoArgsConstructor
public class Player {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "first_name", nullable = false, length = 60)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 60)
    private String lastName;

    @Column(name = "date_of_birth", nullable = false)
    private LocalDate dateOfBirth;

    @Column(name = "national_id", nullable = false, unique = true, length = 40)
    private String nationalId;

    @Column(name = "nationality", length = 60)
    private String nationality = "Ethiopian";

    // ---- added by migration_v2.sql ----
    @Column(name = "photo_url", length = 255)
    private String photoUrl;            // e.g. /uploads/players/3f2a....jpg (see ImageStorageService)

    @Column(name = "height_cm")
    private Integer heightCm;

    @Column(name = "weight_kg")
    private Integer weightKg;

    @Enumerated(EnumType.STRING)
    @Column(name = "preferred_foot")
    private PreferredFoot preferredFoot;

    /** Stage 13: short public text written by the club (plain text, max 500). */
    @Column(name = "bio", length = 500)
    private String bio;

    @Enumerated(EnumType.STRING)
    @Column(name = "position", nullable = false)
    private Position position;

    @Column(name = "shirt_number")
    private Integer shirtNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id")
    private Club club;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private PlayerStatus status = PlayerStatus.PENDING;

    // ---- added by migration_v2.sql: filled while status = INJURED ----
    @Column(name = "injury_description", length = 255)
    private String injuryDescription;

    @Column(name = "expected_return_date")
    private LocalDate expectedReturnDate;

    @Generated   // filled in by MySQL (DEFAULT CURRENT_TIMESTAMP) and read back after insert
    @Column(name = "registered_at", insertable = false, updatable = false)
    private LocalDateTime registeredAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by")
    private User approvedBy;
}
