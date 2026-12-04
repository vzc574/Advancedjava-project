package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.TripCompleteForm;
import et.epl.dto.TripForm;
import et.epl.entity.Trip;
import et.epl.entity.enums.TransportType;
import et.epl.entity.enums.TripStatus;
import et.epl.repository.PublicQueries;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.PerDiemService;
import et.epl.service.TripCalculator;
import et.epl.service.TripService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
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
import java.time.LocalDate;
import java.util.Locale;

/** manager/travel: trip requests with quotes, per diem payments and completion of the trip. */
@Controller
@RequestMapping("/manager/travel")
public class ManagerTravelController {

    private final TripService tripService;
    private final PerDiemService perDiemService;
    private final PublicQueries publicQueries;
    private final CurrentUser currentUser;
    private final et.epl.config.AppProperties app;
    private final Clock clock;

    public ManagerTravelController(TripService tripService, PerDiemService perDiemService, PublicQueries publicQueries,
                                   CurrentUser currentUser, et.epl.config.AppProperties app, Clock clock) {
        this.tripService = tripService;
        this.perDiemService = perDiemService;
        this.publicQueries = publicQueries;
        this.currentUser = currentUser;
        this.app = app;
        this.clock = clock;
    }

    @GetMapping
    public String list(@RequestParam(required = false) String status, @RequestParam(required = false) String season, Model model) {
        TripStatus st = null;
        if (status != null && !status.isBlank()) {
            try {
                st = TripStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // unknown status in the URL: show all
            }
        }
        model.addAttribute("trips", tripService.list(currentUser.clubId(), st, season));
        model.addAttribute("statuses", TripStatus.values());
        model.addAttribute("status", st);
        model.addAttribute("season", season);
        model.addAttribute("seasons", publicQueries.seasons());
        model.addAttribute("overBudgetPercent", app.trip().overBudgetPercent());
        return "manager/travel";
    }

    @GetMapping("/new")
    public String form(@RequestParam(required = false) Integer fixtureId, Model model) {
        if (!model.containsAttribute("tripForm")) {
            TripForm form = new TripForm();
            var fixtures = tripService.upcomingAwayFixtures(currentUser.clubId());
            fixtures.stream().filter(f -> fixtureId == null || f.id().equals(fixtureId)).findFirst().ifPresent(f -> {
                form.setFixtureId(f.id());
                form.setDepartureDate(f.defaultDeparture());
                form.setReturnDate(f.defaultReturn());
            });
            form.setSelectedHotel(0);
            form.setSelectedTransport(0);
            model.addAttribute("tripForm", form);
        }
        return formPage(model);
    }

    /** "Show breakdown" (action=preview) renders the form again with the calculation; "Submit" saves the trip. */
    @PostMapping
    public String submit(@Valid @ModelAttribute("tripForm") TripForm form, BindingResult errors,
                         @RequestParam(defaultValue = "submit") String action, HttpServletRequest request, Model model,
                         RedirectAttributes ra) {
        if ("preview".equals(action)) {
            if (errors.hasErrors()) {
                model.addAttribute("errorMessage", Flash.firstError(errors));
            } else {
                try {
                    TripCalculator.Plan plan = tripService.preview(currentUser.clubId(), form);
                    model.addAttribute("plan", plan);
                } catch (BusinessRuleException e) {
                    model.addAttribute("errorMessage", e.getMessage());
                }
            }
            return formPage(model);
        }
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "tripForm", form, errors);
            return "redirect:/manager/travel/new";
        }
        try {
            Trip trip = tripService.create(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.managerTravel.tripRequestToSentA", trip.getDestination()));
            return "redirect:/manager/travel/" + trip.getId();
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "tripForm", form, e.getMessage());
            return "redirect:/manager/travel/new";
        }
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Integer id, Model model) {
        model.addAttribute("v", tripService.view(id, currentUser.clubId()));
        model.addAttribute("today", LocalDate.now(clock));
        model.addAttribute("overBudgetPercent", app.trip().overBudgetPercent());
        if (!model.containsAttribute("completeForm")) {
            model.addAttribute("completeForm", new TripCompleteForm());
        }
        return "manager/trip-detail";
    }

    @PostMapping("/{id}/per-diems/{perDiemId}/pay")
    public String payPerDiem(@PathVariable Integer id, @PathVariable Integer perDiemId,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paidDate,
                             HttpServletRequest request, RedirectAttributes ra) {
        try {
            perDiemService.markPaid(perDiemId, currentUser.clubId(), currentUser.id(), paidDate, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.managerTravel.perDiemMarkedAsPaid"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/manager/travel/" + id + "#perDiems";
    }

    @PostMapping("/{id}/complete")
    public String complete(@PathVariable Integer id, @Valid @ModelAttribute("completeForm") TripCompleteForm form,
                           BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.managerTravel.completeTrip", Flash.firstError(errors)));
            return "redirect:/manager/travel/" + id + "#complete";
        }
        try {
            TripService.Completion c = tripService.complete(id, currentUser.get(), form, request.getRemoteAddr());
            if (c.overBudget()) {
                Flash.warning(ra, Msg.t("flash.managerTravel.tripCompletedOverBudgetInstead", et.epl.service.Money.format(c.actual()), et.epl.service.Money.format(c.planned()), et.epl.service.Money.format(c.extra())));
                ra.addFlashAttribute("extraAmount", c.extra());
            } else {
                Flash.success(ra, Msg.t("flash.managerTravel.tripCompletedWithinBudget", et.epl.service.Money.format(c.actual())));
            }
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/manager/travel/" + id;
    }

    private String formPage(Model model) {
        Integer clubId = currentUser.clubId();
        model.addAttribute("fixtures", tripService.upcomingAwayFixtures(clubId));
        model.addAttribute("playerOptions", tripService.playerOptions(clubId));
        model.addAttribute("staffOptions", tripService.staffOptions(clubId));
        model.addAttribute("transportTypes", TransportType.values());
        model.addAttribute("playerRate", app.perDiem().player());
        model.addAttribute("staffRate", app.perDiem().staff());
        return "manager/trip-form";
    }
}
