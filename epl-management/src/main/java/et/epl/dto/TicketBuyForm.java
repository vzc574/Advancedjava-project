package et.epl.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Stage 15A: a fan buys tickets (public page /tickets/fixture/{id}). The per-order limit is checked by the service. */
@Getter
@Setter
@NoArgsConstructor
public class TicketBuyForm {

    @NotNull(message = "{validation.ticket.category}")
    private Integer categoryId;

    @NotNull(message = "{validation.ticket.quantity}")
    @Min(value = 1, message = "{validation.ticket.quantity}")
    @Max(value = 20, message = "{validation.ticket.quantity}")
    private Integer quantity = 1;

    @NotBlank(message = "{validation.ticket.name}")
    @Size(min = 2, max = 120, message = "{validation.ticket.name}")
    private String buyerName;

    /** +2519XXXXXXXX or 09XXXXXXXX (spaces allowed). */
    @NotBlank(message = "{validation.ticket.phone}")
    @Pattern(regexp = "^\\s*(\\+251\\s*9|09)[\\d\\s-]{8,12}$", message = "{validation.ticket.phone}")
    private String buyerPhone;

    @Email(message = "{validation.ticket.email}")
    @Size(max = 120, message = "{validation.ticket.email}")
    private String buyerEmail;
}
