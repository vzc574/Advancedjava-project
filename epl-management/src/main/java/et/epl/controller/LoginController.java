package et.epl.controller;

import et.epl.security.CurrentUser;
import et.epl.security.LoginAttemptService;
import et.epl.security.LoginFailureHandler;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * GET /login shows the login form (templates/login.html).
 * POST /login is handled by Spring Security itself (see SecurityConfig).
 */
@Controller
public class LoginController {

    private final CurrentUser currentUser;
    private final LoginAttemptService loginAttemptService;
    private final boolean showDemoAccounts;

    public LoginController(CurrentUser currentUser, LoginAttemptService loginAttemptService,
                           @Value("${epl.show-demo-accounts:false}") boolean showDemoAccounts) {
        this.currentUser = currentUser;
        this.loginAttemptService = loginAttemptService;
        this.showDemoAccounts = showDemoAccounts;
    }

    @GetMapping("/login")
    public String login(@RequestParam(required = false) String blocked, HttpSession session, Model model) {
        // already logged in: no need to see the form
        if (currentUser.find().isPresent()) {
            return "redirect:/dashboard";
        }
        String lastUsername = (String) session.getAttribute(LoginFailureHandler.LAST_USERNAME);
        session.removeAttribute(LoginFailureHandler.LAST_USERNAME);

        model.addAttribute("lastUsername", lastUsername == null ? "" : lastUsername);
        model.addAttribute("blockedMinutes",
                blocked != null && lastUsername != null ? loginAttemptService.minutesLeft(lastUsername) : 15);
        model.addAttribute("showDemoAccounts", showDemoAccounts);
        return "login";
    }
}
