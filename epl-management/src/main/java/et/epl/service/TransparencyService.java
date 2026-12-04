package et.epl.service;

import et.epl.config.CacheConfig;
import et.epl.dto.publicpages.TransparencyDto;
import et.epl.repository.PublicQueries;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.PrintWriter;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * The public accountability page: club TOTALS per season, calculated by MySQL, cached for up to 5 minutes.
 * STRICT PRIVACY: nothing about individual players, users, receipts or the audit log is ever read here.
 */
@Service
@Transactional(readOnly = true)
public class TransparencyService {

    private final PublicQueries publicQueries;
    private final SettingsService settings;
    private final Clock clock;

    public TransparencyService(PublicQueries publicQueries, SettingsService settings, Clock clock) {
        this.publicQueries = publicQueries;
        this.settings = settings;
        this.clock = clock;
    }

    /** A valid season from the URL, or the current season. */
    public String seasonOrCurrent(String season) {
        return season != null && SettingsService.isSeason(season.trim()) ? season.trim() : settings.currentSeason();
    }

    public List<String> seasons() {
        List<String> seasons = new java.util.ArrayList<>(publicQueries.seasons());
        if (!seasons.contains(settings.currentSeason())) {
            seasons.add(0, settings.currentSeason());
        }
        return seasons;
    }

    @Cacheable(cacheNames = CacheConfig.TRANSPARENCY, key = "#season")
    public TransparencyDto forSeason(String season) {
        LocalDate from = settings.startOf(season);
        LocalDate to = settings.endExclusiveOf(season);
        LocalDate thisMonth = LocalDate.now(clock).withDayOfMonth(1);
        return new TransparencyDto(season, LocalDateTime.now(clock),
                publicQueries.transparencyTotals(season, from, to, thisMonth),
                List.copyOf(publicQueries.transparencyByClub(season, from, to, thisMonth)));
    }

    /** The same club totals as CSV (for Excel). Only club-level numbers. */
    public void writeCsv(TransparencyDto t, PrintWriter out) {
        out.print('﻿');
        out.print("season,club,licence_status,government_funding,total_income,income_tickets,income_sponsors,income_tv,"
                + "income_other,expenses_wages,expenses_travel,expenses_hotel,expenses_transport,expenses_equipment,"
                + "expenses_other,total_expenses,balance,wages_paid_on_time_percent,wages_paid,unpaid_wages\r\n");
        for (TransparencyDto.ClubLine c : t.clubs()) {
            out.print(String.join(",", AuditQueryService.csv(t.season()), AuditQueryService.csv(c.clubName()),
                    AuditQueryService.csv(c.licenceStatus()), n(c.governmentFunding()), n(c.totalIncome()),
                    n(c.incomeTickets()), n(c.incomeSponsors()), n(c.incomeTv()), n(c.incomeOther()), n(c.expenseWages()),
                    n(c.expenseTravel()), n(c.expenseHotel()), n(c.expenseTransport()), n(c.expenseEquipment()),
                    n(c.expenseOther()), n(c.totalExpenses()), n(c.balance()), n(c.wagesOnTimePercent()), n(c.wagesPaid()),
                    n(c.unpaidWages())));
            out.print("\r\n");
        }
        out.flush();
    }

    private static String n(BigDecimal value) {
        return value == null ? "" : value.toPlainString();
    }
}
