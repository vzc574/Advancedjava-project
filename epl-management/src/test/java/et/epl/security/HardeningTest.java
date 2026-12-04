package et.epl.security;

import et.epl.config.SecurityConfig;
import et.epl.entity.enums.Role;
import et.epl.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Stage 12B: security headers, actuator, error pages, password rule, first administrator. */
@SpringBootTest
@AutoConfigureMockMvc
class HardeningTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired et.epl.service.AuditService auditService;
    @Autowired et.epl.config.AppProperties app;

    @Test
    void securityHeadersOnEveryPage() throws Exception {
        for (String url : new String[]{"/", "/login", "/standings", "/does-not-exist"}) {
            mvc.perform(get(url))
                    .andExpect(header().string("Content-Security-Policy", SecurityConfig.CSP))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string("X-Frame-Options", "DENY"))
                    .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                    .andExpect(header().string("Permissions-Policy", SecurityConfig.PERMISSIONS_POLICY))
                    // HSTS only in the prod profile (needs HTTPS)
                    .andExpect(header().doesNotExist("Strict-Transport-Security"));
        }
        assertFalse(SecurityConfig.CSP.contains("unsafe-eval"));
        assertTrue(SecurityConfig.CSP.contains("script-src 'self';"), "no inline scripts allowed");
    }

    @Test
    void onlyTheHealthEndpointIsPublicAndWithoutDetails() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist())
                .andExpect(jsonPath("$.details").doesNotExist());
        MockHttpSession admin = (MockHttpSession) mvc.perform(formLogin("/login").user("admin").password("1234"))
                .andReturn().getRequest().getSession(false);
        for (String url : new String[]{"/actuator", "/actuator/env", "/actuator/beans", "/actuator/heapdump",
                "/actuator/metrics", "/actuator/loggers", "/actuator/info"}) {
            int st = mvc.perform(get(url).session(admin)).andReturn().getResponse().getStatus();
            assertTrue(st == 403 || st == 404, url + " -> " + st);
        }
    }

    @Test
    void errorPagesShowNoInternals() throws Exception {
        MockHttpSession director = (MockHttpSession) mvc.perform(formLogin("/login").user("director1").password("1234"))
                .andReturn().getRequest().getSession(false);
        // a number that is not a number: 400 page, no exception class, no stack trace
        mvc.perform(get("/director/contracts/abc").session(director))
                .andExpect(content().string(not(containsString("Exception"))))
                .andExpect(content().string(not(containsString("at et.epl"))))
                .andExpect(content().string(not(containsString("Whitelabel"))));
        mvc.perform(get("/admin/dashboard").session(director)).andExpect(status().isForbidden())
                .andExpect(content().string(not(containsString("Exception"))));
    }

    @Test
    void passwordPolicy() {
        assertTrue(PasswordPolicy.isValid("Addis2026"));
        assertFalse(PasswordPolicy.isValid("short1"));          // < 8
        assertFalse(PasswordPolicy.isValid("onlyletters"));     // no digit
        assertFalse(PasswordPolicy.isValid("1234567890"));      // no letter
        assertFalse(PasswordPolicy.isValid("a1".repeat(37)));   // 74 > 72
        assertThrows(PasswordPolicy.WeakPasswordException.class, () -> PasswordPolicy.check("password"));
    }

    @Test
    @Transactional
    void weakNewPasswordIsRefusedOnTheProfilePage() throws Exception {
        MockHttpSession s = (MockHttpSession) mvc.perform(formLogin("/login").user("director3").password("1234"))
                .andReturn().getRequest().getSession(false);
        mvc.perform(get("/profile").session(s)).andExpect(status().isOk());   // really logged in
        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE username = 'director3'", String.class);
        mvc.perform(post("/profile/password").session(s).with(csrf()).param("currentPassword", "1234")
                .param("newPassword", "abcdefgh").param("confirmPassword", "abcdefgh"))
                .andExpect(status().isOk())                                   // the form again, with the error
                .andExpect(content().string(containsString("letters and numbers")));
        assertEquals(hash, jdbc.queryForObject("SELECT password_hash FROM users WHERE username = 'director3'", String.class));
        // letters AND digits: accepted
        mvc.perform(post("/profile/password").session(s).with(csrf()).param("currentPassword", "1234")
                .param("newPassword", "Stronger2026").param("confirmPassword", "Stronger2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash().attribute("passwordChanged", true));
    }

    @Test
    @Transactional
    void firstAdministratorOnlyWhenNoActiveAdminExists() {
        FirstAdminCreator existing = new FirstAdminCreator(userRepository, passwordEncoder, auditService, app,
                "newadmin", "Initial2026", "First Admin");
        assertFalse(existing.createIfNeeded(), "the demo admin is active: nothing is created");

        jdbc.update("UPDATE users SET active = FALSE WHERE role = 'ADMIN'");
        assertThrows(IllegalStateException.class, () -> new FirstAdminCreator(userRepository, passwordEncoder,
                auditService, app, "newadmin", "weak", "x").createIfNeeded());
        assertTrue(new FirstAdminCreator(userRepository, passwordEncoder, auditService, app,
                "newadmin", "Initial2026", "First Admin").createIfNeeded());
        var u = userRepository.findByUsername("newadmin").orElseThrow();
        assertEquals(Role.ADMIN, u.getRole());
        assertTrue(u.getMustChangePassword());
        assertTrue(passwordEncoder.matches("Initial2026", u.getPasswordHash()));
        assertFalse(u.getPasswordHash().contains("Initial2026"));
        String audit = jdbc.queryForObject("SELECT new_value FROM audit_log WHERE table_name = 'users' AND record_id = ? "
                + "AND action = 'CREATE'", String.class, u.getId());
        assertFalse(audit.contains("Initial2026"), "no password in the audit log");
        // second start: an active admin exists now
        assertFalse(new FirstAdminCreator(userRepository, passwordEncoder, auditService, app,
                "other", "Initial2026", "x").createIfNeeded());
    }
}
