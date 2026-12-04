package et.epl.service;

import et.epl.dto.PaymentReceivedForm;
import et.epl.entity.Club;
import et.epl.entity.CommercialPayment;
import et.epl.entity.Income;
import et.epl.entity.SponsorshipContract;
import et.epl.entity.User;
import et.epl.entity.enums.IncomeSource;
import et.epl.entity.enums.Role;
import et.epl.entity.enums.SponsorshipType;
import et.epl.repository.ClubRepository;
import et.epl.repository.CommercialPaymentRepository;
import et.epl.repository.IncomeRepository;
import et.epl.repository.SponsorshipContractRepository;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CommercialServiceTest {

    private CommercialPaymentRepository payments;
    private IncomeRepository incomes;
    private CommercialService service;
    private CommercialPayment payment;
    private final UserPrincipal director = new UserPrincipal(3, "director1", "x", "Club Director", Role.DIRECTOR, 1,
            "Saint George", null, true, true);

    @BeforeEach
    void setUp() {
        payments = mock(CommercialPaymentRepository.class);
        incomes = mock(IncomeRepository.class);
        UserRepository users = mock(UserRepository.class);
        when(users.getReferenceById(any())).thenReturn(new User());
        Clock clock = Clock.fixed(Instant.parse("2026-12-15T09:00:00Z"), ZoneId.of("Africa/Addis_Ababa"));
        service = new CommercialService(mock(SponsorshipContractRepository.class), payments, incomes,
                mock(ClubRepository.class), users, mock(ImageStorageService.class), mock(AuditService.class), clock);

        Club club = new Club();
        club.setId(1);
        SponsorshipContract contract = new SponsorshipContract();
        contract.setId(7);
        contract.setClub(club);
        contract.setSponsorName("Example Sportswear Co.");
        contract.setType(SponsorshipType.KIT_SUPPLIER);
        payment = new CommercialPayment();
        payment.setId(20);
        payment.setContract(contract);
        payment.setAmount(new BigDecimal("1500000"));
        payment.setDueDate(LocalDate.of(2026, 12, 1));
        when(payments.findById(20)).thenReturn(Optional.of(payment));
    }

    private static PaymentReceivedForm form() {
        PaymentReceivedForm f = new PaymentReceivedForm();
        f.setReceivedDate(LocalDate.of(2026, 12, 10));
        f.setReference("CBE-123");
        return f;
    }

    @Test
    void receivingCreatesExactlyOneIncomeLinkedToThePayment() {
        when(payments.markReceived(eq(20), any(), any(), any())).thenReturn(1);
        service.receive(20, director, form(), "ip");

        ArgumentCaptor<Income> income = ArgumentCaptor.forClass(Income.class);
        verify(incomes, times(1)).saveAndFlush(income.capture());
        assertEquals(IncomeSource.MERCHANDISE, income.getValue().getSource(), "kit supplier money is MERCHANDISE");
        assertEquals(new BigDecimal("1500000"), income.getValue().getAmount());
        assertEquals("CBE-123", income.getValue().getReference());
        verify(payments).markReceived(eq(20), eq(LocalDate.of(2026, 12, 10)), eq("CBE-123"), eq(income.getValue()));
    }

    @Test
    void aPaymentCannotBeReceivedTwice() {
        payment.setReceivedDate(LocalDate.of(2026, 12, 5));
        assertThrows(BusinessRuleException.class, () -> service.receive(20, director, form(), "ip"));
        verify(incomes, never()).saveAndFlush(any());
    }

    @Test
    void twoClicksAtTheSameTimeOnlyOneWins() {
        // the conditional UPDATE changed 0 rows: the exception rolls back the income of this transaction
        when(payments.markReceived(eq(20), any(), any(), any())).thenReturn(0);
        assertThrows(BusinessRuleException.class, () -> service.receive(20, director, form(), "ip"));
    }

    @Test
    void anotherClubsDirectorIsForbidden() {
        UserPrincipal other = new UserPrincipal(9, "d2", "x", "Other", Role.DIRECTOR, 2, "Other", null, true, true);
        assertThrows(AccessDeniedException.class, () -> service.receive(20, other, form(), "ip"));
    }

    @Test
    void sourceForEachContractType() {
        assertEquals(IncomeSource.SPONSOR, CommercialService.incomeSourceFor(SponsorshipType.SHIRT));
        assertEquals(IncomeSource.SPONSOR, CommercialService.incomeSourceFor(SponsorshipType.STADIUM));
        assertEquals(IncomeSource.MERCHANDISE, CommercialService.incomeSourceFor(SponsorshipType.KIT_SUPPLIER));
        assertEquals(IncomeSource.ADVERTISING, CommercialService.incomeSourceFor(SponsorshipType.ADVERTISING));
    }
}
