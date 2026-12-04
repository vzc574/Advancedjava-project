package et.epl.entity;

import et.epl.entity.enums.LicenceStatus;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;

import java.time.LocalDateTime;

/**
 * A Premier League club.
 * Table: clubs
 */
@Entity
@Table(name = "clubs")
@Getter
@Setter
@NoArgsConstructor
public class Club {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "name", nullable = false, unique = true, length = 120)
    private String name;

    @Column(name = "city", nullable = false, length = 80)
    private String city;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stadium_id")
    private Stadium stadium;

    @Column(name = "president", length = 120)
    private String president;

    @Column(name = "founded_year")
    private Integer foundedYear;

    @Column(name = "logo_url", length = 255)
    private String logoUrl;

    /** Club colours "#RRGGBB" (accent border on the public pages); changed only through an approved profile request. */
    @Column(name = "primary_color", length = 7, columnDefinition = "CHAR(7)")
    private String primaryColor;

    @Column(name = "secondary_color", length = 7, columnDefinition = "CHAR(7)")
    private String secondaryColor;

    @Column(name = "short_description", length = 500)
    private String shortDescription;

    @Enumerated(EnumType.STRING)
    @Column(name = "licence_status")
    private LicenceStatus licenceStatus = LicenceStatus.PENDING;

    @Generated   // filled in by MySQL (DEFAULT CURRENT_TIMESTAMP) and read back after insert
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    /** The note of the last licence decision (required) and when it was made. */
    @Column(name = "licence_note", length = 255)
    private String licenceNote;

    @Column(name = "licence_updated_at")
    private LocalDateTime licenceUpdatedAt;
}
