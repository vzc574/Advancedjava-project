package et.epl.service;

import et.epl.dto.TransferWindowForm;
import et.epl.entity.TransferWindow;
import et.epl.entity.enums.AuditAction;
import et.epl.repository.TransferWindowRepository;
import et.epl.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/**
 * Transfer windows. Listings, bids and league approvals are only allowed while a window is open
 * (from the start of start_date until the end of end_date, league time).
 */
@Service
public class TransferWindowService {

    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final TransferWindowRepository windowRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;
    private final Clock clock;

    public TransferWindowService(TransferWindowRepository windowRepository, UserRepository userRepository,
                                 AuditService auditService, Clock clock) {
        this.windowRepository = windowRepository;
        this.userRepository = userRepository;
        this.auditService = auditService;
        this.clock = clock;
    }

    /** The banner on the market pages. */
    public record Banner(boolean open, String name, LocalDate until, LocalDate nextStart) {
        public String text() {
            if (open) {
                return name + " open until " + DMY.format(until);
            }
            return "Transfer window closed" + (nextStart == null ? "" : " - the next one opens on " + DMY.format(nextStart));
        }
    }

    @Transactional(readOnly = true)
    public Optional<TransferWindow> current() {
        return windowRepository.findOpenOn(LocalDate.now(clock)).stream().findFirst();
    }

    @Transactional(readOnly = true)
    public boolean isOpen() {
        return current().isPresent();
    }

    @Transactional(readOnly = true)
    public Banner banner() {
        LocalDate today = LocalDate.now(clock);
        return current().map(w -> new Banner(true, w.getName(), w.getEndDate(), null))
                .orElseGet(() -> new Banner(false, null, null,
                        windowRepository.findFirstByStartDateAfterOrderByStartDateAsc(today)
                                .map(TransferWindow::getStartDate).orElse(null)));
    }

    /** Throws when no window is open. action e.g. "Bids", "Listing a player". */
    @Transactional(readOnly = true)
    public void requireOpen(String action) {
        if (!isOpen()) {
            throw new BusinessRuleException(Msg.t("error.transferWindow.isOnlyPossibleWhileA", action, banner().text()));
        }
    }

    @Transactional(readOnly = true)
    public List<TransferWindow> all() {
        return windowRepository.findAllByOrderByStartDateDesc();
    }

    @Transactional
    public TransferWindow create(TransferWindowForm form, Integer adminId, String ip) {
        if (!SettingsService.isSeason(form.getSeason())) {
            throw new BusinessRuleException(Msg.t("error.transferWindow.theSeasonLooksLike2026"));
        }
        if (!form.getEndDate().isAfter(form.getStartDate())) {
            throw new BusinessRuleException(Msg.t("error.transferWindow.theLastDayMustBe"));
        }
        if (windowRepository.overlaps(form.getStartDate(), form.getEndDate())) {
            throw new BusinessRuleException(Msg.t("error.transferWindow.thisWindowOverlapsAnotherTransfer"));
        }
        TransferWindow w = new TransferWindow();
        w.setSeason(form.getSeason());
        w.setName(form.getName().trim());
        w.setStartDate(form.getStartDate());
        w.setEndDate(form.getEndDate());
        w.setCreatedBy(userRepository.getReferenceById(adminId));
        windowRepository.saveAndFlush(w);
        auditService.log(adminId, AuditAction.CREATE, "transfer_windows", w.getId(), null,
                AuditJson.of("season", w.getSeason(), "name", w.getName(), "startDate", w.getStartDate(),
                        "endDate", w.getEndDate()), ip);
        return w;
    }
}
