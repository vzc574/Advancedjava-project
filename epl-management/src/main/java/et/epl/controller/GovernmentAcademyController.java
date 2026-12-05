package et.epl.controller;

import et.epl.security.CurrentUser;
import et.epl.service.academy.AcademyService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Stage 17A, government/academy: academy counts per club - no names, no fraud details. */
@Controller
public class GovernmentAcademyController {

    private final AcademyService academyService;
    private final CurrentUser currentUser;

    public GovernmentAcademyController(AcademyService academyService, CurrentUser currentUser) {
        this.academyService = academyService;
        this.currentUser = currentUser;
    }

    @GetMapping("/government/academy")
    public String page(Model model) {
        model.addAttribute("g", academyService.governmentCounts(currentUser.get()));
        return "government/academy";
    }
}
