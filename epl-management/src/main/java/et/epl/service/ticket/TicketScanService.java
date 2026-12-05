package et.epl.service.ticket;

import et.epl.entity.Fixture;
import et.epl.entity.Ticket;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.Role;
import et.epl.entity.enums.TicketStatus;
import et.epl.repository.FixtureRepository;
import et.epl.repository.TicketRepository;
import et.epl.security.UserPrincipal;
import et.epl.service.AuditJson;
import et.epl.service.AuditService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Stage 15A, gate scanning (role GATE, page gate/scan). The checks, in this order:
 * <ol>
 *   <li>signature of the QR text (HMAC, no database query): an invented or edited code is FAKE;</li>
 *   <li>the ticket exists;</li>
 *   <li>its fixture is a HOME fixture of the gate user's club (WRONG_MATCH) and is played TODAY (WRONG_DAY);</li>
 *   <li>status VALID (else ALREADY_USED with time and gate, or CANCELLED);</li>
 *   <li>VALID -> USED with a conditional UPDATE: of two gates scanning the same ticket at the same moment, exactly one
 *       gets VALID, the other ALREADY_USED.</li>
 * </ol>
 * A bare ticket code typed by hand (fallback when the camera cannot read the QR) skips step 1; the code itself has 128
 * random bits, so it cannot be guessed.
 */
@Service
public class TicketScanService {

    public enum Outcome { VALID, ALREADY_USED, WRONG_MATCH, WRONG_DAY, CANCELLED, FAKE }

    /** The result shown full-screen at the gate. */
    public record ScanResult(Outcome outcome, String category, LocalDateTime usedAt, String usedGate, String match,
                             long scannedCount) {
        public boolean isValid() {
            return outcome == Outcome.VALID;
        }
    }

    /** Today's home fixtures of the gate's club with the scanned counter. */
    public record GateDay(List<Fixture> fixtures, long scanned) {
    }

    private final TicketCodes codes;
    private final TicketRepository ticketRepository;
    private final FixtureRepository fixtureRepository;
    private final AuditService auditService;
    private final Clock clock;

    public TicketScanService(TicketCodes codes, TicketRepository ticketRepository, FixtureRepository fixtureRepository,
                             AuditService auditService, Clock clock) {
        this.codes = codes;
        this.ticketRepository = ticketRepository;
        this.fixtureRepository = fixtureRepository;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public GateDay today(UserPrincipal gateUser) {
        requireGate(gateUser);
        LocalDate today = LocalDate.now(clock);
        List<Fixture> fixtures = fixtureRepository.findHomeFrom(gateUser.getClubId(), today.atStartOfDay()).stream()
                .filter(f -> f.getMatchDate().toLocalDate().equals(today)).toList();
        long scanned = fixtures.stream().mapToLong(f -> ticketRepository.scannedCount(f.getId())).sum();
        return new GateDay(fixtures, scanned);
    }

    @Transactional
    public ScanResult scan(UserPrincipal gateUser, String gate, String input, String ip) {
        requireGate(gateUser);
        String text = input == null ? "" : input.trim();
        String bare = text.replaceAll("[\\s-]", "").toLowerCase();
        Optional<String> code = TicketCodes.isTicketCode(bare) ? Optional.of(bare) : codes.verify(text);
        if (code.isEmpty()) {
            return reject(gateUser, gate, null, Outcome.FAKE, null, ip, counter(gateUser));
        }
        Optional<Ticket> found = ticketRepository.findByCode(code.get());
        if (found.isEmpty()) {
            return reject(gateUser, gate, null, Outcome.FAKE, null, ip, counter(gateUser));
        }
        Ticket t = found.get();
        Fixture f = t.getOrder().getFixture();
        String match = f.getHomeClub().getName() + " - " + f.getAwayClub().getName();
        if (!f.getHomeClub().getId().equals(gateUser.getClubId())) {
            return reject(gateUser, gate, t, Outcome.WRONG_MATCH, match, ip, counter(gateUser));
        }
        if (!f.getMatchDate().toLocalDate().equals(LocalDate.now(clock))) {
            return reject(gateUser, gate, t, Outcome.WRONG_DAY, match, ip, counter(gateUser));
        }
        if (t.getStatus() == TicketStatus.CANCELLED) {
            return reject(gateUser, gate, t, Outcome.CANCELLED, match, ip, counter(gateUser));
        }
        if (t.getStatus() == TicketStatus.USED) {
            return reject(gateUser, gate, t, Outcome.ALREADY_USED, match, ip, counter(gateUser));
        }
        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        if (ticketRepository.markUsed(t.getId(), now, gateUser.getId(), cut(gate)) == 0) {
            // another gate was faster (or it was cancelled a moment ago)
            boolean cancelled = state(t).map(s -> "CANCELLED".equals(s[0])).orElse(false);
            return reject(gateUser, gate, t, cancelled ? Outcome.CANCELLED : Outcome.ALREADY_USED, match, ip, counter(gateUser));
        }
        auditService.log(gateUser.getId(), AuditAction.UPDATE, "tickets", t.getId(), AuditJson.of("status", "VALID"),
                AuditJson.of("status", "USED", "gate", cut(gate), "fixtureId", f.getId()), ip);
        return new ScanResult(Outcome.VALID, t.getCategory().getName(), now, cut(gate), match, counter(gateUser));
    }

    private ScanResult reject(UserPrincipal gateUser, String gate, Ticket t, Outcome outcome, String match, String ip,
                              long counter) {
        auditService.log(gateUser.getId(), AuditAction.REJECT, "tickets", t == null ? null : t.getId(), null,
                AuditJson.of("scan", outcome, "gate", cut(gate)), ip);
        LocalDateTime usedAt = null;
        String usedGate = null;
        if (t != null && outcome == Outcome.ALREADY_USED) {
            // the entity may be older than another gate's scan: read the stored values
            Optional<Object[]> s = state(t);
            usedAt = s.map(r -> toDateTime(r[1])).orElse(t.getScannedAt());
            usedGate = s.map(r -> (String) r[2]).orElse(t.getGate());
        }
        return new ScanResult(outcome, t == null ? null : t.getCategory().getName(), usedAt, usedGate, match, counter);
    }

    private Optional<Object[]> state(Ticket t) {
        List<Object[]> rows = ticketRepository.currentState(t.getId());
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    private static LocalDateTime toDateTime(Object o) {
        if (o instanceof LocalDateTime d) {
            return d;
        }
        if (o instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime();
        }
        return null;
    }

    private long counter(UserPrincipal gateUser) {
        LocalDate today = LocalDate.now(clock);
        return fixtureRepository.findHomeFrom(gateUser.getClubId(), today.atStartOfDay()).stream()
                .filter(f -> f.getMatchDate().toLocalDate().equals(today))
                .mapToLong(f -> ticketRepository.scannedCount(f.getId())).sum();
    }

    private static void requireGate(UserPrincipal u) {
        if (u == null || u.getRole() != Role.GATE || u.getClubId() == null) {
            throw new AccessDeniedException("Only gate staff of a club can scan tickets");
        }
    }

    private static String cut(String gate) {
        if (gate == null || gate.isBlank()) {
            return null;
        }
        String g = gate.trim();
        return g.length() > 30 ? g.substring(0, 30) : g;
    }
}
