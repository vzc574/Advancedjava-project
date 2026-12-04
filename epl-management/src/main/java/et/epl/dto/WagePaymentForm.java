package et.epl.dto;

import et.epl.entity.enums.PaymentMethod;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * "Record a payment" on director/wages. The status is NOT in this form: WagePaymentService calculates it.
 * "Reference required for BANK, TELEBIRR and CHAPA" and "not more than the amount due" are checked in the service.
 */
@Getter
@Setter
@NoArgsConstructor
public class WagePaymentForm {

    @NotNull(message = "{validation.wagePaymentForm.enterTheAmountPaid}")
    @DecimalMin(value = "0.01", message = "{validation.wagePaymentForm.theAmountMustBeMore}")
    @Digits(integer = 10, fraction = 2, message = "{validation.wagePaymentForm.enterAValidAmountMax}")
    private BigDecimal amount;

    @NotNull(message = "{validation.wagePaymentForm.enterThePaymentDate}")
    @PastOrPresent(message = "{validation.wagePaymentForm.thePaymentDateCannotBe}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate paymentDate;

    @NotNull(message = "{validation.wagePaymentForm.chooseThePaymentMethod}")
    private PaymentMethod method;

    @Size(max = 80, message = "{validation.wagePaymentForm.theReferenceCanHaveAt}")
    private String reference;
}
