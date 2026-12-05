package et.epl.security;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * ROLE ACCESS MATRIX: EVERY URL of every controller (read from Spring MVC, so a new page is checked automatically)
 * for anonymous, PLAYER, MANAGER, DIRECTOR, ADMIN, GOVERNMENT, GATE (Stage 15A), REFEREE (Stage 16A) and MEDICAL
 * (Stage 16B, club doctor of club 1) and ACADEMY (Stage 17A, academy coach of club 1).
 * <ul>
 *   <li>not allowed + anonymous -> 302 to /login</li>
 *   <li>not allowed + logged in  -> 403</li>
 *   <li>allowed                  -> neither of the two (200, a redirect inside the area, 400 or 404 for id 1), never 500</li>
 * </ul>
 * The expected rights are written here ({@link #allowed}) independently from SecurityConfig. POST URLs are only
 * sent by users who may NOT use them (they must be refused before anything changes).
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AccessMatrixTest {

    static final String ANON = "ANONYMOUS";
    static final Map<String, String> USERS = new LinkedHashMap<>();

    static {
        USERS.put("PLAYER", "player1");
        USERS.put("MANAGER", "manager1");
        USERS.put("DIRECTOR", "director1");
        USERS.put("ADMIN", "admin");
        USERS.put("GOVERNMENT", "gov");
        USERS.put("GATE", "gate1");   // Stage 15A
        USERS.put("REFEREE", "ref1"); // Stage 16A
        USERS.put("MEDICAL", "med1"); // Stage 16B
        USERS.put("ACADEMY", "acad1"); // Stage 17A
    }

    @Autowired MockMvc mvc;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;

    private final Map<String, MockHttpSession> sessions = new LinkedHashMap<>();

    @BeforeAll
    void login() throws Exception {
        for (Map.Entry<String, String> u : USERS.entrySet()) {
            sessions.put(u.getKey(), (MockHttpSession) mvc.perform(formLogin("/login").user(u.getValue()).password("1234"))
                    .andReturn().getRequest().getSession(false));
        }
    }

    /** The access specification: may this role use this URL? (role ANONYMOUS = not logged in) */
    static boolean allowed(String role, String method, String url) {
        boolean anon = ANON.equals(role);
        if (isPublic(url)) {
            return true;
        }
        if (anon) {
            return false;
        }
        if (url.startsWith("/player/")) return role.equals("PLAYER");
        if (url.startsWith("/manager/")) return role.equals("MANAGER");
        if (url.startsWith("/director/")) return role.equals("DIRECTOR");
        if (url.startsWith("/admin/")) return role.equals("ADMIN");
        if (url.startsWith("/government/")) return role.equals("GOVERNMENT");
        if (url.equals("/gate") || url.startsWith("/gate/")) return role.equals("GATE");
        if (url.equals("/referee") || url.startsWith("/referee/")) return role.equals("REFEREE");
        if (url.equals("/medical") || url.startsWith("/medical/")) return role.equals("MEDICAL");
        if (url.equals("/academy") || url.startsWith("/academy/")) return Set.of("ACADEMY", "DIRECTOR").contains(role);
        if (url.equals("/market/transfer-history")) return Set.of("DIRECTOR", "MANAGER", "ADMIN", "GOVERNMENT").contains(role);
        if (url.startsWith("/market/direct-transfer")) return role.equals("DIRECTOR");
        if (url.startsWith("/market/")) return method.equals("POST") ? role.equals("DIRECTOR") : Set.of("DIRECTOR", "MANAGER").contains(role);
        if (url.startsWith("/ws")) return Set.of("DIRECTOR", "MANAGER").contains(role);
        // private files: signed sponsorship contracts (club director, admin, government) and expense receipts
        // (club director, the requester, admin, government; expense 1 was requested by manager2, not manager1)
        if (url.matches("/contracts/\\d+/document") || url.matches("/expenses/\\d+/receipt")) {
            return Set.of("DIRECTOR", "ADMIN", "GOVERNMENT").contains(role);
        }
        // /profile, /dashboard, /logout and every other URL: any logged-in user
        return true;
    }

    static boolean isPublic(String url) {
        return url.equals("/") || url.equals("/clubs") || url.startsWith("/club/") || url.equals("/fixtures")
                || url.equals("/standings") || url.equals("/transparency") || url.equals("/transparency.csv")
                || url.startsWith("/news/") || url.equals("/login") || url.startsWith("/error")
                || url.equals("/actuator/health")
                // Stage 13: public player pages
                || url.equals("/players") || url.startsWith("/players/") || url.equals("/stats") || url.equals("/trophies")
                // Stage 15A: public ticket sale
                || url.equals("/tickets") || url.startsWith("/tickets/")
                // Stage 16A: integrity reporting (anonymous)
                || url.equals("/integrity") || url.startsWith("/integrity/");
    }

    record Endpoint(String method, String url) {
    }

    /** Every URL pattern of every controller, path variables replaced by 1. */
    private List<Endpoint> endpoints() {
        Set<String> seen = new TreeSet<>();
        for (Map.Entry<RequestMappingInfo, ?> e : mappings.getHandlerMethods().entrySet()) {
            RequestMappingInfo info = e.getKey();
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            for (String pattern : info.getPatternValues()) {
                if (pattern.equals("/error") || pattern.startsWith("/login")) {
                    continue;   // Spring's error handler and the login form itself
                }
                String url = pattern.replaceAll("\\{[^}]+}", "1");
                if (methods.isEmpty() || methods.contains(RequestMethod.GET)) {
                    seen.add("GET " + url);
                }
                if (methods.contains(RequestMethod.POST)) {
                    seen.add("POST " + url);
                }
            }
        }
        List<Endpoint> list = new ArrayList<>();
        for (String s : seen) {
            String[] p = s.split(" ", 2);
            list.add(new Endpoint(p[0], p[1]));
        }
        return list;
    }

    private MockHttpServletResponse call(String role, Endpoint e) throws Exception {
        var req = e.method().equals("GET") ? get(e.url()) : post(e.url()).with(csrf());
        if (!ANON.equals(role)) {
            req.session(sessions.get(role));
        }
        return mvc.perform(req).andReturn().getResponse();
    }

    private static boolean toLogin(MockHttpServletResponse r) {
        String location = r.getRedirectedUrl();
        return r.getStatus() == 302 && location != null && location.endsWith("/login");
    }

    @Test
    void everyUrlForEveryRole() throws Exception {
        List<Endpoint> endpoints = endpoints();
        assertTrue(endpoints.size() > 150, "only " + endpoints.size() + " URLs found");
        List<String> roles = new ArrayList<>();
        roles.add(ANON);
        roles.addAll(USERS.keySet());
        List<String> problems = new ArrayList<>();
        int checks = 0;
        for (Endpoint e : endpoints) {
            for (String role : roles) {
                boolean ok = allowed(role, e.method(), e.url());
                if (ok && e.method().equals("POST")) {
                    continue;   // never change data in this test
                }
                MockHttpServletResponse r = call(role, e);
                checks++;
                int st = r.getStatus();
                String got = st + (r.getRedirectedUrl() == null ? "" : " -> " + r.getRedirectedUrl());
                if (!ok && ANON.equals(role) && !toLogin(r)) {
                    problems.add(e + " " + role + ": expected 302 to /login, got " + got);
                } else if (!ok && !ANON.equals(role) && st != 403) {
                    problems.add(e + " " + role + ": expected 403, got " + got);
                } else if (ok && (st >= 500 || toLogin(r) || (st == 403 && !e.url().startsWith("/error/")))) {
                    // (/error/403 is the 403 page itself and answers with status 403)
                    problems.add(e + " " + role + ": expected access, got " + got);
                }
            }
        }
        System.out.println("AccessMatrixTest: " + endpoints.size() + " URLs, " + checks + " requests");
        assertTrue(problems.isEmpty(), problems.size() + " problems:\n" + String.join("\n", problems));
    }

    @Test
    void sessionIsRefreshedAndLogoutEndsIt() throws Exception {
        // director2 (SecurityFlowTest blocks manager2 with wrong passwords in the same test context)
        MockHttpSession s = (MockHttpSession) mvc.perform(formLogin("/login").user("director2").password("1234"))
                .andReturn().getRequest().getSession(false);
        assertTrue(mvc.perform(get("/director/dashboard").session(s)).andReturn().getResponse().getStatus() == 200);
        mvc.perform(post("/logout").session(s).with(csrf()));
        assertTrue(s.isInvalid(), "logout must invalidate the session");
        // GET /logout does nothing (logout needs POST + CSRF token)
        MockHttpSession s2 = (MockHttpSession) mvc.perform(formLogin("/login").user("director2").password("1234"))
                .andReturn().getRequest().getSession(false);
        mvc.perform(post("/logout").session(s2));   // no CSRF token
        assertTrue(!s2.isInvalid(), "logout without CSRF token must be refused");
    }
}
