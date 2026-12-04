package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.MealWeekForm;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.MealPlanService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.LocalDate;

/** manager/nutrition: the weekly meal plan, its cost and the food budget request. */
@Controller
@RequestMapping("/manager/nutrition")
public class ManagerNutritionController {

    private final MealPlanService mealPlanService;
    private final CurrentUser currentUser;
    private final Clock clock;

    public ManagerNutritionController(MealPlanService mealPlanService, CurrentUser currentUser, Clock clock) {
        this.mealPlanService = mealPlanService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @GetMapping
    public String page(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate week,
                       Model model) {
        MealPlanService.WeekPlan plan = mealPlanService.week(currentUser.clubId(), week == null ? LocalDate.now(clock) : week);
        model.addAttribute("w", plan);
        model.addAttribute("previousWeek", plan.weekStart().minusWeeks(1));
        model.addAttribute("nextWeek", plan.weekStart().plusWeeks(1));
        return "manager/nutrition";
    }

    @PostMapping
    public String save(@ModelAttribute MealWeekForm form, HttpServletRequest request, RedirectAttributes ra) {
        try {
            mealPlanService.save(currentUser.clubId(), currentUser.id(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.managerNutrition.mealPlanSaved"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/manager/nutrition?week=" + MealPlanService.mondayOf(form.getWeekStart());
    }

    @PostMapping("/copy")
    public String copy(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate week,
                       HttpServletRequest request, RedirectAttributes ra) {
        try {
            int days = mealPlanService.copyLastWeek(currentUser.clubId(), currentUser.id(), week, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.managerNutrition.lastWeekSPlanCopied", days));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/manager/nutrition?week=" + MealPlanService.mondayOf(week);
    }

    @PostMapping("/request")
    public String request(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate week,
                          @RequestParam(required = false) String notes, HttpServletRequest request, RedirectAttributes ra) {
        try {
            var e = mealPlanService.requestFoodBudget(currentUser.get(), week, notes, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.managerNutrition.foodBudgetOfRequestedExpense", et.epl.service.Money.format(e.getAmount()), e.getId()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/manager/nutrition?week=" + MealPlanService.mondayOf(week);
    }
}
