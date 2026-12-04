package et.epl.controller;

import et.epl.service.Msg;

import et.epl.service.SettingsService;
import et.epl.dto.FixtureForm;
import et.epl.dto.FixtureGenerateForm;
import et.epl.dto.ReasonForm;
import et.epl.dto.RescheduleForm;
import et.epl.entity.Club;
import et.epl.entity.Fixture;
import et.epl.entity.enums.FixtureStatus;
import et.epl.repository.ClubRepository;
import et.epl.repository.StadiumRepository;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.FixtureGeneratorService;
import et.epl.service.FixtureService;
import et.epl.service.ViewDates;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * admin/fixtures: the list (filters), stadium conflicts, generate a season (GET preview, then POST save),
 * one fixture by hand, reschedule and postpone. "Enter result" opens admin/match-sheet/{id}.
 */
@Controller
@RequestMapping("/admin/fixtures")
public class AdminFixtureController {

    private final FixtureService fixtureService;
    private final FixtureGeneratorService generatorService;
    private final ClubRepository clubRepository;
    private final StadiumRepository stadiumRepository;
    private final CurrentUser currentUser;
    private final SettingsService settings;
    private final Clock clock;

    public AdminFixtureController(FixtureService fixtureService, FixtureGeneratorService generatorService,
                                  ClubRepository clubRepository, StadiumRepository stadiumRepository,
                                  CurrentUser currentUser, SettingsService settings, Clock clock) {
        this.stadiumRepository = stadiumRepository;
        this.fixtureService = fixtureService;
        this.generatorService = generatorService;
        this.clubRepository = clubRepository;
        this.currentUser = currentUser;
        this.settings = settings;
        this.clock = clock;
    }

    @GetMapping
    public String page(@RequestParam(required = false) String season, @RequestParam(required = false) Integer week,
                       @RequestParam(required = false) Integer club, @RequestParam(required = false) FixtureStatus status,
                       Model model) {
        fill(model, season, week, club, status);
        if (!model.containsAttribute("generateForm")) {
            model.addAttribute("generateForm", defaultGenerateForm());
        }
        return "admin/fixtures-manage";
    }

    /** The preview: a GET, nothing is saved. */
    @GetMapping("/preview")
    public String preview(@Valid @ModelAttribute("generateForm") FixtureGenerateForm form, BindingResult errors, Model model) {
        fill(model, form.getSeason(), null, null, null);
        if (!errors.hasErrors()) {
            try {
                model.addAttribute("preview", generatorService.preview(form));
            } catch (BusinessRuleException e) {
                model.addAttribute("errorMessage", e.getMessage());
            }
        }
        return "admin/fixtures-manage";
    }

    @PostMapping("/generate")
    public String generate(@Valid @ModelAttribute("generateForm") FixtureGenerateForm form, BindingResult errors,
                           HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "generateForm", form, errors);
            return "redirect:/admin/fixtures#generate";
        }
        try {
            int n = generatorService.save(form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminFixture.fixturesOfSeasonSavedWith", n, form.getSeason()));
            return "redirect:/admin/fixtures?season=" + form.getSeason();
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "generateForm", form, e.getMessage());
            return "redirect:/admin/fixtures#generate";
        }
    }

    @PostMapping
    public String create(@Valid @ModelAttribute("fixtureForm") FixtureForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "fixtureForm", form, errors);
            return "redirect:/admin/fixtures#newFixture";
        }
        try {
            Fixture f = fixtureService.create(form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminFixture.fixtureOnCreated", f.getHomeClub().getName(), f.getAwayClub().getName(), ViewDates.dateTime(f.getMatchDate())));
            warnConflicts(f, ra);
            return "redirect:/admin/fixtures?season=" + f.getSeason() + "&week=" + f.getWeek();
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "fixtureForm", form, e.getMessage());
            return "redirect:/admin/fixtures#newFixture";
        }
    }

    @PostMapping("/{id}/reschedule")
    public String reschedule(@PathVariable Integer id, @Valid @ModelAttribute RescheduleForm form, BindingResult errors,
                             HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.adminFixture.reschedule", Flash.firstError(errors)));
            return "redirect:/admin/fixtures";
        }
        try {
            Fixture f = fixtureService.reschedule(id, form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminFixture.fixtureMovedTo", id, ViewDates.dateTime(f.getMatchDate())));
            warnConflicts(f, ra);
            return "redirect:/admin/fixtures?season=" + f.getSeason() + "&week=" + f.getWeek();
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
            return "redirect:/admin/fixtures";
        }
    }

    @PostMapping("/{id}/postpone")
    public String postpone(@PathVariable Integer id, @Valid @ModelAttribute ReasonForm form, BindingResult errors,
                           HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.adminFixture.postpone", Flash.firstError(errors)));
            return "redirect:/admin/fixtures";
        }
        try {
            fixtureService.postpone(id, form.getReason(), currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminFixture.fixturePostponed", id));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/fixtures";
    }

    private void warnConflicts(Fixture f, RedirectAttributes ra) {
        List<Fixture> same = fixtureService.sameStadiumSameDay(f);
        if (!same.isEmpty()) {
            Fixture o = same.get(0);
            Flash.warning(ra, Msg.t("flash.adminFixture.stadiumConflictAlsoHostsOn", f.getStadium().getName(), o.getHomeClub().getName(), o.getAwayClub().getName(), ViewDates.date(o.getMatchDate().toLocalDate())));
        }
    }

    private void fill(Model model, String season, Integer week, Integer club, FixtureStatus status) {
        String s = season == null || season.isBlank() ? null : season.trim();
        List<Fixture> fixtures = fixtureService.search(new FixtureService.Filter(s, week, club, status));
        model.addAttribute("fixtures", fixtures);
        model.addAttribute("conflicts", FixtureService.conflicts(fixtures));
        List<Club> clubs = clubRepository.findAllWithStadium();
        model.addAttribute("clubs", clubs);
        model.addAttribute("stadiums", stadiumRepository.findAllByOrderByNameAsc());
        model.addAttribute("seasons", fixtureService.seasons());
        model.addAttribute("statuses", FixtureStatus.values());
        model.addAttribute("fSeason", s);
        model.addAttribute("fWeek", week);
        model.addAttribute("fClub", club);
        model.addAttribute("fStatus", status);
        model.addAttribute("now", LocalDateTime.now(clock));
        if (!model.containsAttribute("fixtureForm")) {
            FixtureForm f = new FixtureForm();
            f.setSeason(s != null ? s : settings.currentSeason());
            model.addAttribute("fixtureForm", f);
        }
    }

    private FixtureGenerateForm defaultGenerateForm() {
        FixtureGenerateForm f = new FixtureGenerateForm();
        String next = AppPropertiesNext.nextSeason(settings.currentSeason());
        f.setSeason(next);
        f.setFirstMatchDate(settings.startOf(next).plusDays(13));
        f.setClubIds(clubRepository.findAllByOrderByNameAsc().stream().map(Club::getId).toList());
        return f;
    }

    /** "2026/27" -> "2027/28". */
    static final class AppPropertiesNext {
        private AppPropertiesNext() {
        }

        static String nextSeason(String season) {
            int y = Integer.parseInt(season.substring(0, 4)) + 1;
            return y + "/" + String.format("%02d", (y + 1) % 100);
        }
    }
}
