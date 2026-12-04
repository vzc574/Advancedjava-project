package et.epl.dto;

import et.epl.entity.enums.InventoryCategory;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** New item in the club store. The starting quantity is recorded as an IN movement. */
@Getter
@Setter
@NoArgsConstructor
public class InventoryItemForm {

    @NotBlank(message = "{validation.inventoryItemForm.enterTheItemName}")
    @Size(max = 120, message = "{validation.inventoryItemForm.theNameCanHaveAt}")
    private String itemName;

    @NotNull(message = "{validation.inventoryItemForm.chooseTheCategory}")
    private InventoryCategory category;

    @NotNull(message = "{validation.inventoryItemForm.enterTheMinimumQuantity}")
    @Min(value = 0, message = "{validation.inventoryItemForm.theMinimumCannotBeNegative}")
    @Max(value = 100000, message = "{validation.inventoryItemForm.thatIsTooMany}")
    private Integer minQuantity;

    @Min(value = 0, message = "{validation.inventoryItemForm.theQuantityCannotBeNegative}")
    @Max(value = 100000, message = "{validation.inventoryItemForm.thatIsTooMany}")
    private Integer initialQuantity;
}
