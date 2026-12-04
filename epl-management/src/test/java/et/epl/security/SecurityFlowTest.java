package et.epl.security;

import et.epl.entity.AuditLog;
import et.epl.entity.enums.AuditAction;
import et.epl.repository.AuditLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The Stage 3 test list, run against the real database (schema.sql demo users, password 1234).
 * @Transactional: everything written here (audit rows, the changed password) is rolled back afterwards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SecurityFlowTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AuditLogRepository auditLogRepository;

    private MockHttpSession login(String username, String password, String expectedRedirect) throws Exception {
        MvcResult result = mvc.perform(formLogin("/login").user(username).password(password))
                .andExpect(redirectedUrl(expectedRedirect))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    @Test
    void everyRoleLandsOnItsOwnDashboard() throws Exception {
        String[][] users = {
                {"admin", "/admin/dashboard", "League Administrator"},
                {"gov", "/government/dashboard", "Ministry Auditor"},
                {"director1", "/director/dashboard", "Club Director"},
                {"manager1", "/manager/dashboard", "Team Manager"},
                {"player1", "/player/dashboard", "Abel Tesfaye"},
        };
        for (String[] u : users) {
            MockHttpSession session = login(u[0], "1234", u[1]);
            mvc.perform(get(u[1]).session(session))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString(u[2])))            // header: full name
                    .andExpect(content().string(containsString("id=\"eplContext\"")))
                    .andExpect(content().string(not(containsString("<script>"))))   // no inline JavaScript (CSP)
                    .andExpect(content().string(not(containsString("sec:authorize"))));
            mvc.perform(get("/dashboard").session(session)).andExpect(redirectedUrl(u[1]));
        }
    }

    @Test
    void sidebarShowsOnlyTheOwnRoleMenu() throws Exception {
        MockHttpSession director = login("director1", "1234", "/director/dashboard");
        mvc.perform(get("/director/dashboard").session(director))
                .andExpect(content().string(containsString("/director/expenses")))
                .andExpect(content().string(not(containsString("/admin/audit-log"))))
                .andExpect(content().string(not(containsString("/player/contract"))));
    }

    @Test
    void wrongRoleGets403AndVisitorGoesToLogin() throws Exception {
        MockHttpSession player = login("player1", "1234", "/player/dashboard");
        mvc.perform(get("/director/expenses").session(player))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/error/403"));
        mvc.perform(get("/admin/dashboard").session(player)).andExpect(status().isForbidden());

        MockHttpSession admin = login("admin", "1234", "/admin/dashboard");
        mvc.perform(get("/admin/dashboard").session(admin)).andExpect(status().isOk());
        mvc.perform(get("/market/transfer-history").session(admin)).andExpect(status().isOk());       // admin sees the transfer history
        mvc.perform(get("/market/transfer-market").session(admin)).andExpect(status().isForbidden());

        mvc.perform(get("/director/dashboard")).andExpect(redirectedUrl("/login"));
    }

    @Test
    void fiveWrongPasswordsBlockTheAccount() throws Exception {
        for (int i = 1; i <= 4; i++) {
            mvc.perform(formLogin("/login").user("manager2").password("wrong" + i))
                    .andExpect(redirectedUrl("/login?error"));
        }
        mvc.perform(formLogin("/login").user("manager2").password("wrong5"))
                .andExpect(redirectedUrl("/login?blocked"));
        // even the right password is refused while blocked
        mvc.perform(formLogin("/login").user("manager2").password("1234"))
                .andExpect(redirectedUrl("/login?blocked"));

        mvc.perform(get("/login?blocked"))
                .andExpect(content().string(containsString("Too many failed logins")));

        // unknown username: audited with user_id NULL and the typed name in new_value
        mvc.perform(formLogin("/login").user("nobody").password("x")).andExpect(redirectedUrl("/login?error"));
        List<AuditLog> rows = auditLogRepository.findAll();
        assertTrue(rows.stream().anyMatch(a -> a.getUser() == null
                && a.getNewValue().contains("'nobody'")), "failed login of unknown user is audited");
        assertTrue(rows.stream().anyMatch(a -> a.getNewValue() != null
                && a.getNewValue().contains("'manager2' (blocked)")), "blocked login is audited");
    }

    @Test
    void logoutAndPasswordChange() throws Exception {
        MockHttpSession session = login("director1", "1234", "/director/dashboard");

        // wrong current password / too short / not matching
        mvc.perform(post("/profile/password").session(session).with(csrf())
                        .param("currentPassword", "bad").param("newPassword", "NewPass2026").param("confirmPassword", "NewPass2026"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("current password is wrong")));
        mvc.perform(post("/profile/password").session(session).with(csrf())
                        .param("currentPassword", "1234").param("newPassword", "short").param("confirmPassword", "short"))
                .andExpect(content().string(containsString("8 to 72 characters")));
        mvc.perform(post("/profile/password").session(session).with(csrf())
                        .param("currentPassword", "1234").param("newPassword", "NewPass2026").param("confirmPassword", "Other2026x"))
                .andExpect(content().string(containsString("do not match")));
        // without the CSRF token the form is refused
        mvc.perform(post("/profile/password").session(session)
                        .param("currentPassword", "1234").param("newPassword", "NewPass2026").param("confirmPassword", "NewPass2026"))
                .andExpect(status().isForbidden());

        // correct change
        mvc.perform(post("/profile/password").session(session).with(csrf())
                        .param("currentPassword", "1234").param("newPassword", "NewPass2026").param("confirmPassword", "NewPass2026"))
                .andExpect(redirectedUrl("/profile"));

        mvc.perform(post("/logout").session(session).with(csrf())).andExpect(redirectedUrl("/login?logout"));
        mvc.perform(get("/director/dashboard").session(session)).andExpect(redirectedUrl("/login"));

        login("director1", "1234", "/login?error");
        login("director1", "NewPass2026", "/director/dashboard");

        List<AuditLog> rows = auditLogRepository.findAll();
        assertTrue(rows.stream().anyMatch(a -> a.getAction() == AuditAction.LOGOUT), "LOGOUT audited");
        assertTrue(rows.stream().anyMatch(a -> a.getAction() == AuditAction.UPDATE
                && "password changed".equals(a.getNewValue())), "password change audited");
        assertTrue(rows.stream().noneMatch(a -> (a.getNewValue() + a.getOldValue()).contains("NewPass2026")
                || (a.getNewValue() + a.getOldValue()).contains("$2a$")), "no password or hash in the audit log");
    }
}
