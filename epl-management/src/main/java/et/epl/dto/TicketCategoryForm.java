package et.epl.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** Stage 15A: a ticket category of a home fixture (director/ticketing). */
@Getter
@Setter
@NoArgsConstructor
public class TicketCategoryForm {

    @NotBlank(message = "{validation.ticketCategory.name}")
    @Size(max = 40, message = "{validation.ticketCategory.name}")
    private String name;

    @NotNull(message = "{validation.ticketCategory.price}")
    @DecimalMin(value = "1.00", message = "{validation.ticketCategory.price}")
    @Digits(integer = 8, fraction = 2, message = "{validation.ticketCategory.price}")
    private BigDecimal price;

    @NotNull(message = "{validation.ticketCategory.capacity}")
    @Min(value = 1, message = "{validation.ticketCategory.capacity}")
    @Max(value = 200000, message = "{validation.ticketCategory.capacity}")
    private Integer capacity;
}
