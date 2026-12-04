package et.epl;

import et.epl.entity.CommercialPayment;
import et.epl.entity.Income;
import et.epl.entity.SponsorshipContract;
import et.epl.entity.User;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.IncomeSource;
import et.epl.repository.AdSpaceRepository;
import et.epl.repository.AuditLogRepository;
import et.epl.repository.CommercialPaymentRepository;
import et.epl.repository.IncomeRepository;
import et.epl.repository.SponsorshipContractRepository;
import et.epl.repository.TvDistributionRepository;
import et.epl.repository.UserRepository;
import et.epl.service.UserManagementService.TemporaryPassword;
import jakarta.persistence.EntityManager;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Stage 8 against the real database (schema.sql + migrations v2-v5). Rolled back after each test. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Stage8FlowTest {

    @Autowired MockMvc mvc;
    @Autowired SponsorshipContractRepository contracts;
    @Autowired CommercialPaymentRepository payments;
    @Autowired IncomeRepository incomes;
    @Autowired AdSpaceRepository adSpaces;
    @Autowired TvDistributionRepository distributions;
    @Autowired UserRepository users;
    @Autowired AuditLogRepository audit;
    @Autowired EntityManager em;

    private final String today = LocalDate.now().toString();

    private MockHttpSession login(String user, String password) throws Exception {
        MvcResult r = mvc.perform(formLogin("/login").user(user).password(password)).andReturn();
        return (MockHttpSession) r.getRequest().getSession(false);
    }

    private MockHttpSession login(String user) throws Exception {
        return login(user, "1234");
    }

    private void flushClear() {
        em.flush();
        em.clear();
    }

    @Test
    void everyPageRenders() throws Exception {
        MockHttpSession director = login("director1");
        for (String url : List.of("/director/commercial", "/director/commercial?tab=advertising", "/director/commercial?tab=tv",
                "/director/commercial?tab=kit", "/director/budget", "/director/budget?season=2025/26", "/director/reports",
                "/director/staff-users")) {
            mvc.perform(get(url).session(director)).andExpect(status().isOk());
        }
        MockHttpSession admin = login("admin");
        for (String url : List.of("/admin/tv-rights", "/admin/users", "/admin/users?role=DIRECTOR&active=true")) {
            mvc.perform(get(url).session(admin)).andExpect(status().isOk());
        }
        mvc.perform(get("/director/commercial").session(login("player1"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/tv-rights").session(director)).andExpect(status().isForbidden());
    }

    @Test
    void contractScheduleReceiveOnceAndEndEarly() throws Exception {
        MockHttpSession director = login("director1");
        mvc.perform(multipart("/director/commercial/contracts").session(director).with(csrf()).param("tab", "sponsorship")
                        .param("sponsorName", "Habesha Test Brewery").param("type", "STADIUM").param("value", "8000000")
                        .param("startDate", "2026-07-01").param("endDate", "2028-06-30").param("paymentSchedule", "QUARTERLY"))
                .andExpect(redirectedUrl("/director/commercial?tab=sponsorship"));
        SponsorshipContract c = contracts.findByClubId(1).stream().filter(x -> x.getSponsorName().equals("Habesha Test Brewery"))
                .findFirst().orElseThrow();
        List<CommercialPayment> ps = payments.findByContractIdOrderByDueDateAsc(c.getId());
        assertEquals(8, ps.size());
        assertEquals(0, new BigDecimal("8000000").compareTo(ps.stream().map(CommercialPayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)));

        Integer first = ps.get(0).getId();
        long incomesBefore = incomes.count();
        mvc.perform(post("/director/commercial/payments/" + first + "/receive").session(director).with(csrf())
                        .param("receivedDate", today).param("reference", "CBE-STAD-1").param("tab", "sponsorship"))
                .andExpect(flash().attributeExists("successMessage"));
        flushClear();
        CommercialPayment received = payments.findById(first).orElseThrow();
        assertNotNull(received.getIncome(), "income linked");
        assertEquals(incomesBefore + 1, incomes.count(), "exactly one income");
        Income income = incomes.findById(received.getIncome().getId()).orElseThrow();
        assertEquals(IncomeSource.SPONSOR, income.getSource());
        assertEquals(0, new BigDecimal("1000000").compareTo(income.getAmount()));

        mvc.perform(post("/director/commercial/payments/" + first + "/receive").session(director).with(csrf())
                        .param("receivedDate", today).param("reference", "CBE-STAD-1b"))
                .andExpect(flash().attribute("errorMessage", containsString("already received")));
        assertEquals(incomesBefore + 1, incomes.count(), "still one income");

        mvc.perform(post("/director/commercial/contracts/" + c.getId() + "/end").session(director).with(csrf())
                        .param("reason", "Sponsor went out of business"))
                .andExpect(flash().attributeExists("successMessage"));
        flushClear();
        long cancelled = payments.findByContractIdOrderByDueDateAsc(c.getId()).stream()
                .filter(p -> Boolean.TRUE.equals(p.getIsCancelled())).count();
        assertTrue(cancelled >= 6, "future payments cancelled: " + cancelled);
        mvc.perform(get("/director/commercial").session(director))
                .andExpect(content().string(containsString("Sponsor went out of business")));
    }

    @Test
    void adSpaceSellAndPayOnce() throws Exception {
        MockHttpSession director = login("director1");
        mvc.perform(post("/director/commercial/ad-spaces").session(director).with(csrf())
                .param("location", "STADIUM_BOARD").param("price", "120000"));
        Integer id = adSpaces.findByClubIdOrderByLocationAscIdAsc(1).get(0).getId();
        mvc.perform(post("/director/commercial/ad-spaces/" + id + "/sell").session(director).with(csrf())
                        .param("buyer", "Example Telecom").param("soldPrice", "110000")
                        .param("soldFrom", "2026-12-01").param("soldUntil", "2027-05-31"))
                .andExpect(flash().attributeExists("successMessage"));
        mvc.perform(post("/director/commercial/ad-spaces/" + id + "/sell").session(director).with(csrf())
                        .param("buyer", "Someone Else").param("soldPrice", "1").param("soldFrom", "2026-12-01")
                        .param("soldUntil", "2027-01-31"))
                .andExpect(flash().attribute("errorMessage", containsString("sold until")));
        long before = incomes.count();
        mvc.perform(post("/director/commercial/ad-spaces/" + id + "/payment").session(director).with(csrf())
                        .param("receivedDate", today).param("reference", "TB-AD-1"))
                .andExpect(flash().attributeExists("successMessage"));
        mvc.perform(post("/director/commercial/ad-spaces/" + id + "/payment").session(director).with(csrf())
                        .param("receivedDate", today).param("reference", "TB-AD-2"))
                .andExpect(flash().attribute("errorMessage", containsString("already recorded")));
        assertEquals(before + 1, incomes.count());
    }

    @Test
    void tvDistributionAddsUpAndHappensOnce() throws Exception {
        MockHttpSession admin = login("admin");
        mvc.perform(multipart("/admin/tv-rights/contracts").session(admin).with(csrf()).param("sponsorName", "Test Broadcaster")
                .param("value", "15000000.01").param("startDate", "2026-07-01").param("endDate", "2027-06-30")
                .param("paymentSchedule", "ONCE")).andExpect(redirectedUrl("/admin/tv-rights"));
        SponsorshipContract tv = contracts.findByClubIsNull().stream().filter(x -> x.getSponsorName().equals("Test Broadcaster"))
                .findFirst().orElseThrow();
        Integer paymentId = payments.findByContractIdOrderByDueDateAsc(tv.getId()).get(0).getId();

        // not received yet -> cannot distribute
        mvc.perform(post("/admin/tv-rights/payments/" + paymentId + "/distribute").session(admin).with(csrf()))
                .andExpect(flash().attribute("errorMessage", containsString("received first")));
        long incomesBefore = incomes.count();
        mvc.perform(post("/admin/tv-rights/payments/" + paymentId + "/receive").session(admin).with(csrf())
                .param("receivedDate", today).param("reference", "TV-BANK-1"));
        assertEquals(incomesBefore, incomes.count(), "league TV money is not club income until distributed");
        mvc.perform(get("/admin/tv-rights/payments/" + paymentId + "/distribute").session(admin))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Preview")));
        mvc.perform(post("/admin/tv-rights/payments/" + paymentId + "/distribute").session(admin).with(csrf()))
                .andExpect(flash().attribute("successMessage", containsString("5 clubs")));
        flushClear();
        BigDecimal shared = distributions.findByPaymentIdOrderByLeaguePositionAsc(paymentId).stream()
                .map(d -> d.getAmount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, new BigDecimal("15000000.01").compareTo(shared), "shares add up exactly");
        assertEquals(incomesBefore + 5, incomes.count(), "one TV income per club");

        mvc.perform(post("/admin/tv-rights/payments/" + paymentId + "/distribute").session(admin).with(csrf()))
                .andExpect(flash().attribute("errorMessage", containsString("already been distributed")));
        mvc.perform(get("/director/commercial?tab=tv").session(login("director1")))
                .andExpect(content().string(containsString("Test Broadcaster")));
    }

    @Test
    void budgetChangeIsAuditedWithOldAndNewValue() throws Exception {
        MockHttpSession director = login("director1");
        mvc.perform(post("/director/budget").session(director).with(csrf()).param("season", "2026/27")
                .param("category", "HOTEL").param("plannedAmount", "1750000"))
                .andExpect(redirectedUrl("/director/budget?season=2026/27"));
        assertTrue(audit.findAll().stream().anyMatch(a -> "budgets".equals(a.getTableName()) && a.getAction() == AuditAction.UPDATE
                && a.getOldValue().contains("1500000") && a.getNewValue().contains("1750000")));
        mvc.perform(get("/director/budget").session(director)).andExpect(content().string(containsString("ETB 1,750,000")));
    }

    @Test
    void everyReportDownloadsAsPdfAndExcelAndIsAudited() throws Exception {
        MockHttpSession director = login("director1");
        long exportsBefore = audit.findAll().stream().filter(a -> a.getAction() == AuditAction.EXPORT).count();
        for (String type : List.of("INCOME", "EXPENSES", "WAGES", "COMMERCIAL", "BUDGET")) {
            MvcResult pdf = mvc.perform(post("/director/reports").session(director).with(csrf()).param("type", type)
                            .param("period", "SEASON").param("season", "2026/27").param("format", "PDF"))
                    .andExpect(status().isOk()).andExpect(header().string("Content-Type", "application/pdf"))
                    .andExpect(header().string("Content-Disposition",
                            containsString(type.toLowerCase() + "_SaintGeorge_2026-27.pdf"))).andReturn();
            assertTrue(new String(pdf.getResponse().getContentAsByteArray(), 0, 5).startsWith("%PDF-"));
            MvcResult xlsx = mvc.perform(post("/director/reports").session(director).with(csrf()).param("type", type)
                            .param("period", "RANGE").param("from", "2026-08-01").param("to", "2026-12-31").param("format", "EXCEL"))
                    .andExpect(status().isOk()).andReturn();
            try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx.getResponse().getContentAsByteArray()))) {
                assertEquals(1, wb.getNumberOfSheets());
            }
        }
        long exportsAfter = audit.findAll().stream().filter(a -> a.getAction() == AuditAction.EXPORT).count();
        assertEquals(exportsBefore + 10, exportsAfter, "one EXPORT entry per download");
        // invalid range -> back to the form with a message
        mvc.perform(post("/director/reports").session(director).with(csrf()).param("type", "INCOME").param("period", "RANGE")
                .param("from", "2026-12-31").param("to", "2026-01-01").param("format", "PDF"))
                .andExpect(redirectedUrl("/director/reports"))
                .andExpect(flash().attribute("errorMessage", containsString("on or after")));
    }

    @Test
    void staffUsersTemporaryPasswordAndForcedChange() throws Exception {
        MockHttpSession director = login("director1");
        // a director may not create a director
        mvc.perform(post("/director/staff-users").session(director).with(csrf()).param("fullName", "Fake Director")
                        .param("username", "fakedirector").param("role", "DIRECTOR"))
                .andExpect(flash().attribute("errorMessage", containsString("only create PLAYER and MANAGER")));
        MvcResult created = mvc.perform(post("/director/staff-users").session(director).with(csrf())
                        .param("fullName", "Kit Manager").param("username", "kitmanager").param("role", "MANAGER"))
                .andExpect(redirectedUrl("/director/staff-users")).andReturn();
        TemporaryPassword temp = (TemporaryPassword) created.getFlashMap().get("tempPassword");
        assertEquals(12, temp.password().length());
        User u = users.findByUsername("kitmanager").orElseThrow();
        assertTrue(u.getMustChangePassword());
        assertTrue(audit.findAll().stream().noneMatch(a -> (a.getNewValue() + a.getOldValue()).contains(temp.password())),
                "the password is never in the audit log");

        // first login with the temporary password -> profile, nothing else
        MockHttpSession kit = (MockHttpSession) mvc.perform(formLogin("/login").user("kitmanager").password(temp.password()))
                .andExpect(redirectedUrl("/profile")).andReturn().getRequest().getSession(false);
        mvc.perform(get("/manager/dashboard").session(kit)).andExpect(redirectedUrl("/profile"));
        mvc.perform(get("/profile").session(kit)).andExpect(content().string(containsString("Please change your temporary password")));
        mvc.perform(post("/profile/password").session(kit).with(csrf()).param("currentPassword", temp.password())
                .param("newPassword", "KitManager2026").param("confirmPassword", "KitManager2026")).andExpect(redirectedUrl("/profile"));
        mvc.perform(get("/manager/dashboard").session(kit)).andExpect(status().isOk());
        flushClear();
        assertTrue(!users.findByUsername("kitmanager").orElseThrow().getMustChangePassword());
        assertNotNull(users.findByUsername("kitmanager").orElseThrow().getLastLoginAt());

        // deactivating ends the session; the director cannot deactivate himself
        mvc.perform(post("/director/staff-users/" + u.getId() + "/deactivate").session(director).with(csrf()))
                .andExpect(flash().attributeExists("successMessage"));
        mvc.perform(get("/manager/dashboard").session(kit)).andExpect(redirectedUrl("/login?expired"));
        mvc.perform(post("/director/staff-users/3/deactivate").session(director).with(csrf()))
                .andExpect(flash().attribute("errorMessage", containsString("your own account")));

        // reset password -> PASSWORD_RESET in the audit log
        mvc.perform(post("/director/staff-users/" + u.getId() + "/reset-password").session(director).with(csrf()))
                .andExpect(flash().attributeExists("tempPassword"));
        assertTrue(audit.findAll().stream().anyMatch(a -> a.getAction() == AuditAction.PASSWORD_RESET));
    }

    @Test
    void adminCanCreateADirector() throws Exception {
        MockHttpSession admin = login("admin");
        mvc.perform(post("/admin/users").session(admin).with(csrf()).param("fullName", "Second Director")
                .param("username", "director2b").param("role", "DIRECTOR").param("clubId", "1"))
                .andExpect(redirectedUrl("/admin/users")).andExpect(flash().attributeExists("tempPassword"));
        assertEquals("DIRECTOR", users.findByUsername("director2b").orElseThrow().getRole().name());
        // the newest audit row for it has no password
        var row = audit.findAll().stream().filter(a -> "users".equals(a.getTableName()) && a.getAction() == AuditAction.CREATE)
                .max(Comparator.comparing(a -> a.getId())).orElseThrow();
        assertTrue(row.getNewValue().contains("director2b") && !row.getNewValue().contains("$2a$"));
    }
}
