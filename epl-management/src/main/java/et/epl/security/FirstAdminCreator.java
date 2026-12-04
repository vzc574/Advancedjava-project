package et.epl.security;

import et.epl.config.AppProperties;
import et.epl.entity.User;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.Role;
import et.epl.repository.UserRepository;
import et.epl.service.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The first administrator of a new (empty) production database. On start-up:
 * <ul>
 *   <li>does nothing when ADMIN_USERNAME is empty, or when an ACTIVE administrator exists
 *       (the "system" user 999 is an inactive ADMIN that cannot log in, so it does not count);</li>
 *   <li>otherwise creates ADMIN_USERNAME with ADMIN_INITIAL_PASSWORD (BCrypt, must follow {@link PasswordPolicy}) and
 *       must_change_password = TRUE: the first login only opens /profile until the password is changed.</li>
 * </ul>
 * The password is never logged; after the first login remove ADMIN_INITIAL_PASSWORD from the environment file.
 */
@Component
public class FirstAdminCreator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(FirstAdminCreator.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final AppProperties app;
    private final String username;
    private final String password;
    private final String fullName;

    public FirstAdminCreator(UserRepository userRepository, PasswordEncoder passwordEncoder, AuditService auditService,
                             AppProperties app,
                             @Value("${app.bootstrap.admin-username:}") String username,
                             @Value("${app.bootstrap.admin-password:}") String password,
                             @Value("${app.bootstrap.admin-full-name:League Administrator}") String fullName) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.app = app;
        this.username = username == null ? "" : username.trim();
        this.password = password;
        this.fullName = fullName;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        createIfNeeded();
    }

    /** Returns true when an administrator was created. */
    @Transactional
    public boolean createIfNeeded() {
        if (username.isEmpty()) {
            return false;
        }
        if (userRepository.existsByRoleAndActiveTrue(Role.ADMIN)) {
            log.info("First administrator: an active administrator exists, nothing to do");
            return false;
        }
        if (!username.matches("[A-Za-z0-9._-]{3,60}")) {
            throw new IllegalStateException("ADMIN_USERNAME must be 3 to 60 letters, digits, '.', '_' or '-'");
        }
        if (!PasswordPolicy.isValid(password)) {
            throw new IllegalStateException("ADMIN_INITIAL_PASSWORD must have 8 to 72 characters with letters and numbers");
        }
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new IllegalStateException("ADMIN_USERNAME is already used by a user that is not an active administrator");
        }
        User u = new User();
        u.setUsername(username);
        u.setPasswordHash(passwordEncoder.encode(password));
        u.setFullName(fullName == null || fullName.isBlank() ? "League Administrator" : fullName.trim());
        u.setRole(Role.ADMIN);
        u.setActive(Boolean.TRUE);
        u.setMustChangePassword(Boolean.TRUE);
        userRepository.save(u);
        auditService.log(app.systemUserId(), AuditAction.CREATE, "users", u.getId(), null,
                "{\"role\":\"ADMIN\",\"reason\":\"first administrator from the environment\"}", "127.0.0.1");
        log.warn("First administrator created (id {}). The password must be changed at the first login; "
                + "remove ADMIN_INITIAL_PASSWORD from the environment file now.", u.getId());
        return true;
    }
}
