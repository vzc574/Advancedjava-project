package et.epl.entity;


import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Stage 17A: time at a club academy, keyed by hashes (no names): training compensation and age-fraud checks. */
@Entity
@Table(name = "academy_history")
@Getter
@Setter
@NoArgsConstructor
public class AcademyHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "person_key", nullable = false, length = 64, updatable = false, columnDefinition = "CHAR(64)")
    private String personKey;

    @Column(name = "name_key", nullable = false, length = 64, updatable = false, columnDefinition = "CHAR(64)")
    private String nameKey;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false, updatable = false)
    private Club club;

    @Column(name = "from_date", nullable = false, updatable = false)
    private LocalDate fromDate;

    @Column(name = "to_date")
    private LocalDate toDate;
}
