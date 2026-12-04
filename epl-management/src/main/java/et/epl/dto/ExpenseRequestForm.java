package et.epl.dto;

import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.PaymentMethod;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;

/** A spending request (manager/expense-requests and director/expenses). The receipt file is optional. */
@Getter
@Setter
@NoArgsConstructor
public class ExpenseRequestForm {

    @NotNull(message = "{validation.expenseRequestForm.chooseACategory}")
    private ExpenseCategory category;

    @NotBlank(message = "{validation.expenseRequestForm.describeWhatTheMoneyIs}")
    @Size(max = 255, message = "{validation.expenseRequestForm.theDescriptionCanHaveAt}")
    private String description;

    @NotNull(message = "{validation.expenseRequestForm.enterTheAmount}")
    @DecimalMin(value = "0.01", message = "{validation.expenseRequestForm.theAmountMustBeMore}")
    @Digits(integer = 12, fraction = 2, message = "{validation.expenseRequestForm.enterAValidAmountMax}")
    private BigDecimal amount;

    @NotNull(message = "{validation.expenseRequestForm.chooseThePaymentMethod}")
    private PaymentMethod paymentMethod;

    /** JPG, PNG or PDF, max 5 MB (checked by ImageStorageService). */
    private MultipartFile receipt;
}
