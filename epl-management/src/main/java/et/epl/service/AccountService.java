package et.epl.service;

import et.epl.entity.User;
import et.epl.entity.enums.AuditAction;
import et.epl.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The logged-in user's own account: profile data and password change. */
@Service
public class AccountService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final java.time.Clock clock;

    public AccountService(UserRepository userRepository, PasswordEncoder passwordEncoder, AuditService auditService,
                          java.time.Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.clock = clock;
    }

    /** Loads the user with the club name ready for the profile page. */
    @Transactional(readOnly = true)
    public User getAccount(Integer userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalStateException("User " + userId + " not found"));
        if (user.getClub() != null) {
            user.getClub().getName();   // load the club while the transaction is open
        }
        return user;
    }

    /**
     * Changes the password. The caller has already checked length and confirmation (PasswordChangeForm).
     * Writes an UPDATE row to audit_log WITHOUT any password or hash in it.
     *
     * @throws WrongPasswordException   if the current password is wrong
     * @throws SamePasswordException    if the new password equals the current one
     */
    @Transactional
    public void changePassword(Integer userId, String currentPassword, String newPassword, String ipAddress) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalStateException("User " + userId + " not found"));
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new WrongPasswordException();
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new SamePasswordException();
        }
        et.epl.security.PasswordPolicy.check(newPassword);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(Boolean.FALSE);
        userRepository.save(user);

        auditService.log(userId, AuditAction.UPDATE, "users", userId,
                "password_hash", "password changed", ipAddress);
    }

    /**
     * A successful login: sets last_login_at. Returns true if the user must still change a temporary password.
     */
    @Transactional
    public boolean recordSuccessfulLogin(Integer userId) {
        userRepository.touchLastLogin(userId, java.time.LocalDateTime.now(clock));
        return userRepository.findById(userId).map(u -> Boolean.TRUE.equals(u.getMustChangePassword())).orElse(false);
    }

    public static class WrongPasswordException extends RuntimeException {
        public WrongPasswordException() {
            super("Current password is wrong");
        }
    }

    public static class SamePasswordException extends RuntimeException {
        public SamePasswordException() {
            super("New password is the same as the current one");
        }
    }
}
