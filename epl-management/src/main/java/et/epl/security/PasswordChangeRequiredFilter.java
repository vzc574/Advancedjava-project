package et.epl.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * While a user still has a temporary password (users.must_change_password), every page request is sent to
 * /profile until the password is changed. The login success handler sets the session flag; ProfileController
 * removes it after a successful change. Registered in SecurityConfig (not as a @Component, so it runs once,
 * inside the security filter chain, after the user is known).
 */
public class PasswordChangeRequiredFilter extends OncePerRequestFilter {

    public static final String SESSION_FLAG = "EPL_MUST_CHANGE_PASSWORD";

    /** What the user may still open: the profile page, logout and the static files. */
    private static final List<String> ALLOWED = List.of("/profile", "/logout", "/css/", "/js/", "/images/", "/uploads/",
            "/favicon.ico", "/error", "/login");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null && Boolean.TRUE.equals(session.getAttribute(SESSION_FLAG))) {
            String path = request.getRequestURI().substring(request.getContextPath().length());
            boolean allowed = ALLOWED.stream().anyMatch(a -> path.equals(a) || (a.endsWith("/") ? path.startsWith(a)
                    : path.startsWith(a + "/")));
            if (!allowed) {
                response.sendRedirect(request.getContextPath() + "/profile");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
