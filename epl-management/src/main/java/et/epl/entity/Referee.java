package et.epl.entity;

import et.epl.entity.enums.RefereeGrade;
import et.epl.entity.enums.RefereeStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A match official (Stage 16A). Table: referees. Only grade, home city and status can change. */
@Entity
@Table(name = "referees")
@Getter
@Setter
@NoArgsConstructor
public class Referee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(name = "licence_no", nullable = false, length = 30, updatable = false)
    private String licenceNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "grade", nullable = false)
    private RefereeGrade grade;

    @Column(name = "home_city", nullable = false, length = 60)
    private String homeCity;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private RefereeStatus status = RefereeStatus.ACTIVE;
}
