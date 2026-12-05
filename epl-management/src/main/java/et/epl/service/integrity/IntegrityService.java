package et.epl.service.integrity;

import et.epl.dto.IntegrityReportForm;
import et.epl.entity.Fixture;
import et.epl.entity.IntegrityReport;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.IntegrityCategory;
import et.epl.entity.enums.IntegrityStatus;
import et.epl.repository.FixtureRepository;
import et.epl.repository.IntegrityReportRepository;
import et.epl.security.UserPrincipal;
import et.epl.service.AuditJson;
import et.epl.service.AuditService;
import et.epl.service.BusinessRuleException;
import et.epl.service.ImageStorageService;
import et.epl.service.Msg;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Stage 16A: integrity reports (match-fixing, bribery, betting, threats).
 * <ul>
 *   <li>Anyone may report, also without login; the answer is a random tracking code (status only, no details).</li>
 *   <li>The reporter's identity (logged-in users who choose to give it) and contact are stored ENCRYPTED (AES-GCM)
 *       and shown only to ADMIN. reporter_user_id is never filled and the audit entry of a new report has no user
 *       and no IP address, so the database and the audit log do not reveal who reported.</li>
 *   <li>Evidence goes to the private folder (metadata removed) and is served only to ADMIN.</li>
 *   <li>Every opening of a report or its evidence by the admin is audited (VIEW).</li>
 *   <li>The government sees counts by category and status only.</li>
 * </ul>
 */
@Service
public class IntegrityService {

    /** Tracking code alphabet without 0/O, 1/I/L (easy to read and type). */
    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int CODE_CHARS = 12;

    private final IntegrityReportRepository repository;
    private final FixtureRepository fixtureRepository;
    private final ImageStorageService storage;
    private final AuditService auditService;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public IntegrityService(IntegrityReportRepository repository, FixtureRepository fixtureRepository,
                            ImageStorageService storage, AuditService auditService, Clock clock) {
        this.repository = repository;
        this.fixtureRepository = fixtureRepository;
        this.storage = storage;
        this.auditService = auditService;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ public

    /** Saves a report and returns its tracking code. user = the logged-in user or null. */
    @Transactional
    public String submit(IntegrityReportForm form, MultipartFile evidence, UserPrincipal user) {
        Fixture fixture = null;
        if (form.getFixtureId() != null) {
            fixture = fixtureRepository.findById(form.getFixtureId())
                    .orElseThrow(() -> new BusinessRuleException(Msg.t("error.matchResult.fixtureNotFound")));
        }
        String contact = form.getContact() == null || form.getContact().isBlank() ? null : form.getContact().trim();
        String identity = null;
        if (user != null && form.isIdentify()) {
            identity = user.getFullName() + " (" + user.getUsername() + ", " + user.getRole() + ")";
        }
        String secret = identity == null ? contact : contact == null ? identity : identity + " | " + contact;

        String evidenceKey = null;
        if (evidence != null && !evidence.isEmpty()) {
            evidenceKey = storage.storeEvidence(evidence);
            String key = evidenceKey;
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) {
                            storage.deleteReceipt(key);   // no orphan file after a failed save
                        }
                    }
                });
            }
        }

        IntegrityReport r = new IntegrityReport();
        r.setTrackingCode(newCode());
        r.setFixture(fixture);
        r.setReporterUser(null);
        r.setReporterContact(secret);
        r.setCategory(form.getCategory());
        r.setDescription(form.getDescription().trim());
        r.setEvidencePath(evidenceKey);
        r.setStatus(IntegrityStatus.RECEIVED);
        r.setCreatedAt(LocalDateTime.now(clock));
        repository.save(r);
        // no user id and no IP address: the audit log must not reveal the reporter
        auditService.log(null, AuditAction.CREATE, "integrity_reports", r.getId(), null,
                AuditJson.of("category", r.getCategory(), "fixtureId", fixture == null ? null : fixture.getId(),
                        "evidence", evidenceKey != null, "contactGiven", secret != null), null);
        return r.getTrackingCode();
    }

    private String newCode() {
        for (int attempt = 0; attempt < 5; attempt++) {
            StringBuilder sb = new StringBuilder("IR");
            for (int i = 0; i < CODE_CHARS; i++) {
                if (i % 4 == 0) {
                    sb.append('-');
                }
                sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            }
            String code = sb.toString();
            if (!repository.existsByTrackingCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("No free tracking code");
    }

    /** "ir abcd efgh jkmn" -> "IR-ABCD-EFGH-JKMN"; anything else -> null. */
    static String normalize(String code) {
        if (code == null) {
            return null;
        }
        String raw = code.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (raw.startsWith("IR")) {
            raw = raw.substring(2);
        }
        if (raw.length() != CODE_CHARS) {
            return null;
        }
        return "IR-" + raw.substring(0, 4) + "-" + raw.substring(4, 8) + "-" + raw.substring(8);
    }

    /** Status of a report by its tracking code (nothing else is revealed). */
    @Transactional(readOnly = true)
    public Optional<IntegrityStatus> status(String code) {
        String c = normalize(code);
        return c == null ? Optional.empty() : repository.findByTrackingCode(c).map(IntegrityReport::getStatus);
    }

    // ------------------------------------------------------------------ admin

    @Transactional(readOnly = true)
    public List<IntegrityReport> list() {
        return repository.findAllNewestFirst();
    }

    /** Opens a report (with the decrypted contact). Audited as VIEW. */
    @Transactional
    public IntegrityReport view(UserPrincipal admin, Integer id, String ip) {
        IntegrityReport r = repository.findFull(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.integrity.notFound")));
        auditService.log(admin.getId(), AuditAction.VIEW, "integrity_reports", id, null, AuditJson.of("opened", "report"), ip);
        return r;
    }

    public record Evidence(Resource resource, String contentType, String fileName) {
    }

    /** The evidence file of a report (ADMIN only, checked by the security rules of /admin/**). Audited as VIEW. */
    @Transactional
    public Evidence evidence(UserPrincipal admin, Integer id, String ip) {
        IntegrityReport r = repository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.integrity.notFound")));
        if (r.getEvidencePath() == null) {
            throw new BusinessRuleException(Msg.t("error.imageStorage.fileNotFound"));
        }
        auditService.log(admin.getId(), AuditAction.VIEW, "integrity_reports", id, null, AuditJson.of("opened", "evidence"), ip);
        String key = r.getEvidencePath();
        return new Evidence(storage.loadReceipt(key), storage.receiptContentType(key),
                "evidence-" + id + key.substring(key.lastIndexOf('.')));
    }

    /** RECEIVED -> INVESTIGATING -> CLOSED (or RECEIVED -> CLOSED). Closing needs an outcome note. */
    @Transactional
    public void update(UserPrincipal admin, Integer id, IntegrityStatus status, String note, String ip) {
        IntegrityReport r = repository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.integrity.notFound")));
        IntegrityStatus from = r.getStatus();
        boolean allowed = switch (from) {
            case RECEIVED -> status == IntegrityStatus.INVESTIGATING || status == IntegrityStatus.CLOSED;
            case INVESTIGATING -> status == IntegrityStatus.INVESTIGATING || status == IntegrityStatus.CLOSED;
            case CLOSED -> false;
        };
        if (!allowed) {
            throw new BusinessRuleException(Msg.t("error.integrity.transition", from, status));
        }
        String text = note == null || note.isBlank() ? null : note.trim();
        if (status == IntegrityStatus.CLOSED && (text == null || text.length() < 5)) {
            throw new BusinessRuleException(Msg.t("error.integrity.outcomeRequired"));
        }
        r.setStatus(status);
        if (text != null) {
            r.setOutcomeNote(text);
        }
        r.setUpdatedAt(LocalDateTime.now(clock));
        repository.save(r);
        auditService.log(admin.getId(), AuditAction.UPDATE, "integrity_reports", id, AuditJson.of("status", from),
                AuditJson.of("status", status, "note", text), ip);
    }

    // ------------------------------------------------------------------ government

    /** Counts only: category -> status -> number. */
    @Transactional(readOnly = true)
    public Map<IntegrityCategory, Map<IntegrityStatus, Long>> counts() {
        Map<IntegrityCategory, Map<IntegrityStatus, Long>> map = new EnumMap<>(IntegrityCategory.class);
        for (IntegrityCategory c : IntegrityCategory.values()) {
            Map<IntegrityStatus, Long> row = new EnumMap<>(IntegrityStatus.class);
            for (IntegrityStatus s : IntegrityStatus.values()) {
                row.put(s, 0L);
            }
            map.put(c, row);
        }
        for (Object[] o : repository.countByCategoryAndStatus()) {
            map.get((IntegrityCategory) o[0]).put((IntegrityStatus) o[1], (Long) o[2]);
        }
        return map;
    }

    /** Fixtures a report may refer to: this season's, newest first. */
    @Transactional(readOnly = true)
    public List<Fixture> fixturesToChoose(String season) {
        return fixtureRepository.findSeasonWithClubs(season);
    }
}
