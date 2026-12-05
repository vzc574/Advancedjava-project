package et.epl.controller;

import et.epl.entity.enums.Role;
import et.epl.security.CurrentUser;
import et.epl.service.medical.MedicalService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Stage 16B: what the manager and the director see of the medical data - availability only (available / unavailable,
 * body part, expected return), never a diagnosis, treatment or document. The director also sees the club's MEDICAL costs.
 */
@Controller
public class ClubAvailabilityController {

    private final MedicalService medicalService;
    private final CurrentUser currentUser;

    public ClubAvailabilityController(MedicalService medicalService, CurrentUser currentUser) {
        this.medicalService = medicalService;
        this.currentUser = currentUser;
    }

    @GetMapping({"/manager/availability", "/director/availability"})
    public String availability(Model model) {
        model.addAttribute("rows", medicalService.availability(currentUser.get()));
        boolean director = currentUser.role() == Role.DIRECTOR;
        model.addAttribute("director", director);
        if (director) {
            model.addAttribute("costs", medicalService.medicalCosts(currentUser.get()));
        }
        return "manager/availability";
    }
}
