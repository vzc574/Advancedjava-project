package et.epl.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * The page Spring Security shows when a logged-in user opens a page of another role
 * (SecurityConfig: accessDeniedPage("/error/403")).
 * 404 and 500 pages are shown by Spring Boot itself from templates/error/404.html and 500.html.
 */
@Controller
public class ErrorPageController {

    // all HTTP methods: a forbidden POST is forwarded here as a POST
    @RequestMapping("/error/403")
    public String accessDenied(HttpServletResponse response) {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        return "error/403";
    }
}
