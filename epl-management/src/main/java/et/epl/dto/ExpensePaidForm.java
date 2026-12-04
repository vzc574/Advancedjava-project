package et.epl.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;

/** "Mark as paid" for an APPROVED expense. A receipt is required for CASH (checked in ExpenseService). */
@Getter
@Setter
@NoArgsConstructor
public class ExpensePaidForm {

    @NotBlank(message = "{validation.expensePaidForm.enterThePaymentReference}")
    @Size(max = 80, message = "{validation.expensePaidForm.theReferenceCanHaveAt}")
    private String paymentReference;

    @NotNull(message = "{validation.expensePaidForm.enterTheDateItWas}")
    @PastOrPresent(message = "{validation.expensePaidForm.thePaidDateCannotBe}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate paidDate;

    private MultipartFile receipt;
}
