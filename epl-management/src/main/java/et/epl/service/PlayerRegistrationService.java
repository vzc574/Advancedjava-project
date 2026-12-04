package et.epl.service;

import et.epl.dto.PlayerRegistrationForm;
import et.epl.entity.Player;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.PlayerStatus;
import et.epl.repository.ClubRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * Player registration: a director registers a player for the OWN club (PENDING); the league admin approves him
 * (ACTIVE, career history opened at the club) or rejects him with a reason (REJECTED; the reason is in the audit log).
 * Hard rules: at least 16 years old, national id unique, shirt number free at the club.
 */
@Service
public class PlayerRegistrationService {

    public static final int MIN_AGE = 16;
    public static final int MAX_SQUAD = 30;
    static final EnumSet<PlayerStatus> SQUAD = EnumSet.of(PlayerStatus.ACTIVE, PlayerStatus.INJURED, PlayerStatus.SUSPENDED);

    private final PlayerRepository playerRepository;
    private final ClubRepository clubRepository;
    private final UserRepository userRepository;
    private final ContractService contractService;
    private final PublicCacheService publicCache;
    private final AuditService auditService;
    private final Clock clock;

    public PlayerRegistrationService(PlayerRepository playerRepository, ClubRepository clubRepository, UserRepository userRepository,
                                     ContractService contractService, PublicCacheService publicCache, AuditService auditService,
                                     Clock clock) {
        this.playerRepository = playerRepository;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.contractService = contractService;
        this.publicCache = publicCache;
        this.auditService = auditService;
        this.clock = clock;
    }

    // ===================================================================== director

    @Transactional
    public Player register(Integer clubId, PlayerRegistrationForm form, Integer userId, String ip) {
        LocalDate today = LocalDate.now(clock);
        int age = Period.between(form.getDateOfBirth(), today).getYears();
        if (age < MIN_AGE) {
            throw new BusinessRuleException(Msg.t("error.registration.tooYoung", MIN_AGE, age));
        }
        String nationalId = form.getNationalId().trim().toUpperCase(java.util.Locale.ROOT);
        if (playerRepository.existsByNationalId(nationalId)) {
            throw new BusinessRuleException(Msg.t("error.registration.nationalIdExists", nationalId));
        }
        if (playerRepository.shirtTaken(clubId, form.getShirtNumber(), -1)) {
            throw new BusinessRuleException(Msg.t("error.registration.shirtTaken", form.getShirtNumber()));
        }
        Player p = new Player();
        p.setFirstName(form.getFirstName().trim());
        p.setLastName(form.getLastName().trim());
        p.setDateOfBirth(form.getDateOfBirth());
        p.setNationalId(nationalId);
        p.setNationality(form.getNationality() == null || form.getNationality().isBlank() ? "Ethiopian" : form.getNationality().trim());
        p.setPosition(form.getPosition());
        p.setShirtNumber(form.getShirtNumber());
        p.setPreferredFoot(form.getPreferredFoot());
        p.setHeightCm(form.getHeightCm());
        p.setWeightKg(form.getWeightKg());
        p.setClub(clubRepository.getReferenceById(clubId));
        p.setStatus(PlayerStatus.PENDING);
        try {
            playerRepository.saveAndFlush(p);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessRuleException(Msg.t("error.registration.nationalIdExists", nationalId));
        }
        auditService.log(userId, AuditAction.CREATE, "players", p.getId(), null,
                AuditJson.of("status", "PENDING", "clubId", clubId, "name", p.getFirstName() + " " + p.getLastName(),
                        "position", p.getPosition(), "shirtNumber", p.getShirtNumber(), "dateOfBirth", p.getDateOfBirth()), ip);
        return p;
    }

    /** The club's registrations waiting for the league, and the rejected ones (director/contracts). */
    @Transactional(readOnly = true)
    public List<Player> waitingForClub(Integer clubId) {
        return playerRepository.findByClubIdAndStatus(clubId, PlayerStatus.PENDING);
    }

    // ===================================================================== admin

    /** One pending registration with the checks the admin sees (warnings, never blocking). */
    public record Pending(Player player, int age, List<String> warnings) {
    }

    @Transactional(readOnly = true)
    public List<Pending> pending() {
        LocalDate today = LocalDate.now(clock);
        List<Pending> out = new ArrayList<>();
        for (Player p : playerRepository.findPendingWithClub()) {
            List<String> warnings = new ArrayList<>();
            int age = Period.between(p.getDateOfBirth(), today).getYears();
            if (age < 18) {
                warnings.add(Msg.t("registration.check.minor", age));
            }
            if (p.getShirtNumber() != null && playerRepository.shirtTaken(p.getClub().getId(), p.getShirtNumber(), p.getId())) {
                warnings.add(Msg.t("registration.check.shirt", p.getShirtNumber()));
            }
            if (playerRepository.samePersonExists(p.getFirstName(), p.getLastName(), p.getDateOfBirth(), p.getId())) {
                warnings.add(Msg.t("registration.check.duplicate"));
            }
            int squad = playerRepository.findByClubAndStatuses(p.getClub().getId(), SQUAD).size();
            if (squad >= MAX_SQUAD) {
                warnings.add(Msg.t("registration.check.squad", squad, MAX_SQUAD));
            }
            out.add(new Pending(p, age, warnings));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<Player> recentlyRejected() {
        return playerRepository.findRecentlyRejected();
    }

    /** PENDING -> ACTIVE; the career history at the club starts today. */
    @Transactional
    public Player approve(Integer playerId, Integer adminId, String ip) {
        Player p = pending(playerId);
        if (p.getShirtNumber() != null && playerRepository.shirtTaken(p.getClub().getId(), p.getShirtNumber(), p.getId())) {
            throw new BusinessRuleException(Msg.t("error.registration.shirtTaken", p.getShirtNumber()));
        }
        p.setStatus(PlayerStatus.ACTIVE);
        p.setApprovedBy(userRepository.getReferenceById(adminId));
        playerRepository.save(p);
        contractService.moveHistory(p, p.getClub(), LocalDate.now(clock), adminId, ip);
        auditService.log(adminId, AuditAction.APPROVE, "players", p.getId(), AuditJson.of("status", "PENDING"),
                AuditJson.of("status", "ACTIVE", "clubId", p.getClub().getId()), ip);
        afterCommit(publicCache::evictAll);
        return p;
    }

    /** PENDING -> REJECTED with a reason (kept in the audit log). */
    @Transactional
    public Player reject(Integer playerId, String reason, Integer adminId, String ip) {
        String clean = reason == null ? "" : reason.trim();
        if (clean.length() < 5) {
            throw new BusinessRuleException(Msg.t("error.registration.reasonRequired"));
        }
        Player p = pending(playerId);
        p.setStatus(PlayerStatus.REJECTED);
        playerRepository.save(p);
        auditService.log(adminId, AuditAction.REJECT, "players", p.getId(), AuditJson.of("status", "PENDING"),
                AuditJson.of("status", "REJECTED", "reason", clean), ip);
        return p;
    }

    private Player pending(Integer id) {
        Player p = playerRepository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.player.notFound")));
        if (p.getStatus() != PlayerStatus.PENDING) {
            throw new BusinessRuleException(Msg.t("error.registration.notPending"));
        }
        p.getClub().getName();
        return p;
    }

    private static void afterCommit(Runnable r) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    r.run();
                }
            });
        } else {
            r.run();
        }
    }
}
