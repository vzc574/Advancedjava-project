package et.epl;

import et.epl.entity.Club;
import et.epl.entity.ClubProfileRequest;
import et.epl.entity.enums.ProfileRequestStatus;
import et.epl.repository.ClubProfileRequestRepository;
import et.epl.repository.ClubRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.UserRepository;
import et.epl.service.SettingsService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stage 12A: settings in the header, club profile approval, photo uploads, language switch.
 * Every test is rolled back; the settings cache is reloaded after each test so later tests see the stored values.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Stage12aFlowTest {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
    static final byte[] SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes();

    @Autowired MockMvc mvc;
    @Autowired SettingsService settings;
    @Autowired ClubRepository clubRepository;
    @Autowired ClubProfileRequestRepository requestRepository;
    @Autowired PlayerRepository playerRepository;
    @Autowired UserRepository userRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;

    @AfterTransaction
    void restoreSettingsCache() {
        settings.reload();
    }

    private MockHttpSession login(String user) throws Exception {
        return (MockHttpSession) mvc.perform(formLogin("/login").user(user).password("1234")).andReturn()
                .getRequest().getSession(false);
    }

    // ===================================================================== 1. settings

    @Test
    void settingsChangeShowsInTheHeaderFooterAndTitle() throws Exception {
        MockHttpSession admin = login("admin");
        mvc.perform(multipart("/admin/settings").session(admin).with(csrf())
                        .param("appName", "Addis League Desk").param("leagueName", "Ethiopian Premier League")
                        .param("leagueShortName", "EPL").param("footerText", "Footer text of Stage 12A")
                        .param("contactEmail", "office@league.example").param("contactPhone", "+251 11 111 1111")
                        .param("currentSeason", settings.currentSeason())
                        .param("seasonStart", settings.seasonStart().toString())
                        .param("seasonEnd", settings.seasonEnd().toString())
                        .param("statsMinAppearances", "5"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        assertEquals("Addis League Desk", settings.appName());
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Addis League Desk")))
                .andExpect(content().string(containsString("Footer text of Stage 12A")))
                .andExpect(content().string(containsString("| Addis League Desk</title>")))
                .andExpect(content().string(containsString("office@league.example")));

        Integer audits = jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE table_name = 'system_settings' "
                + "AND new_value LIKE '%Addis League Desk%' AND old_value LIKE '%app.name%'", Integer.class);
        assertEquals(1, audits, "the change is audited with old and new value");
    }

    @Test
    void invalidSeasonIsRefused() throws Exception {
        MockHttpSession admin = login("admin");
        mvc.perform(multipart("/admin/settings").session(admin).with(csrf())
                        .param("appName", "X").param("leagueName", "Y").param("currentSeason", "2026/28")
                        .param("seasonStart", "2026-09-01").param("seasonEnd", "2027-06-30"))
                .andExpect(status().is3xxRedirection());
        assertTrue(!"X".equals(settings.appName()), "nothing was saved");
        assertEquals("2026/27", settings.currentSeason());
    }

    @Test
    void onlyTheAdminOpensTheSettings() throws Exception {
        mvc.perform(get("/admin/settings")).andExpect(status().is3xxRedirection());
        for (String user : List.of("director1", "manager1", "player1", "gov")) {
            mvc.perform(get("/admin/settings").session(login(user))).andExpect(status().isForbidden());
            mvc.perform(multipart("/admin/settings").session(login(user)).with(csrf()).param("appName", "Hacked"))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get("/admin/settings").session(login("admin"))).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"appName\"")));
    }

    // ===================================================================== 2. club profile

    @Test
    void onlyOnePendingRequestPerClub() throws Exception {
        MockHttpSession director = login("director1");
        mvc.perform(multipart("/director/club-profile").session(director).with(csrf())
                        .param("primaryColor", "#112233").param("shortDescription", "The oldest club of the league."))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));
        mvc.perform(multipart("/director/club-profile").session(director).with(csrf())
                        .param("secondaryColor", "#445566"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        assertEquals(1, requestRepository.findByStatusFull(ProfileRequestStatus.PENDING).stream()
                .filter(r -> r.getClub().getId() == 1).count());

        // the page shows the pending request and no form
        mvc.perform(get("/director/club-profile").session(director)).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"pendingRequest\"")))
                .andExpect(content().string(not(containsString("id=\"profileForm\""))));
    }

    @Test
    void approveCopiesTheValuesToTheClub() throws Exception {
        MockHttpSession director = login("director1");
        mvc.perform(multipart("/director/club-profile").file(new MockMultipartFile("logo", "new.png", "image/png", PNG))
                        .session(director).with(csrf())
                        .param("primaryColor", "#0a0b0c").param("secondaryColor", "#FFFFFF")
                        .param("shortDescription", "New description from the director"))
                .andExpect(flash().attributeExists("successMessage"));
        ClubProfileRequest r = pendingOf(1);
        assertNotNull(r.getLogoUrl());

        MockHttpSession admin = login("admin");
        mvc.perform(get("/admin/club-profile-requests").session(admin)).andExpect(status().isOk())
                .andExpect(content().string(containsString("request-" + r.getId())))
                .andExpect(content().string(containsString("#0A0B0C")));
        mvc.perform(post("/admin/club-profile-requests/" + r.getId() + "/approve").session(admin).with(csrf()))
                .andExpect(flash().attributeExists("successMessage"));

        em.flush();
        em.clear();
        Club club = clubRepository.findById(1).orElseThrow();
        assertEquals("#0A0B0C", club.getPrimaryColor());
        assertEquals("#FFFFFF", club.getSecondaryColor());
        assertEquals("New description from the director", club.getShortDescription());
        assertEquals(r.getLogoUrl(), club.getLogoUrl());
        assertEquals(ProfileRequestStatus.APPROVED, requestRepository.findById(r.getId()).orElseThrow().getStatus());

        // the public club page uses the colours and the description
        mvc.perform(get("/club/1")).andExpect(status().isOk())
                .andExpect(content().string(containsString("data-club-primary=\"#0A0B0C\"")))   // applied by main.js (CSP: no style attributes)
                .andExpect(content().string(containsString("New description from the director")));
    }

    @Test
    void rejectNeedsANoteAndKeepsTheOldValues() throws Exception {
        Club before = clubRepository.findById(1).orElseThrow();
        String oldPrimary = before.getPrimaryColor();
        String oldDescription = before.getShortDescription();
        mvc.perform(multipart("/director/club-profile").session(login("director1")).with(csrf())
                .param("primaryColor", "#999999")).andExpect(flash().attributeExists("successMessage"));
        ClubProfileRequest r = pendingOf(1);

        MockHttpSession admin = login("admin");
        mvc.perform(post("/admin/club-profile-requests/" + r.getId() + "/reject").session(admin).with(csrf()).param("reason", ""))
                .andExpect(flash().attributeExists("errorMessage"));
        assertEquals(ProfileRequestStatus.PENDING, requestRepository.findById(r.getId()).orElseThrow().getStatus());

        mvc.perform(post("/admin/club-profile-requests/" + r.getId() + "/reject").session(admin).with(csrf())
                        .param("reason", "Colour too close to another club"))
                .andExpect(flash().attributeExists("successMessage"));
        em.flush();
        em.clear();
        ClubProfileRequest decided = requestRepository.findById(r.getId()).orElseThrow();
        assertEquals(ProfileRequestStatus.REJECTED, decided.getStatus());
        assertEquals("Colour too close to another club", decided.getReviewNote());
        Club after = clubRepository.findById(1).orElseThrow();
        assertEquals(oldPrimary, after.getPrimaryColor());
        assertEquals(oldDescription, after.getShortDescription());

        // after the decision the director may send a new request
        mvc.perform(multipart("/director/club-profile").session(login("director1")).with(csrf())
                .param("primaryColor", "#888888")).andExpect(flash().attributeExists("successMessage"));
    }

    @Test
    void directorCannotChangeTheClubName() throws Exception {
        String name = clubRepository.findById(1).orElseThrow().getName();
        MockHttpSession director = login("director1");
        // a "name" parameter is ignored (the form has no name field)
        mvc.perform(multipart("/director/club-profile").session(director).with(csrf())
                .param("name", "Renamed FC").param("primaryColor", "#123456"));
        // the admin club form is closed to directors
        mvc.perform(post("/admin/clubs").session(director).with(csrf()).param("id", "1").param("name", "Renamed FC")
                .param("city", "Addis Ababa")).andExpect(status().isForbidden());
        em.flush();
        em.clear();
        assertEquals(name, clubRepository.findById(1).orElseThrow().getName());
        assertTrue(requestRepository.findByClubFull(1).stream().noneMatch(r -> "Renamed FC".equals(r.getShortDescription())));
    }

    @Test
    void invalidColourIsRefused() throws Exception {
        mvc.perform(multipart("/director/club-profile").session(login("director1")).with(csrf())
                .param("primaryColor", "red; background:url(x)"));
        assertTrue(requestRepository.findByClubFull(1).isEmpty());
    }

    private ClubProfileRequest pendingOf(int clubId) {
        return requestRepository.findByStatusFull(ProfileRequestStatus.PENDING).stream()
                .filter(x -> x.getClub().getId() == clubId).findFirst().orElseThrow();
    }

    // ===================================================================== 3. photos

    @Test
    void directorAndManagerUploadPhotosOfTheirOwnPlayersOnly() throws Exception {
        Integer own = jdbc.queryForObject("SELECT MIN(id) FROM players WHERE club_id = 1 AND status = 'ACTIVE'", Integer.class);
        Integer other = jdbc.queryForObject("SELECT MIN(id) FROM players WHERE club_id = 2", Integer.class);

        mvc.perform(get("/director/squad").session(login("director1"))).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"player-" + own + "\"")));
        mvc.perform(multipart("/manager/squad/" + own + "/photo").file(new MockMultipartFile("photo", "p.png", "image/png", PNG))
                        .session(login("manager1")).with(csrf()))
                .andExpect(flash().attributeExists("successMessage"));
        em.flush();
        em.clear();
        String url = playerRepository.findById(own).orElseThrow().getPhotoUrl();
        assertTrue(url != null && url.matches("/uploads/players/[0-9a-f-]{36}\\.png"), url);

        mvc.perform(multipart("/director/squad/" + other + "/photo").file(new MockMultipartFile("photo", "p.png", "image/png", PNG))
                .session(login("director1")).with(csrf())).andExpect(status().isForbidden());
        // a player cannot use the squad upload at all
        mvc.perform(multipart("/manager/squad/" + own + "/photo").file(new MockMultipartFile("photo", "p.png", "image/png", PNG))
                .session(login("player1")).with(csrf())).andExpect(status().isForbidden());

        // the admin removes it with a reason (audited)
        mvc.perform(post("/admin/photos/player/" + own + "/remove").session(login("admin")).with(csrf())
                .param("reason", "Photo shows another person")).andExpect(flash().attributeExists("successMessage"));
        em.flush();
        em.clear();
        assertNull(playerRepository.findById(own).orElseThrow().getPhotoUrl());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE table_name = 'players' AND record_id = ? "
                + "AND action = 'DELETE' AND new_value LIKE '%another person%'", Integer.class, own));
    }

    @Test
    void profilePictureIsShownInTheHeaderAndSvgIsRefused() throws Exception {
        MockHttpSession gov = login("gov");
        mvc.perform(multipart("/profile/photo").file(new MockMultipartFile("photo", "logo.svg", "image/svg+xml", SVG))
                .session(gov).with(csrf())).andExpect(flash().attributeExists("errorMessage"));
        byte[] exe = {'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0, 4, 0, 0, 0};
        mvc.perform(multipart("/profile/photo").file(new MockMultipartFile("photo", "me.png", "image/png", exe))
                .session(gov).with(csrf())).andExpect(flash().attributeExists("errorMessage"));
        assertNull(userRepository.findByUsername("gov").orElseThrow().getPhotoUrl());

        mvc.perform(multipart("/profile/photo").file(new MockMultipartFile("photo", "me.png", "image/png", PNG))
                .session(gov).with(csrf())).andExpect(flash().attributeExists("successMessage"));
        em.flush();
        em.clear();
        String url = userRepository.findByUsername("gov").orElseThrow().getPhotoUrl();
        assertTrue(url != null && url.startsWith("/uploads/users/"), url);
        mvc.perform(get("/profile").session(gov)).andExpect(status().isOk())
                .andExpect(content().string(containsString("class=\"header-avatar")))
                .andExpect(content().string(containsString(url)));
    }

    @Test
    void tooBigUploadIsRefused() throws Exception {
        byte[] big = new byte[2 * 1024 * 1024 + 10];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        MvcResult r = mvc.perform(multipart("/profile/photo").file(new MockMultipartFile("photo", "big.png", "image/png", big))
                .session(login("director1")).with(csrf())).andReturn();
        assertTrue(r.getResponse().getStatus() == 302 || r.getResponse().getStatus() == 413, "refused, not stored");
        assertNull(userRepository.findByUsername("director1").orElseThrow().getPhotoUrl());
    }

    // ===================================================================== 4. language

    @Test
    void languageSwitchWithLangParameter() throws Exception {
        mvc.perform(get("/").param("lang", "am"))
                .andExpect(status().isOk())
                .andExpect(cookie().value("EPL_LANG", "am"))
                .andExpect(content().string(containsString("<html lang=\"am\"")))
                .andExpect(content().string(containsString("አማ")))
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(content().encoding("UTF-8"));
        mvc.perform(get("/").cookie(new jakarta.servlet.http.Cookie("EPL_LANG", "am")))
                .andExpect(content().string(containsString("<html lang=\"am\"")));
        mvc.perform(get("/").param("lang", "en")).andExpect(cookie().value("EPL_LANG", "en"))
                .andExpect(content().string(containsString("<html lang=\"en\"")));
        mvc.perform(get("/").param("lang", "xx")).andExpect(status().isBadRequest());
    }
}
