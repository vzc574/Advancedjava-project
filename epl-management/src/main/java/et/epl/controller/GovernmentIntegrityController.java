package et.epl.controller;

import et.epl.entity.enums.IntegrityCategory;
import et.epl.entity.enums.IntegrityStatus;
import et.epl.service.integrity.IntegrityService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Stage 16A, government/integrity: integrity reports as COUNTS by category and status only (no report is shown). */
@Controller
public class GovernmentIntegrityController {

    private final IntegrityService integrityService;

    public GovernmentIntegrityController(IntegrityService integrityService) {
        this.integrityService = integrityService;
    }

    @GetMapping("/government/integrity")
    public String counts(Model model) {
        model.addAttribute("counts", integrityService.counts());
        model.addAttribute("categories", IntegrityCategory.values());
        model.addAttribute("statuses", IntegrityStatus.values());
        return "government/integrity";
    }
}
