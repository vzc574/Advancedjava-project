package et.epl.dto;

import et.epl.entity.enums.PaymentMethod;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Stage 15A: the club confirms a ticket payment received outside the system, with its reference. */
@Getter
@Setter
@NoArgsConstructor
public class TicketConfirmForm {

    @NotNull(message = "{validation.ticketConfirm.method}")
    private PaymentMethod method = PaymentMethod.TELEBIRR;

    @NotBlank(message = "{validation.ticketConfirm.reference}")
    @Size(min = 4, max = 80, message = "{validation.ticketConfirm.reference}")
    private String reference;
}
