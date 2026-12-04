package et.epl.dto;

import et.epl.entity.enums.ExpenseCategory;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** Change the planned amount of one budget category for one season. */
@Getter
@Setter
@NoArgsConstructor
public class BudgetPlanForm {

    @NotBlank
    private String season;

    @NotNull
    private ExpenseCategory category;

    @NotNull(message = "{validation.budgetPlanForm.enterThePlannedAmount0}")
    @DecimalMin(value = "0.00", message = "{validation.budgetPlanForm.thePlannedAmountCannotBe}")
    @Digits(integer = 12, fraction = 2, message = "{validation.budgetPlanForm.enterAValidAmountMax}")
    private BigDecimal plannedAmount;
}
