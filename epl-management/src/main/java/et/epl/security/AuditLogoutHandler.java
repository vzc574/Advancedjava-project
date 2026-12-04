package et.epl.security;

import et.epl.entity.enums.AuditAction;
import et.epl.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.stereotype.Component;

/** Writes LOGOUT to audit_log when a logged-in user presses Logout (POST /logout). */
@Component
public class AuditLogoutHandler implements LogoutHandler {

    private final AuditService auditService;

    public AuditLogoutHandler(AuditService auditService) {
        this.auditService = auditService;
    }

    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof UserPrincipal user) {
            auditService.log(user.getId(), AuditAction.LOGOUT, "users", user.getId(),
                    null, "Logged out", request.getRemoteAddr());
        }
    }
}
