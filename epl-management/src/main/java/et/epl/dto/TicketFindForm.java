package et.epl.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Stage 15A: "Find my tickets" - order code and the phone number used for the order. */
@Getter
@Setter
@NoArgsConstructor
public class TicketFindForm {

    @NotBlank(message = "{validation.ticket.orderCode}")
    @Size(max = 40, message = "{validation.ticket.orderCode}")
    private String orderCode;

    @NotBlank(message = "{validation.ticket.phone}")
    @Size(max = 20, message = "{validation.ticket.phone}")
    private String buyerPhone;
}
