package et.epl.security;

import et.epl.entity.User;
import et.epl.entity.enums.AuditAction;
import et.epl.repository.UserRepository;
import et.epl.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * After a failed login: write it to audit_log, count it, and block the username
 * for 15 minutes after 5 failures in 15 minutes (see {@link LoginAttemptService}).
 */
@Component
public class LoginFailureHandler implements AuthenticationFailureHandler {

    /** Session attribute: the username typed last time, so the login form can show it again. */
    public static final String LAST_USERNAME = "EPL_LAST_USERNAME";

    private final AuditService auditService;
    private final UserRepository userRepository;
    private final LoginAttemptService loginAttemptService;

    public LoginFailureHandler(AuditService auditService, UserRepository userRepository,
                               LoginAttemptService loginAttemptService) {
        this.auditService = auditService;
        this.userRepository = userRepository;
        this.loginAttemptService = loginAttemptService;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        String username = request.getParameter("username");
        username = username == null ? "" : username.trim();
        if (username.length() > 60) {
            username = username.substring(0, 60);   // users.username is VARCHAR(60)
        }

        boolean blocked;
        if (exception instanceof LockedException || loginAttemptService.isBlocked(username)) {
            blocked = true;                           // already blocked: do not extend the block
        } else {
            blocked = loginAttemptService.loginFailed(username);
        }

        // user id is null when the username does not exist; the typed username goes in new_value
        Integer userId = username.isEmpty() ? null
                : userRepository.findByUsername(username).map(User::getId).orElse(null);
        auditService.log(userId, AuditAction.LOGIN, "users", userId, null,
                "FAILED login for username '" + username + "'" + (blocked ? " (blocked)" : ""),
                request.getRemoteAddr());

        request.getSession().setAttribute(LAST_USERNAME, username);
        response.sendRedirect(request.getContextPath() + (blocked ? "/login?blocked" : "/login?error"));
    }
}
