package et.epl.dto;

import et.epl.entity.enums.PaymentSchedule;
import et.epl.entity.enums.SponsorshipType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;

/** New sponsorship / kit supplier contract (director) or league TV contract (admin). */
@Getter
@Setter
@NoArgsConstructor
public class ContractForm {

    @NotBlank(message = "{validation.contractForm.enterTheSponsorBroadcasterName}")
    @Size(max = 120, message = "{validation.contractForm.theNameCanHaveAt}")
    private String sponsorName;

    /** Set by the page (sponsorship tab: SHIRT / STADIUM / ADVERTISING, kit tab: KIT_SUPPLIER, admin: TV). */
    @NotNull(message = "{validation.contractForm.chooseTheContractType}")
    private SponsorshipType type;

    @NotNull(message = "{validation.contractForm.enterTheTotalValue}")
    @DecimalMin(value = "0.01", message = "{validation.contractForm.theValueMustBeMore}")
    @Digits(integer = 12, fraction = 2, message = "{validation.contractForm.enterAValidAmountMax}")
    private BigDecimal value;

    @NotNull(message = "{validation.contractForm.enterTheStartDate}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @NotNull(message = "{validation.contractForm.enterTheEndDate}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    @NotNull(message = "{validation.contractForm.chooseThePaymentSchedule}")
    private PaymentSchedule paymentSchedule;

    /** Optional signed contract: PDF, max 5 MB. */
    private MultipartFile document;

    @AssertTrue(message = "{validation.contractForm.theEndDateMustBe}")
    public boolean isEndAfterStart() {
        return startDate == null || endDate == null || endDate.isAfter(startDate);
    }
}
