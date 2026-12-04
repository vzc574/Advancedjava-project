package et.epl.service;

import et.epl.entity.AlertReview;
import et.epl.entity.enums.AuditAction;
import et.epl.repository.AlertReviewRepository;
import et.epl.repository.ClubRepository;
import et.epl.repository.UserRepository;
import et.epl.service.alert.Alert;
import et.epl.service.alert.AlertData;
import et.epl.service.alert.AlertRule;
import et.epl.service.alert.JdbcAlertData;
import et.epl.service.alert.Severity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Government alerts: runs every AlertRule (strategy pattern) on the current data, joins the reviews (alert_reviews,
 * insert only), filters and sorts (severity, then newest first). Also gives the unreviewed HIGH alerts per club for the
 * government dashboard risk level and the licence check.
 */
@Service
public class AlertService {

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);

    private final List<AlertRule> rules;
    private final JdbcAlertData alertData;
    private final AlertReviewRepository reviewRepository;
    private final ClubRepository clubRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;

    public AlertService(List<AlertRule> rules, JdbcAlertData alertData, AlertReviewRepository reviewRepository,
                        ClubRepository clubRepository, UserRepository userRepository, AuditService auditService) {
        this.rules = rules.stream().sorted(Comparator.comparing(AlertRule::code)).toList();
        this.alertData = alertData;
        this.reviewRepository = reviewRepository;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    public List<AlertRule> rules() {
        return rules;
    }

    /** Every alert of every rule. A rule that fails is logged and skipped, so one bug cannot hide all alerts. */
    public static List<Alert> evaluate(List<AlertRule> rules, AlertData data) {
        List<Alert> all = new ArrayList<>();
        for (AlertRule rule : rules) {
            try {
                all.addAll(rule.evaluate(data));
            } catch (RuntimeException e) {
                log.error("Alert rule {} failed", rule.code(), e);
            }
        }
        all.sort(ORDER);
        return all;
    }

    /** HIGH first, then the newest date first (no date last), then by key. */
    public static final Comparator<Alert> ORDER = Comparator.comparing(Alert::severity)
            .thenComparing(Alert::date, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(Alert::key);

    @Transactional(readOnly = true)
    public List<Alert> current() {
        return evaluate(rules, alertData.load());
    }

    public record AlertView(Alert alert, AlertReview review) {
        public boolean reviewed() {
            return review != null;
        }
    }

    /** reviewed: "no" (default), "yes" or "all". */
    public record Filter(Integer clubId, Severity severity, String rule, String reviewed) {
        public String reviewedOrDefault() {
            return reviewed == null || reviewed.isBlank() ? "no" : reviewed;
        }
    }

    public record AlertPage(List<AlertView> alerts, Map<Severity, Long> counts, long reviewedCount, long total) {
    }

    @Transactional(readOnly = true)
    public AlertPage page(Filter f) {
        Map<String, AlertReview> reviews = new HashMap<>();
        reviewRepository.findAllWithReviewer().forEach(r -> reviews.put(r.getAlertKey(), r));
        List<AlertView> all = current().stream().map(a -> new AlertView(a, reviews.get(a.key()))).toList();
        String reviewed = f.reviewedOrDefault();
        List<AlertView> shown = all.stream()
                .filter(v -> f.clubId() == null || f.clubId().equals(v.alert().clubId()))
                .filter(v -> f.rule() == null || f.rule().isBlank() || f.rule().equals(v.alert().ruleCode()))
                .filter(v -> "all".equals(reviewed) || ("yes".equals(reviewed) == v.reviewed()))
                .toList();
        Map<Severity, Long> counts = new EnumMap<>(Severity.class);
        for (Severity s : Severity.values()) {
            counts.put(s, shown.stream().filter(v -> v.alert().severity() == s).count());
        }
        List<AlertView> filtered = shown.stream().filter(v -> f.severity() == null || v.alert().severity() == f.severity()).toList();
        return new AlertPage(filtered, counts, all.stream().filter(AlertView::reviewed).count(), all.size());
    }

    /** Marks a current alert as reviewed (once, note required). */
    @Transactional
    public AlertReview review(String alertKey, String note, Integer userId, String ip) {
        Alert alert = current().stream().filter(a -> a.key().equals(alertKey)).findFirst()
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.alert.thisAlertDoesNotExist")));
        if (reviewRepository.existsByAlertKey(alertKey)) {
            throw new BusinessRuleException(Msg.t("error.alert.thisAlertWasAlreadyReviewed"));
        }
        AlertReview r = new AlertReview();
        r.setAlertKey(alertKey);
        r.setClub(alert.clubId() == null ? null : clubRepository.getReferenceById(alert.clubId()));
        r.setReviewedBy(userRepository.getReferenceById(userId));
        r.setNote(note.trim());
        reviewRepository.save(r);
        auditService.log(userId, AuditAction.CREATE, "alert_reviews", r.getId(), null,
                AuditJson.of("alertKey", alertKey, "severity", alert.severity(), "title", alert.title(), "note", note.trim()), ip);
        return r;
    }

    /** Unreviewed HIGH alerts per club id (government dashboard risk level). */
    @Transactional(readOnly = true)
    public Map<Integer, Long> unreviewedHighByClub() {
        Map<Integer, Long> result = new LinkedHashMap<>();
        for (Alert a : current()) {
            if (a.severity() == Severity.HIGH && a.clubId() != null && !reviewRepository.existsByAlertKey(a.key())) {
                result.merge(a.clubId(), 1L, Long::sum);
            }
        }
        return result;
    }

    /** Licence check: HIGH alerts of the club not reviewed although their date is older than 'days'. */
    @Transactional(readOnly = true)
    public List<Alert> overdueHighUnreviewed(Integer clubId, LocalDate today, int days) {
        LocalDate limit = today.minusDays(days);
        return current().stream()
                .filter(a -> a.severity() == Severity.HIGH && clubId.equals(a.clubId()))
                .filter(a -> a.date() != null && a.date().isBefore(limit))
                .filter(a -> !reviewRepository.existsByAlertKey(a.key()))
                .toList();
    }
}
