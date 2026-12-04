package et.epl.dto;

import et.epl.entity.enums.MealDay;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** The weekly meal plan grid: 7 days x breakfast / lunch / dinner + cost per player for the day. */
@Getter
@Setter
public class MealWeekForm {

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate weekStart;

    private List<Day> days = new ArrayList<>();

    public MealWeekForm() {
        for (MealDay d : MealDay.values()) {
            Day day = new Day();
            day.setDay(d);
            days.add(day);
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Day {
        private MealDay day;
        private String breakfast;
        private String lunch;
        private String dinner;
        private BigDecimal costPerPlayer;
    }
}
