package et.epl;

import et.epl.entity.News;
import et.epl.entity.Player;
import et.epl.entity.User;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.NewsStatus;
import et.epl.repository.AuditLogRepository;
import et.epl.repository.NewsRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Public pages without login, admin news access rules, CSV privacy, XSS-safe news. Needs migration_v4.sql. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PublicPagesTest {

    @Autowired MockMvc mvc;
    @Autowired NewsRepository newsRepository;
    @Autowired PlayerRepository playerRepository;
    @Autowired UserRepository userRepository;
    @Autowired AuditLogRepository auditLogRepository;

    private MockHttpSession login(String user) throws Exception {
        return (MockHttpSession) mvc.perform(formLogin("/login").user(user).password("1234")).andReturn()
                .getRequest().getSession(false);
    }

    private Integer publishedNewsId() {
        return newsRepository.findAll().stream().filter(n -> n.getStatus() == NewsStatus.PUBLISHED).findFirst()
                .orElseThrow().getId();
    }

    @Test
    void publicPagesWorkWithoutLogin() throws Exception {
        for (String url : new String[]{"/", "/fixtures", "/standings", "/transparency", "/clubs", "/club/1",
                "/news/" + publishedNewsId(), "/fixtures?season=2026/27&week=2&club=1", "/standings?season=2026/27"}) {
            String html = mvc.perform(get(url)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("<meta name=\"description\"")))
                    .andExpect(content().string(containsString(">Login</a>")))        // header shows Login for visitors
                    .andReturn().getResponse().getContentAsString();
            assertTrue(html.split("PAGE CONTENT START", -1).length == 2, "page content shown exactly once: " + url);
        }
        mvc.perform(get("/")).andExpect(content().string(containsString("Saint George")))      // league table
                .andExpect(content().string(containsString("Abel Tesfaye")))                    // top scorer
                .andExpect(content().string(containsString("ETB 77,000,000")));                 // government funding
        mvc.perform(get("/transparency.csv")).andExpect(status().isOk());
    }

    @Test
    void invalidParametersShowTheCurrentSeasonInsteadOfAnError() throws Exception {
        mvc.perform(get("/fixtures?season=abc&week=x&club=999")).andExpect(status().isOk())
                .andExpect(content().string(containsString("was not valid")))
                .andExpect(content().string(containsString("Match week 1")))
                .andExpect(content().string(containsString("Match week 4")));
        mvc.perform(get("/standings?season=<script>")).andExpect(status().isOk());
        mvc.perform(get("/club/9999")).andExpect(status().isNotFound());
    }

    @Test
    void headerShowsTheUserWhenLoggedIn() throws Exception {
        mvc.perform(get("/").session(login("player1"))).andExpect(content().string(containsString("Abel Tesfaye")))
                .andExpect(content().string(not(containsString(">Login</a>"))));
    }

    @Test
    void adminNewsIsForAdminsOnly() throws Exception {
        mvc.perform(get("/admin/news")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/admin/news").session(login("player1"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/news").session(login("admin"))).andExpect(status().isOk());
    }

    @Test
    void draftNewsIsNotPublic() throws Exception {
        News draft = new News();
        draft.setTitle("Secret draft");
        draft.setSummary("Not yet");
        draft.setStatus(NewsStatus.DRAFT);
        draft.setAuthor(userRepository.findByUsername("admin").orElseThrow());
        newsRepository.saveAndFlush(draft);
        mvc.perform(get("/news/" + draft.getId())).andExpect(status().isNotFound());
        mvc.perform(get("/")).andExpect(content().string(not(containsString("Secret draft"))));
    }

    @Test
    void newsLifecycleIsAuditedAndHtmlIsEscaped() throws Exception {
        MockHttpSession admin = login("admin");
        long before = auditLogRepository.findAll().stream().filter(a -> "news".equals(a.getTableName())).count();
        mvc.perform(multipart("/admin/news").session(admin).with(csrf()).param("title", "Cup draw tonight")
                .param("summary", "The draw is live at 20:00.")
                .param("body", "Line one\n<script>alert('x')</script>")).andExpect(redirectedUrl("/admin/news"));
        News n = newsRepository.findAll().stream().filter(x -> x.getTitle().equals("Cup draw tonight")).findFirst().orElseThrow();
        mvc.perform(get("/news/" + n.getId())).andExpect(status().isNotFound());           // still a draft

        mvc.perform(post("/admin/news/" + n.getId() + "/publish").session(admin).with(csrf())).andExpect(redirectedUrl("/admin/news"));
        mvc.perform(get("/news/" + n.getId())).andExpect(status().isOk())
                .andExpect(content().string(containsString("&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt;")))
                .andExpect(content().string(not(containsString("<script>alert('x')"))));
        mvc.perform(get("/")).andExpect(content().string(containsString("Cup draw tonight")));

        mvc.perform(post("/admin/news/" + n.getId() + "/unpublish").session(admin).with(csrf()));
        mvc.perform(post("/admin/news/" + n.getId() + "/delete").session(admin).with(csrf())).andExpect(redirectedUrl("/admin/news"));
        assertFalse(newsRepository.existsById(n.getId()));
        long after = auditLogRepository.findAll().stream().filter(a -> "news".equals(a.getTableName())).count();
        assertTrue(after - before >= 4, "create, publish, unpublish, delete are audited");
        assertTrue(auditLogRepository.findAll().stream().anyMatch(a -> a.getAction() == AuditAction.DELETE
                && "news".equals(a.getTableName())));
    }

    @Test
    void transparencyCsvContainsNoPersonalData() throws Exception {
        String csv = mvc.perform(get("/transparency.csv")).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
        assertTrue(csv.contains("Saint George"), "club totals are there");
        for (Player p : playerRepository.findAll()) {
            assertFalse(csv.contains(p.getFirstName() + " " + p.getLastName()), "player name in CSV: " + p.getLastName());
            assertFalse(csv.contains(p.getNationalId()), "national id in CSV");
        }
        for (User u : userRepository.findAll()) {
            assertFalse(csv.contains(u.getFullName()), "user name in CSV: " + u.getFullName());
        }
        String page = mvc.perform(get("/transparency")).andReturn().getResponse().getContentAsString();
        assertFalse(page.contains("Abel Tesfaye"), "no player names on the transparency page");
    }
}
