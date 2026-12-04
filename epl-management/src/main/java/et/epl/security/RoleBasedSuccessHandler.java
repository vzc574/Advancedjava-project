package et.epl.security;

import et.epl.entity.enums.AuditAction;
import et.epl.service.AccountService;
import et.epl.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.WebAttributes;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * After a correct login: clear the failed-login counter, write LOGIN to audit_log, remember last_login_at,
 * and send the user to the dashboard of their role - or to /profile while he still has a temporary password.
 */
@Component
public class RoleBasedSuccessHandler implements AuthenticationSuccessHandler {

    private final AuditService auditService;
    private final LoginAttemptService loginAttemptService;
    private final AccountService accountService;

    public RoleBasedSuccessHandler(AuditService auditService, LoginAttemptService loginAttemptService,
                                   AccountService accountService) {
        this.auditService = auditService;
        this.loginAttemptService = loginAttemptService;
        this.accountService = accountService;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        UserPrincipal user = (UserPrincipal) authentication.getPrincipal();
        loginAttemptService.loginSucceeded(user.getUsername());

        auditService.log(user.getId(), AuditAction.LOGIN, "users", user.getId(),
                null, "Logged in", request.getRemoteAddr());

        // last_login_at = now; true if the user still has a temporary password
        boolean mustChange = accountService.recordSuccessfulLogin(user.getId());

        HttpSession session = request.getSession();
        session.removeAttribute(WebAttributes.AUTHENTICATION_EXCEPTION);
        session.removeAttribute(LoginFailureHandler.LAST_USERNAME);
        if (mustChange) {
            session.setAttribute(PasswordChangeRequiredFilter.SESSION_FLAG, Boolean.TRUE);
            response.sendRedirect(request.getContextPath() + "/profile");
            return;
        }
        response.sendRedirect(request.getContextPath() + RoleUrls.dashboardFor(user.getRole()));
    }
}
