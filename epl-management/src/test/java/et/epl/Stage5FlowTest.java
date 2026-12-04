package et.epl;

import et.epl.entity.AuditLog;
import et.epl.entity.Expense;
import et.epl.entity.WagePayment;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ExpenseStatus;
import et.epl.entity.enums.WageStatus;
import et.epl.repository.AuditLogRepository;
import et.epl.repository.ComplaintRepository;
import et.epl.repository.ExpenseRepository;
import et.epl.repository.IncomeRepository;
import et.epl.repository.WagePaymentRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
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

/**
 * The Stage 5 test list against the real database (schema.sql + migration_v2 + migration_v3).
 * Everything is rolled back afterwards (@Transactional), so it can run again and again.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Stage5FlowTest {

    @Autowired MockMvc mvc;
    @Autowired WagePaymentRepository wages;
    @Autowired ExpenseRepository expenses;
    @Autowired IncomeRepository incomes;
    @Autowired ComplaintRepository complaints;
    @Autowired AuditLogRepository audit;
    @Autowired EntityManager em;

    private final YearMonth thisMonth = YearMonth.now(ZoneId.of("Africa/Addis_Ababa"));

    private MockHttpSession login(String user) throws Exception {
        MvcResult r = mvc.perform(formLogin("/login").user(user).password("1234")).andReturn();
        return (MockHttpSession) r.getRequest().getSession(false);
    }

    private long auditCount(AuditAction action, String table) {
        return audit.findAll().stream().filter(a -> a.getAction() == action && table.equals(a.getTableName())).count();
    }

    @Test
    void everyPageRenders() throws Exception {
        MockHttpSession director = login("director1");
        for (String url : List.of("/director/wages", "/director/income", "/director/expenses",
                "/director/expenses?tab=approved", "/director/expenses?tab=rejected", "/director/expenses?tab=paid")) {
            mvc.perform(get(url).session(director)).andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("th:text"))));
        }
        mvc.perform(get("/manager/expense-requests").session(login("manager1"))).andExpect(status().isOk());
        MockHttpSession player = login("player1");
        mvc.perform(get("/player/payments").session(player)).andExpect(status().isOk())
                .andExpect(content().string(containsString("ETB 180,000")));      // Oct 60,000 + Nov 120,000 owed
        mvc.perform(get("/player/complaint").session(player)).andExpect(status().isOk());
        MockHttpSession admin = login("admin");
        mvc.perform(get("/admin/complaints").session(admin)).andExpect(status().isOk());
        mvc.perform(get("/admin/audit-log").session(admin)).andExpect(status().isOk());
    }

    @Test
    void payrollTwiceCreatesRowsOnce() throws Exception {
        MockHttpSession director = login("director1");
        String month = thisMonth.toString();
        mvc.perform(post("/director/wages/generate").param("month", month).session(director).with(csrf()))
                .andExpect(redirectedUrl("/director/wages?month=" + month));
        long after1 = wages.findMonthForClub(1, thisMonth.atDay(1)).size();
        MvcResult second = mvc.perform(post("/director/wages/generate").param("month", month).session(director).with(csrf()))
                .andReturn();
        long after2 = wages.findMonthForClub(1, thisMonth.atDay(1)).size();
        assertTrue(after1 > 0, "rows created");
        assertEquals(after1, after2, "second run created nothing");
        assertTrue(((String) second.getFlashMap().get("successMessage")).contains("0 wage row(s) created"));
    }

    @Test
    void partialFullOverpaymentAndMissingReference() throws Exception {
        MockHttpSession director = login("director1");
        // November 2026, contract 2 (Dawit): 90,000 due, nothing paid
        WagePayment nov = wages.findByContractIdOrderByMonthDesc(2).stream()
                .filter(w -> w.getMonth().equals(LocalDate.of(2026, 11, 1))).findFirst().orElseThrow();
        String url = "/director/wages/" + nov.getId() + "/pay";

        mvc.perform(post(url).session(director).with(csrf()).param("amount", "40000").param("paymentDate", "2026-11-28")
                .param("method", "BANK").param("reference", "CBE-1001")).andExpect(redirectedUrl("/director/wages?month=2026-11"));
        em.flush();
        em.clear();
        assertEquals(WageStatus.PARTIAL, wages.findById(nov.getId()).orElseThrow().getStatus());

        // overpay: 60,000 > 50,000 still owed
        mvc.perform(post(url).session(director).with(csrf()).param("amount", "60000").param("paymentDate", "2026-12-01")
                .param("method", "CASH")).andExpect(redirectedUrl(url))
                .andExpect(flash().attribute("errorMessage", containsString("never be more than the amount due")));
        // BANK without reference
        mvc.perform(post(url).session(director).with(csrf()).param("amount", "50000").param("paymentDate", "2026-12-01")
                .param("method", "BANK").param("reference", "")).andExpect(redirectedUrl(url))
                .andExpect(flash().attribute("errorMessage", containsString("reference is required")));

        mvc.perform(post(url).session(director).with(csrf()).param("amount", "50000").param("paymentDate", "2026-12-01")
                .param("method", "TELEBIRR").param("reference", "TB-777")).andExpect(redirectedUrl("/director/wages?month=2026-11"));
        em.flush();
        em.clear();
        WagePayment paid = wages.findById(nov.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("90000").compareTo(paid.getAmountPaid()));
        assertEquals(WageStatus.LATE, paid.getStatus(), "completed on 1 Dec for November");
        assertTrue(auditCount(AuditAction.UPDATE, "wage_payments") >= 2);
    }

    @Test
    void playerComplaintAndAdminResolution() throws Exception {
        MockHttpSession player = login("player1");
        mvc.perform(post("/player/complaint").session(player).with(csrf()).param("subject", "Unpaid October and November")
                .param("description", "The club has not paid me for two months.").param("amountOwed", "180000"))
                .andExpect(redirectedUrl("/player/complaint")).andExpect(flash().attributeExists("successMessage"));
        mvc.perform(post("/player/complaint").session(player).with(csrf()).param("subject", "Again")
                .param("description", "Second one").param("amountOwed", "1"))
                .andExpect(flash().attribute("errorMessage", containsString("already have an open complaint")));

        Integer id = complaints.findByPlayerIdOrderByCreatedAtDesc(1).get(0).getId();
        MockHttpSession admin = login("admin");
        mvc.perform(get("/admin/complaints/" + id).session(admin)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Wage history of the player")));
        // resolve before review -> refused
        mvc.perform(post("/admin/complaints/" + id + "/resolve").session(admin).with(csrf()).param("reason", "Paid now"))
                .andExpect(flash().attribute("errorMessage", containsString("Start the review first")));
        mvc.perform(post("/admin/complaints/" + id + "/review").session(admin).with(csrf()))
                .andExpect(flash().attributeExists("successMessage"));
        mvc.perform(post("/admin/complaints/" + id + "/resolve").session(admin).with(csrf())
                .param("reason", "Club paid both months on 5 Dec, ref CBE-91002"))
                .andExpect(flash().attributeExists("successMessage"));

        mvc.perform(get("/player/complaint").session(player))
                .andExpect(content().string(containsString("Club paid both months on 5 Dec, ref CBE-91002")));
    }

    @Test
    void managerRequestsDirectorApprovesAndPays() throws Exception {
        MockHttpSession manager = login("manager1");
        MockMultipartFile receipt = new MockMultipartFile("receipt", "bus.pdf", "application/pdf", "%PDF-1.4 test".getBytes());
        mvc.perform(multipart("/manager/expense-requests").file(receipt).session(manager).with(csrf())
                .param("category", "TRANSPORT").param("description", "Bus to Hawassa away match")
                .param("amount", "85000").param("paymentMethod", "BANK"))
                .andExpect(redirectedUrl("/manager/expense-requests"));
        Expense e = expenses.findMyRequests(5).get(0);
        assertEquals(ExpenseStatus.PENDING, e.getStatus());
        // the manager may open his own receipt, a player may not
        mvc.perform(get("/expenses/" + e.getId() + "/receipt").session(manager)).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"));
        mvc.perform(get("/expenses/" + e.getId() + "/receipt").session(login("player1"))).andExpect(status().isForbidden());

        MockHttpSession director = login("director1");
        mvc.perform(post("/director/expenses/" + e.getId() + "/approve").session(director).with(csrf()))
                .andExpect(flash().attribute("successMessage", containsString("approved")));
        mvc.perform(post("/director/expenses/" + e.getId() + "/approve").session(director).with(csrf()))
                .andExpect(flash().attribute("errorMessage", containsString("Only PENDING")));
        mvc.perform(multipart("/director/expenses/" + e.getId() + "/paid").session(director).with(csrf())
                .param("paymentReference", "CBE-55001").param("paidDate", LocalDate.now().toString()))
                .andExpect(redirectedUrl("/director/expenses?tab=paid"));
        em.flush();
        em.clear();
        Expense paid = expenses.findById(e.getId()).orElseThrow();
        assertEquals(ExpenseStatus.PAID, paid.getStatus());
        assertEquals("CBE-55001", paid.getPaymentReference());
        assertEquals(3, paid.getApprovedBy().getId());
    }

    @Test
    void directorCannotApproveOwnRequestAndBudgetWarning() throws Exception {
        MockHttpSession director = login("director1");
        mvc.perform(multipart("/director/expenses").session(director).with(csrf()).param("category", "HOTEL")
                .param("description", "Hotel for 3 away matches").param("amount", "1400000").param("paymentMethod", "BANK"))
                .andExpect(redirectedUrl("/director/expenses?tab=pending"));
        Expense own = expenses.findMyRequests(3).get(0);
        mvc.perform(post("/director/expenses/" + own.getId() + "/approve").session(director).with(csrf()))
                .andExpect(flash().attribute("errorMessage", containsString("cannot approve or reject")));
        mvc.perform(get("/director/expenses").session(director))
                .andExpect(content().string(containsString("Needs approval by another director")))
                .andExpect(content().string(containsString("There is no other director in this club yet.")))
                .andExpect(content().string(containsString("High risk")));
        em.flush();
        em.clear();
        assertEquals(ExpenseStatus.PENDING, expenses.findById(own.getId()).orElseThrow().getStatus());

        // budget warning: the sample PENDING expense #3 (EQUIPMENT 60,000) is fine, a big HOTEL one is not
        MockHttpSession manager = login("manager1");
        mvc.perform(multipart("/manager/expense-requests").session(manager).with(csrf()).param("category", "HOTEL")
                .param("description", "Training camp hotel").param("amount", "1400000").param("paymentMethod", "BANK"));
        Expense big = expenses.findMyRequests(5).get(0);
        mvc.perform(post("/director/expenses/" + big.getId() + "/approve").session(director).with(csrf()))
                .andExpect(flash().attribute("warningMessage", containsString("above the planned budget")));
    }

    @Test
    void incomeAndReversal() throws Exception {
        MockHttpSession director = login("director1");
        BigDecimal before = incomes.sumByClubId(1);
        mvc.perform(post("/director/income").session(director).with(csrf()).param("source", "TICKETS")
                .param("amount", "123456").param("date", LocalDate.now().toString()).param("reference", "TKT-TEST-1"))
                .andExpect(redirectedUrl("/director/income"));
        assertEquals(0, before.add(new BigDecimal("123456")).compareTo(incomes.sumByClubId(1)));
        // future date and missing reference are refused
        mvc.perform(post("/director/income").session(director).with(csrf()).param("source", "TICKETS")
                .param("amount", "1").param("date", LocalDate.now().plusDays(1).toString()).param("reference", ""))
                .andExpect(redirectedUrl("/director/income#addIncome"));

        Integer id = incomes.findByClubIdOrderByDateDesc(1).stream().filter(i -> "TKT-TEST-1".equals(i.getReference()))
                .findFirst().orElseThrow().getId();
        mvc.perform(post("/director/income/" + id + "/reverse").session(director).with(csrf()).param("reason", "Typed the wrong amount"))
                .andExpect(flash().attributeExists("successMessage"));
        assertEquals(0, before.compareTo(incomes.sumByClubId(1)), "totals are back");

        Integer reversalId = incomes.findByClubIdOrderByDateDesc(1).stream()
                .filter(i -> Boolean.TRUE.equals(i.getIsReversal())).max(Comparator.comparing(i -> i.getId())).orElseThrow().getId();
        mvc.perform(post("/director/income/" + reversalId + "/reverse").session(director).with(csrf()).param("reason", "Undo the undo"))
                .andExpect(flash().attribute("errorMessage", "A reversal cannot be reversed again."));
        mvc.perform(post("/director/income/" + id + "/reverse").session(director).with(csrf()).param("reason", "Twice please"))
                .andExpect(flash().attribute("errorMessage", "This income has already been reversed."));
        mvc.perform(get("/director/income").session(director)).andExpect(content().string(containsString("Reversed")));
    }

    @Test
    void auditLogFiltersAndCsv() throws Exception {
        MockHttpSession admin = login("admin");
        login("director1");
        mvc.perform(get("/admin/audit-log").param("action", "LOGIN").session(admin)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Logged in")));
        MvcResult csv = mvc.perform(get("/admin/audit-log/export.csv").param("action", "APPROVE").session(admin))
                .andExpect(status().isOk()).andExpect(header().string("Content-Type", containsString("text/csv"))).andReturn();
        String body = csv.getResponse().getContentAsString();
        assertTrue(body.startsWith("﻿id,time,user_id,user,action"), body);
        assertTrue(body.contains("\"APPROVE\""));
        assertTrue(!body.contains("\"LOGIN\""), "filter applied to the export");
        long logins = audit.findAll().stream().filter(a -> a.getAction() == AuditAction.LOGIN).count();
        assertTrue(logins >= 2);
    }

    @Test
    void otherRolesAndClubsAreBlocked() throws Exception {
        MockHttpSession manager = login("manager1");
        mvc.perform(get("/director/expenses").session(manager)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/audit-log").session(manager)).andExpect(status().isForbidden());
        mvc.perform(get("/player/payments").session(login("director1"))).andExpect(status().isForbidden());

        // a wage row of club 2 (contract 5) opened by the director of club 1 -> 403
        MockHttpSession director = login("director1");
        mvc.perform(post("/director/wages/generate").param("month", "2026-12").session(login("admin")).with(csrf()))
                .andExpect(status().isForbidden());
        wages.insertIfMissing(5, LocalDate.of(2026, 12, 1), new BigDecimal("110000"));
        WagePayment otherClub = wages.findByContractIdOrderByMonthDesc(5).get(0);
        mvc.perform(get("/director/wages/" + otherClub.getId() + "/pay").session(director)).andExpect(status().isForbidden());
        Integer otherIncome = incomes.findByClubIdOrderByDateDesc(1).get(0).getId();
        mvc.perform(get("/director/income/" + otherIncome + "/reverse").session(login("director1"))).andExpect(status().isOk());
    }

    @Test
    void auditRowsHaveNoSecrets() throws Exception {
        for (AuditLog a : audit.findAll()) {
            String all = a.getOldValue() + " " + a.getNewValue();
            assertTrue(!all.contains("$2a$"), "no password hash in audit row " + a.getId());
        }
    }
}
