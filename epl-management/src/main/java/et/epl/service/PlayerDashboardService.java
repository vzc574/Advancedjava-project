package et.epl.service;

import et.epl.dto.ClubMatch;
import et.epl.dto.FixtureRow;
import et.epl.dto.dashboard.PlayerDashboardDto;
import et.epl.entity.Club;
import et.epl.entity.Complaint;
import et.epl.entity.Player;
import et.epl.entity.enums.ContractStatus;
import et.epl.entity.enums.PlayerStatus;
import et.epl.repository.ComplaintRepository;
import et.epl.repository.ContractRepository;
import et.epl.repository.DashboardQueries;
import et.epl.repository.LeagueQueries;
import et.epl.repository.PlayerRepository;
import et.epl.repository.WagePaymentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** /player/dashboard for the logged-in player (playerId always from CurrentUser). */
@Service
@Transactional(readOnly = true)
public class PlayerDashboardService {

    private final PlayerRepository playerRepository;
    private final ContractRepository contractRepository;
    private final WagePaymentRepository wagePaymentRepository;
    private final ComplaintRepository complaintRepository;
    private final LeagueQueries leagueQueries;
    private final DashboardQueries dashboardQueries;
    private final SettingsService settings;
    private final Clock clock;

    private final et.epl.repository.TransferRepository transferRepository;

    public PlayerDashboardService(PlayerRepository playerRepository, ContractRepository contractRepository,
                                  WagePaymentRepository wagePaymentRepository, ComplaintRepository complaintRepository,
                                  LeagueQueries leagueQueries, DashboardQueries dashboardQueries, SettingsService settings,
                                  Clock clock, et.epl.repository.TransferRepository transferRepository) {
        this.playerRepository = playerRepository;
        this.contractRepository = contractRepository;
        this.wagePaymentRepository = wagePaymentRepository;
        this.complaintRepository = complaintRepository;
        this.leagueQueries = leagueQueries;
        this.dashboardQueries = dashboardQueries;
        this.settings = settings;
        this.clock = clock;
        this.transferRepository = transferRepository;
    }

    public PlayerDashboardDto build(Integer playerId) {
        Player p = playerRepository.findById(playerId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.playerDashboard.playerNotFound")));
        Club club = p.getClub();
        LocalDate today = LocalDate.now(clock);

        Integer suspensionLeft = p.getStatus() == PlayerStatus.SUSPENDED ? dashboardQueries.suspensionMatchesLeft(playerId) : null;
        PlayerDashboardDto.Profile profile = new PlayerDashboardDto.Profile(p.getId(), p.getFirstName() + " " + p.getLastName(),
                p.getPhotoUrl(), club == null ? null : club.getId(), club == null ? null : club.getName(), p.getPosition(),
                p.getShirtNumber(), p.getStatus(), p.getInjuryDescription(), p.getExpectedReturnDate(), suspensionLeft);

        ClubMatch next = null;
        if (club != null) {
            List<FixtureRow> fixtures = leagueQueries.nextFixturesOfClub(club.getId(), LocalDateTime.now(clock), 1);
            next = fixtures.isEmpty() ? null : ClubMatches.of(fixtures.get(0), club.getId());
        }

        PlayerDashboardDto.ContractInfo contract = contractRepository.findFirstByPlayerIdAndStatus(playerId, ContractStatus.ACTIVE)
                .map(c -> new PlayerDashboardDto.ContractInfo(c.getEndDate(), ChronoUnit.DAYS.between(today, c.getEndDate())))
                .orElse(null);

        WagePaymentRepository.UnpaidWagesSummary unpaid = wagePaymentRepository.unpaidSummary(playerId);
        List<PlayerDashboardDto.WageRow> lastPayments = wagePaymentRepository.findTop5ByContractPlayerIdOrderByMonthDesc(playerId)
                .stream().map(w -> new PlayerDashboardDto.WageRow(w.getMonth(), w.getAmountDue(), w.getAmountPaid(),
                        w.getPaymentDate(), w.getStatus())).toList();

        PlayerDashboardDto.ComplaintInfo complaint = complaintRepository.findFirstByPlayerIdOrderByCreatedAtDescIdDesc(playerId)
                .map(PlayerDashboardService::complaint).orElse(null);

        return new PlayerDashboardDto(profile, next, contract, unpaid.getAmountOwed(), unpaid.getMonthsUnpaid(),
                lastPayments, complaint, dashboardQueries.playerSeasonStats(playerId, settings.currentSeason()),
                transferRepository.countByPlayerIdAndStatus(playerId, et.epl.entity.enums.TransferStatus.AWAITING_PLAYER));
    }

    private static PlayerDashboardDto.ComplaintInfo complaint(Complaint c) {
        return new PlayerDashboardDto.ComplaintInfo(c.getCreatedAt(), c.getSubject(), c.getStatus(), c.getResolutionNote());
    }
}
