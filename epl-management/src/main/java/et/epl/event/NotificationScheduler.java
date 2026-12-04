package et.epl.event;

import et.epl.service.alert.Alert;
import et.epl.config.AppProperties;
import et.epl.entity.Contract;
import et.epl.entity.WagePayment;
import et.epl.entity.enums.ContractStatus;
import et.epl.entity.enums.WageStatus;
import et.epl.repository.AlertReviewRepository;
import et.epl.repository.ContractRepository;
import et.epl.repository.WagePaymentRepository;
import et.epl.service.AlertService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Daily at 07:00 (Addis Ababa): publishes ContractEndingSoonEvent (contracts ending in exactly 30 or 90 days),
 * WageOverdueEvent (players with unpaid wages for at least app.alerts.unpaid-months earlier months) and AlertRaisedEvent
 * (government alerts that were not there at the previous check and are not reviewed). No transaction: the listeners
 * get the events at once (fallbackExecution). Each part runs on its own, so one failing query does not stop the rest.
 */
@Component
public class NotificationScheduler {

    private static final Logger log = LoggerFactory.getLogger(NotificationScheduler.class);
    public static final List<Integer> CONTRACT_WARNING_DAYS = List.of(30, 90);
    private static final EnumSet<WageStatus> OPEN = EnumSet.of(WageStatus.UNPAID, WageStatus.PARTIAL, WageStatus.LATE);

    private final ContractRepository contractRepository;
    private final WagePaymentRepository wageRepository;
    private final AlertService alertService;
    private final AlertReviewRepository reviewRepository;
    private final ApplicationEventPublisher events;
    private final AppProperties app;
    private final Clock clock;

    /** Alert keys seen at the previous run; null = first run since start (only remembered, nothing published). */
    private Set<String> knownAlerts;

    public NotificationScheduler(ContractRepository contractRepository, WagePaymentRepository wageRepository,
                                 AlertService alertService, AlertReviewRepository reviewRepository,
                                 ApplicationEventPublisher events, AppProperties app, Clock clock) {
        this.contractRepository = contractRepository;
        this.wageRepository = wageRepository;
        this.alertService = alertService;
        this.reviewRepository = reviewRepository;
        this.events = events;
        this.app = app;
        this.clock = clock;
    }

    @Scheduled(cron = "0 0 7 * * *", zone = "Africa/Addis_Ababa")
    public void daily() {
        int contracts = safe("contracts", this::contractsEndingSoon);
        int wages = safe("wages", this::wagesOverdue);
        int alerts = safe("alerts", this::newAlerts);
        log.info("Daily notifications: {} contracts ending, {} players with overdue wages, {} new alerts", contracts, wages, alerts);
    }

    /** Contracts ending in exactly 30 or 90 days. */
    public int contractsEndingSoon() {
        LocalDate today = LocalDate.now(clock);
        List<LocalDate> days = CONTRACT_WARNING_DAYS.stream().map(today::plusDays).toList();
        List<Contract> ending = contractRepository.findEndingOn(ContractStatus.ACTIVE, days);
        for (Contract c : ending) {
            int left = (int) (c.getEndDate().toEpochDay() - today.toEpochDay());
            events.publishEvent(new ContractEndingSoonEvent(c.getId(), c.getPlayer().getId(),
                    c.getPlayer().getFirstName() + " " + c.getPlayer().getLastName(), c.getClub().getId(), c.getEndDate(), left));
        }
        return ending.size();
    }

    /** One event per player with at least N earlier months not fully paid. */
    public int wagesOverdue() {
        LocalDate thisMonth = LocalDate.now(clock).withDayOfMonth(1);
        Map<Integer, List<WagePayment>> byPlayer = new LinkedHashMap<>();
        for (WagePayment w : wageRepository.findOpenBefore(OPEN, thisMonth)) {
            byPlayer.computeIfAbsent(w.getContract().getPlayer().getId(), k -> new ArrayList<>()).add(w);
        }
        int count = 0;
        for (List<WagePayment> rows : byPlayer.values()) {
            if (rows.size() < app.alerts().unpaidMonths()) {
                continue;
            }
            WagePayment first = rows.get(0);
            BigDecimal owed = rows.stream().map(w -> w.getAmountDue().subtract(w.getAmountPaid() == null ? BigDecimal.ZERO : w.getAmountPaid()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            LocalDate oldest = rows.stream().map(WagePayment::getMonth).min(LocalDate::compareTo).orElseThrow();
            var player = first.getContract().getPlayer();
            var club = first.getContract().getClub();
            events.publishEvent(new WageOverdueEvent(player.getId(), player.getFirstName() + " " + player.getLastName(),
                    club.getId(), club.getName(), rows.size(), owed, oldest));
            count++;
        }
        return count;
    }

    /** Alerts that are new since the previous run and not reviewed. */
    public synchronized int newAlerts() {
        List<Alert> current = alertService.current();
        Set<String> keys = new HashSet<>();
        current.forEach(a -> keys.add(a.key()));
        int count = 0;
        if (knownAlerts != null) {
            for (Alert a : current) {
                if (!knownAlerts.contains(a.key()) && !reviewRepository.existsByAlertKey(a.key())) {
                    events.publishEvent(new AlertRaisedEvent(a.key(), a.ruleCode(), a.clubId(), a.severity().name(), a.title(),
                            a.amount(), a.date()));
                    count++;
                }
            }
        }
        knownAlerts = keys;
        return count;
    }

    private static int safe(String part, java.util.function.IntSupplier job) {
        try {
            return job.getAsInt();
        } catch (RuntimeException e) {
            log.error("Daily notifications: the {} part failed", part, e);
            return 0;
        }
    }
}
