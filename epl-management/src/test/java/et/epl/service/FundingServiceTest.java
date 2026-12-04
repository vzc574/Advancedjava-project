package et.epl.service;

import et.epl.dto.FundingCorrectionForm;
import et.epl.entity.Club;
import et.epl.entity.GovernmentFunding;
import et.epl.entity.User;
import et.epl.repository.ClubRepository;
import et.epl.repository.GovernmentFundingRepository;
import et.epl.repository.OversightQueries;
import et.epl.repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Government funding: corrections are negative rows pointing to the original; totals are net. */
class FundingServiceTest {

    private static GovernmentFunding row(int id, String club, String amount, String year, GovernmentFunding corrects) {
        Club c = new Club();
        c.setName(club);
        GovernmentFunding g = new GovernmentFunding();
        g.setId(id);
        g.setClub(c);
        g.setAmount(new BigDecimal(amount));
        g.setBudgetYear(year);
        g.setDate(LocalDate.of(2026, 9, 1));
        g.setCorrectsFunding(corrects);
        return g;
    }

    @Test
    void totalsIncludeCorrections() {
        GovernmentFunding a = row(1, "Club A", "25000000", "2026/27", null);
        GovernmentFunding wrong = row(2, "Club B", "22000000", "2026/27", null);
        GovernmentFunding fix = row(3, "Club B", "-2000000", "2026/27", wrong);
        GovernmentFunding old = row(4, "Club A", "10000000", "2025/26", null);
        FundingService.Totals t = FundingService.totals(List.of(a, wrong, fix, old));
        assertEquals(new BigDecimal("55000000"), t.total());
        assertEquals(new BigDecimal("-2000000"), t.corrections());
        assertEquals(new BigDecimal("35000000"), t.perClub().get("Club A"));
        assertEquals(new BigDecimal("20000000"), t.perClub().get("Club B"));
        assertEquals(new BigDecimal("45000000"), t.perBudgetYear().get("2026/27"));
        assertEquals(new BigDecimal("10000000"), t.perBudgetYear().get("2025/26"));
    }

    @Test
    void correctionCannotGoBelowZero() {
        FundingService.checkCorrection(new BigDecimal("1000"), new BigDecimal("-1000"));
        assertThrows(BusinessRuleException.class, () -> FundingService.checkCorrection(new BigDecimal("1000"), new BigDecimal("-1000.01")));
    }

    @Test
    void correctRecordsANegativeRowPointingToTheOriginal() {
        GovernmentFundingRepository repo = mock(GovernmentFundingRepository.class);
        UserRepository users = mock(UserRepository.class);
        AuditService audit = mock(AuditService.class);
        GovernmentFunding original = row(2, "Club B", "22000000", "2026/27", null);
        when(repo.findById(2)).thenReturn(Optional.of(original));
        when(repo.sumCorrectionsOf(2)).thenReturn(new BigDecimal("-1000000"));
        when(users.getReferenceById(7)).thenReturn(new User());
        FundingService service = new FundingService(repo, mock(ClubRepository.class), users, mock(OversightQueries.class), audit,
                Clock.fixed(LocalDate.of(2026, 12, 3).atStartOfDay(ZoneId.of("Africa/Addis_Ababa")).toInstant(), ZoneId.of("Africa/Addis_Ababa")));

        FundingCorrectionForm f = new FundingCorrectionForm();
        f.setFundingId(2);
        f.setAmount(new BigDecimal("-2000000"));
        f.setNote("Entered 2M too much");
        GovernmentFunding g = service.correct(f, 7, "127.0.0.1");
        assertSame(original, g.getCorrectsFunding());
        assertEquals(new BigDecimal("-2000000"), g.getAmount());
        assertEquals("2026/27", g.getBudgetYear());
        assertEquals("Entered 2M too much", g.getNote());

        // 22M - 1M already corrected = 21M left: a correction of -21.5M is refused and nothing is saved
        f.setAmount(new BigDecimal("-21500000"));
        GovernmentFundingRepository repo2 = repo;
        assertThrows(BusinessRuleException.class, () -> service.correct(f, 7, "127.0.0.1"));
        // a correction of a correction is refused
        GovernmentFunding correction = row(5, "Club B", "-1000000", "2026/27", original);
        when(repo2.findById(5)).thenReturn(Optional.of(correction));
        f.setFundingId(5);
        f.setAmount(new BigDecimal("-1"));
        assertThrows(BusinessRuleException.class, () -> service.correct(f, 7, "127.0.0.1"));
        // only the first (valid) correction was saved and audited
        verify(repo, times(1)).save(any(GovernmentFunding.class));
        verify(audit, times(1)).log(any(), any(et.epl.entity.enums.AuditAction.class), any(), any(), any(), any(), any());
    }
}
