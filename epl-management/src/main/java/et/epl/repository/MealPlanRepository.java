package et.epl.repository;

import et.epl.entity.MealPlan;
import et.epl.entity.enums.MealDay;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MealPlanRepository extends JpaRepository<MealPlan, Integer> {

    // manager: nutrition page
    List<MealPlan> findByClubIdAndWeekStart(Integer clubId, LocalDate weekStart);

    Optional<MealPlan> findByClubIdAndWeekStartAndDay(Integer clubId, LocalDate weekStart, MealDay day);

    boolean existsByClubIdAndWeekStart(Integer clubId, LocalDate weekStart);
}
