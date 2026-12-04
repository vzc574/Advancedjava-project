package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.entity.CommercialPayment;
import et.epl.entity.SponsorshipContract;
import et.epl.entity.enums.SponsorshipType;
import et.epl.repository.ClubRepository;
import et.epl.repository.CommercialPaymentRepository;
import et.epl.repository.IncomeRepository;
import et.epl.repository.TvDistributionRepository;
import et.epl.repository.UserRepository;
import et.epl.service.TvDistributionService.ClubPosition;
import et.epl.service.TvDistributionService.Share;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TvDistributionServiceTest {

    private static List<ClubPosition> table(int n, boolean played) {
        List<ClubPosition> t = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            t.add(new ClubPosition(i, "Club " + i, i, played ? 2 : 0));
        }
        return t;
    }

    private static BigDecimal total(List<Share> shares) {
        return shares.stream().map(Share::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void sharesAddUpExactlyForAwkwardAmounts() {
        for (String amount : new String[]{"15000000.00", "1000000.01", "999999.99", "7.00", "123456789.87"}) {
            for (int clubs : new int[]{5, 16, 3}) {
                List<Share> shares = TvDistributionService.split(new BigDecimal(amount), 70, table(clubs, true));
                assertEquals(0, new BigDecimal(amount).compareTo(total(shares)), amount + " over " + clubs + " clubs");
                shares.forEach(s -> assertEquals(0, s.total().compareTo(s.equalShare().add(s.performanceShare()))));
            }
        }
    }

    @Test
    void higherPositionGetsMore() {
        // 15,000,000 among 5: equal 70% = 10,500,000 -> 2,100,000 each; performance 4,500,000 by points 5,4,3,2,1 (sum 15)
        List<Share> s = TvDistributionService.split(new BigDecimal("15000000"), 70, table(5, true));
        assertEquals(new BigDecimal("2100000.00"), s.get(0).equalShare());
        assertEquals(new BigDecimal("1500000.00"), s.get(0).performanceShare());   // 4.5M x 5/15
        assertEquals(new BigDecimal("300000.00"), s.get(4).performanceShare());    // 4.5M x 1/15
        assertTrue(s.get(0).total().compareTo(s.get(1).total()) > 0);
    }

    @Test
    void beforeAnyMatchThePerformancePartIsSharedEqually() {
        List<Share> s = TvDistributionService.split(new BigDecimal("1000"), 70, table(4, false));
        assertEquals(new BigDecimal("75.00"), s.get(3).performanceShare());
        assertEquals(s.get(1).total(), s.get(3).total());
    }

    @Test
    void cannotDistributeTwice() {
        CommercialPaymentRepository payments = mock(CommercialPaymentRepository.class);
        TvDistributionRepository distributions = mock(TvDistributionRepository.class);
        IncomeRepository incomes = mock(IncomeRepository.class);
        SponsorshipContract tv = new SponsorshipContract();
        tv.setType(SponsorshipType.TV);
        CommercialPayment p = new CommercialPayment();
        p.setId(5);
        p.setContract(tv);
        p.setAmount(new BigDecimal("1000"));
        p.setReceivedDate(LocalDate.of(2026, 12, 1));
        when(payments.findById(5)).thenReturn(Optional.of(p));
        when(distributions.existsByPaymentId(5)).thenReturn(true);
        AppProperties app = mock(AppProperties.class);
        TvDistributionService service = new TvDistributionService(payments, distributions, incomes, mock(ClubRepository.class),
                mock(UserRepository.class), mock(StandingsService.class), mock(AuditService.class),
                mock(PublicCacheService.class), app, SettingsService.fixed("2026/27", java.time.LocalDate.of(2026, 9, 1), java.time.LocalDate.of(2027, 6, 30)), Clock.system(ZoneId.of("Africa/Addis_Ababa")));

        assertThrows(BusinessRuleException.class, () -> service.distribute(5, 1, "ip"));
        // also when the conditional UPDATE finds it already distributed (two admins at once)
        when(distributions.existsByPaymentId(5)).thenReturn(false);
        when(payments.markDistributed(eq(5), any())).thenReturn(0);
        assertThrows(BusinessRuleException.class, () -> service.distribute(5, 1, "ip"));
        verify(incomes, never()).save(any());
    }
}
