package et.epl.entity;

import et.epl.entity.enums.MealDay;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The meals for one day of a club's weekly meal plan.
 * Table: meal_plans
 */
@Entity
@Table(name = "meal_plans")
@Getter
@Setter
@NoArgsConstructor
public class MealPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @Column(name = "week_start", nullable = false)
    private LocalDate weekStart;

    @Enumerated(EnumType.STRING)
    @Column(name = "day", nullable = false)
    private MealDay day;

    @Column(name = "breakfast", length = 150)
    private String breakfast;

    @Column(name = "lunch", length = 150)
    private String lunch;

    @Column(name = "dinner", length = 150)
    private String dinner;

    @Column(name = "cost_per_player", nullable = false, precision = 10, scale = 2)
    private BigDecimal costPerPlayer;
}
