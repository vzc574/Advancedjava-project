package et.epl.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/** "Record payment received" for a commercial payment or an ad space sale. */
@Getter
@Setter
@NoArgsConstructor
public class PaymentReceivedForm {

    @NotNull(message = "{validation.paymentReceivedForm.enterTheDateTheMoney}")
    @PastOrPresent(message = "{validation.paymentReceivedForm.theReceivedDateCannotBe}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate receivedDate;

    @NotBlank(message = "{validation.paymentReceivedForm.enterTheBankReference}")
    @Size(max = 80, message = "{validation.paymentReceivedForm.theReferenceCanHaveAt}")
    private String reference;
}
