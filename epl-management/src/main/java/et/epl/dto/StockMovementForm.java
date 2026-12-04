package et.epl.dto;

import et.epl.entity.enums.MovementType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One stock movement. person = "P12" (player 12) or "U5" (staff user 5) for ISSUED / RETURNED.
 * expenseId: optional paid EQUIPMENT expense for IN. reason: required for LOST.
 */
@Getter
@Setter
@NoArgsConstructor
public class StockMovementForm {

    @NotNull(message = "{validation.stockMovementForm.chooseTheItem}")
    private Integer itemId;

    @NotNull(message = "{validation.stockMovementForm.chooseTheMovementType}")
    private MovementType type;

    @NotNull(message = "{validation.stockMovementForm.enterTheQuantity}")
    @Min(value = 1, message = "{validation.stockMovementForm.theQuantityMustBeAt}")
    @Max(value = 100000, message = "{validation.stockMovementForm.thatIsTooMany}")
    private Integer quantity;

    private String person;

    private Integer expenseId;

    @Size(max = 255, message = "{validation.stockMovementForm.theReasonCanHaveAt}")
    private String reason;

    @Size(max = 255, message = "{validation.stockMovementForm.theNoteCanHaveAt}")
    private String note;
}
