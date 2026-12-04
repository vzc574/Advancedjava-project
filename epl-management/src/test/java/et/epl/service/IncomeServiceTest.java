package et.epl.service;

import et.epl.entity.Club;
import et.epl.entity.Income;
import et.epl.entity.User;
import et.epl.entity.enums.IncomeSource;
import et.epl.repository.ClubRepository;
import et.epl.repository.IncomeRepository;
import et.epl.repository.UserRepository;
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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IncomeServiceTest {

    private IncomeRepository incomes;
    private IncomeService service;
    private Income original;
    private Income reversal;

    @BeforeEach
    void setUp() {
        incomes = mock(IncomeRepository.class);
        UserRepository users = mock(UserRepository.class);
        when(users.getReferenceById(any())).thenReturn(new User());
        Clock clock = Clock.fixed(Instant.parse("2026-12-15T09:00:00Z"), ZoneId.of("Africa/Addis_Ababa"));
        service = new IncomeService(incomes, mock(ClubRepository.class), users, mock(AuditService.class), clock);

        Club club = new Club();
        club.setId(1);
        original = new Income();
        original.setId(5);
        original.setClub(club);
        original.setSource(IncomeSource.TICKETS);
        original.setAmount(new BigDecimal("450000"));
        original.setDate(LocalDate.of(2026, 10, 5));
        original.setReference("TKT-W1");

        reversal = new Income();
        reversal.setId(6);
        reversal.setClub(club);
        reversal.setSource(IncomeSource.TICKETS);
        reversal.setAmount(new BigDecimal("450000"));
        reversal.setIsReversal(Boolean.TRUE);
        reversal.setReversesIncome(original);
        reversal.setReversalReason("entered twice");

        when(incomes.findById(5)).thenReturn(Optional.of(original));
        when(incomes.findById(6)).thenReturn(Optional.of(reversal));
    }

    @Test
    void reversingCreatesAPositiveReversalRowPointingToTheOriginal() {
        service.reverse(5, 1, 3, "Entered twice", "ip");
        ArgumentCaptor<Income> saved = ArgumentCaptor.forClass(Income.class);
        verify(incomes).saveAndFlush(saved.capture());
        Income row = saved.getValue();
        assertTrue(row.getIsReversal());
        assertSame(original, row.getReversesIncome());
        assertEquals(new BigDecimal("450000"), row.getAmount(), "positive amount");
        assertEquals(new BigDecimal("-450000"), row.getSignedAmount(), "counts as minus in totals");
        assertEquals("Entered twice", row.getReversalReason());
        assertEquals(LocalDate.of(2026, 12, 15), row.getDate());
    }

    @Test
    void aReversalCannotBeReversed() {
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> service.reverse(6, 1, 3, "undo", "ip"));
        assertEquals("A reversal cannot be reversed again.", e.getMessage());
        verify(incomes, never()).saveAndFlush(any());
    }

    @Test
    void anIncomeCanBeReversedOnlyOnce() {
        when(incomes.existsByReversesIncomeId(5)).thenReturn(true);
        assertThrows(BusinessRuleException.class, () -> service.reverse(5, 1, 3, "again", "ip"));
        verify(incomes, never()).saveAndFlush(any());
    }

    @Test
    void incomeOfAnotherClubIsForbidden() {
        assertThrows(AccessDeniedException.class, () -> service.reverse(5, 2, 3, "not mine", "ip"));
    }
}
