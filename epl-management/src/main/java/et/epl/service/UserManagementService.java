package et.epl.service;

import et.epl.dto.UserCreateForm;
import et.epl.entity.Player;
import et.epl.entity.User;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.PlayerStatus;
import et.epl.entity.enums.Role;
import et.epl.repository.ClubRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.UserRepository;
import et.epl.security.PasswordGenerator;
import et.epl.security.UserPrincipal;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Creating and managing user accounts (director/staff-users and admin/users).
 * <ul>
 *   <li>A DIRECTOR may create and manage only PLAYER and MANAGER accounts of his own club - never a DIRECTOR,
 *       so nobody can create a fake second director to approve his own expenses.</li>
 *   <li>The ADMIN may create every role.</li>
 *   <li>New accounts and resets get a random 12-character temporary password, shown ONCE; only the BCrypt hash
 *       is stored and the user must change it at the next login. Passwords are never written to the audit log.</li>
 *   <li>Accounts are never deleted, only deactivated (not your own); a deactivated user's sessions end at once.</li>
 * </ul>
 */
@Service
public class UserManagementService {

    public static final Set<Role> DIRECTOR_MAY_CREATE = EnumSet.of(Role.PLAYER, Role.MANAGER, Role.GATE, Role.MEDICAL, Role.ACADEMY);
    private static final Set<Role> CLUB_ROLES = EnumSet.of(Role.PLAYER, Role.MANAGER, Role.DIRECTOR, Role.GATE, Role.MEDICAL, Role.ACADEMY);

    private final UserRepository userRepository;
    private final PlayerRepository playerRepository;
    private final ClubRepository clubRepository;
    private final PasswordEncoder passwordEncoder;
    private final SessionRegistry sessionRegistry;
    private final AuditService auditService;

    public UserManagementService(UserRepository userRepository, PlayerRepository playerRepository,
                                 ClubRepository clubRepository, PasswordEncoder passwordEncoder,
                                 SessionRegistry sessionRegistry, AuditService auditService) {
        this.userRepository = userRepository;
        this.playerRepository = playerRepository;
        this.clubRepository = clubRepository;
        this.passwordEncoder = passwordEncoder;
        this.sessionRegistry = sessionRegistry;
        this.auditService = auditService;
    }

    /** Shown once on the screen after create / reset. */
    public record TemporaryPassword(Integer userId, String username, String password) {
    }

    public record UserRow(Integer id, String fullName, String username, Role role, String clubName, boolean active,
                          boolean mustChangePassword, java.time.LocalDateTime lastLoginAt, String playerName) {
    }

    // ------------------------------------------------------------------ lists

    @Transactional(readOnly = true)
    public List<UserRow> clubUsers(Integer clubId) {
        return userRepository.findByClubIdOrderByFullNameAsc(clubId).stream().map(UserManagementService::row).toList();
    }

    @Transactional(readOnly = true)
    public List<UserRow> search(Integer clubId, Role role, Boolean active) {
        return userRepository.search(clubId, role, active).stream().map(UserManagementService::row).toList();
    }

    /** ACTIVE players of the club without an account (for new PLAYER accounts). */
    @Transactional(readOnly = true)
    public List<Player> playersWithoutAccount(Integer clubId) {
        return clubId == null ? List.of() : playerRepository.findWithoutAccount(clubId, PlayerStatus.ACTIVE);
    }

    private static UserRow row(User u) {
        return new UserRow(u.getId(), u.getFullName(), u.getUsername(), u.getRole(),
                u.getClub() == null ? null : u.getClub().getName(), Boolean.TRUE.equals(u.getActive()),
                Boolean.TRUE.equals(u.getMustChangePassword()), u.getLastLoginAt(),
                u.getPlayer() == null ? null : u.getPlayer().getFirstName() + " " + u.getPlayer().getLastName());
    }

    // ------------------------------------------------------------------ create

    @Transactional
    public TemporaryPassword create(UserPrincipal actor, UserCreateForm form, String ip) {
        Role role = form.getRole();
        if (role == Role.REFEREE) {
            // Stage 16A: a referee account always comes with its referee record (licence, grade, home city)
            throw new BusinessRuleException(Msg.t("error.userManagement.refereeOnRefereesPage"));
        }
        Integer clubId;
        if (actor.getRole() == Role.DIRECTOR) {
            if (!DIRECTOR_MAY_CREATE.contains(role)) {
                throw new BusinessRuleException(Msg.t("error.userManagement.aDirectorCanOnlyCreate"));
            }
            clubId = actor.getClubId();
        } else if (actor.getRole() == Role.ADMIN) {
            clubId = CLUB_ROLES.contains(role) ? form.getClubId() : null;
            if (CLUB_ROLES.contains(role) && clubId == null) {
                throw new BusinessRuleException(Msg.t("error.userManagement.chooseTheClubForA", role));
            }
        } else {
            throw new AccessDeniedException("Not allowed to create users");
        }

        String username = form.getUsername().trim();
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new BusinessRuleException(Msg.t("error.userManagement.theUsernameIsAlreadyTaken", username));
        }

        Player player = null;
        if (role == Role.PLAYER) {
            if (form.getPlayerId() == null) {
                throw new BusinessRuleException(Msg.t("error.userManagement.chooseThePlayerThisAccount"));
            }
            player = playerRepository.findById(form.getPlayerId())
                    .orElseThrow(() -> new BusinessRuleException(Msg.t("error.userManagement.playerNotFound")));
            if (player.getClub() == null || !player.getClub().getId().equals(clubId)) {
                throw new BusinessRuleException(Msg.t("error.userManagement.thePlayerMustBelongTo"));
            }
            if (player.getStatus() != PlayerStatus.ACTIVE) {
                throw new BusinessRuleException(Msg.t("error.userManagement.onlyAnActivePlayerCan"));
            }
            if (userRepository.findByPlayerId(player.getId()).isPresent()) {
                throw new BusinessRuleException(Msg.t("error.userManagement.thisPlayerAlreadyHasAn"));
            }
        }

        String password = PasswordGenerator.generate();
        User u = new User();
        u.setUsername(username);
        u.setPasswordHash(passwordEncoder.encode(password));
        u.setFullName(form.getFullName().trim());
        u.setEmail(blankToNull(form.getEmail()));
        u.setPhone(blankToNull(form.getPhone()));
        u.setRole(role);
        u.setClub(clubId == null ? null : clubRepository.findById(clubId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.userManagement.clubNotFound"))));
        u.setPlayer(player);
        u.setActive(Boolean.TRUE);
        u.setMustChangePassword(Boolean.TRUE);
        userRepository.save(u);

        // never the password or its hash
        auditService.log(actor.getId(), AuditAction.CREATE, "users", u.getId(), null,
                AuditJson.of("username", username, "role", role, "clubId", clubId,
                        "playerId", player == null ? null : player.getId(), "mustChangePassword", true), ip);
        return new TemporaryPassword(u.getId(), username, password);
    }

    // ------------------------------------------------------------------ manage

    @Transactional
    public void setActive(UserPrincipal actor, Integer userId, boolean active, String ip) {
        User u = manageable(actor, userId);
        if (u.getId().equals(actor.getId())) {
            throw new BusinessRuleException(Msg.t("error.userManagement.youCannotDeactivateOrReactivate"));
        }
        if (Boolean.valueOf(active).equals(u.getActive())) {
            throw new BusinessRuleException(Msg.t("error.userManagement.thisAccountIsAlready", (active ? "active." : "inactive.")));
        }
        u.setActive(active);
        userRepository.save(u);
        if (!active) {
            endSessions(u.getId());
        }
        auditService.log(actor.getId(), AuditAction.UPDATE, "users", u.getId(), AuditJson.of("active", !active),
                AuditJson.of("active", active), ip);
    }

    @Transactional
    public TemporaryPassword resetPassword(UserPrincipal actor, Integer userId, String ip) {
        User u = manageable(actor, userId);
        if (u.getId().equals(actor.getId())) {
            throw new BusinessRuleException(Msg.t("error.userManagement.changeYourOwnPasswordOn"));
        }
        String password = PasswordGenerator.generate();
        u.setPasswordHash(passwordEncoder.encode(password));
        u.setMustChangePassword(Boolean.TRUE);
        userRepository.save(u);
        endSessions(u.getId());
        auditService.log(actor.getId(), AuditAction.PASSWORD_RESET, "users", u.getId(), null,
                AuditJson.of("username", u.getUsername(), "mustChangePassword", true), ip);
        return new TemporaryPassword(u.getId(), u.getUsername(), password);
    }

    /** A director may manage PLAYER and MANAGER accounts of his own club; the admin every account. */
    private User manageable(UserPrincipal actor, Integer userId) {
        User u = userRepository.findById(userId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.userManagement.userNotFound")));
        if (actor.getRole() == Role.ADMIN) {
            return u;
        }
        if (actor.getRole() == Role.DIRECTOR && u.getClub() != null && u.getClub().getId().equals(actor.getClubId())) {
            if (u.getId().equals(actor.getId()) || DIRECTOR_MAY_CREATE.contains(u.getRole())) {
                return u;
            }
            throw new AccessDeniedException("A director can only manage PLAYER and MANAGER accounts");
        }
        throw new AccessDeniedException("User of another club");
    }

    /** Ends every open session of a user (they are logged out on their next click). */
    void endSessions(Integer userId) {
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            if (principal instanceof UserPrincipal p && p.getId().equals(userId)) {
                for (SessionInformation session : sessionRegistry.getAllSessions(principal, false)) {
                    session.expireNow();
                }
            }
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
