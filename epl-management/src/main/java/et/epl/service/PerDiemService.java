package et.epl.service;

import et.epl.entity.PerDiem;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.PerDiemStatus;
import et.epl.entity.enums.TripStatus;
import et.epl.repository.PerDiemRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/** Per diems of trips: paid person by person by the manager; each player sees his own. */
@Service
public class PerDiemService {

    private final PerDiemRepository perDiemRepository;
    private final AuditService auditService;
    private final Clock clock;

    public PerDiemService(PerDiemRepository perDiemRepository, AuditService auditService, Clock clock) {
        this.perDiemRepository = perDiemRepository;
        this.auditService = auditService;
        this.clock = clock;
    }

    public record PlayerPerDiem(String destination, LocalDate departure, LocalDate returnDate, int days,
                                BigDecimal dailyAmount, BigDecimal total, PerDiemStatus status, LocalDate paidDate,
                                TripStatus tripStatus) {
    }

    /** Mark one person's per diem PAID (only for an APPROVED or COMPLETED trip of the club, only once). */
    @Transactional
    public void markPaid(Integer perDiemId, Integer clubId, Integer userId, LocalDate paidDate, String ip) {
        PerDiem pd = perDiemRepository.findById(perDiemId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.perDiem.perDiemNotFound")));
        if (!pd.getTrip().getClub().getId().equals(clubId)) {
            throw new AccessDeniedException("Per diem of another club");
        }
        TripStatus status = pd.getTrip().getStatus();
        if (status != TripStatus.APPROVED && status != TripStatus.COMPLETED) {
            throw new BusinessRuleException(Msg.t("error.perDiem.perDiemsCanOnlyBe"));
        }
        LocalDate date = paidDate == null ? LocalDate.now(clock) : paidDate;
        if (date.isAfter(LocalDate.now(clock))) {
            throw new BusinessRuleException(Msg.t("error.perDiem.thePaidDateCannotBe"));
        }
        if (perDiemRepository.markPaid(perDiemId, PerDiemStatus.UNPAID, PerDiemStatus.PAID, date) == 0) {
            throw new BusinessRuleException(Msg.t("error.perDiem.thisPerDiemIsAlready"));
        }
        auditService.log(userId, AuditAction.UPDATE, "per_diems", perDiemId, AuditJson.of("status", "UNPAID"),
                AuditJson.of("status", "PAID", "paidDate", date, "amount", pd.getTotal(), "tripId", pd.getTrip().getId()), ip);
    }

    /** player/player-payments: the player's own per diems. */
    @Transactional(readOnly = true)
    public List<PlayerPerDiem> forPlayer(Integer playerId) {
        return perDiemRepository.findForPlayer(playerId).stream().map(p -> new PlayerPerDiem(p.getTrip().getDestination(),
                p.getTrip().getDepartureDate(), p.getTrip().getReturnDate(), p.getDays(), p.getDailyAmount(), p.getTotal(),
                p.getStatus(), p.getPaidDate(), p.getTrip().getStatus())).toList();
    }
}
