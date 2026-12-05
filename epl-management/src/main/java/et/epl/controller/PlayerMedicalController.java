package et.epl.controller;

import et.epl.security.CurrentUser;
import et.epl.service.medical.MedicalService;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** Stage 16B: the player's own medical data (read-only) and who accessed it. */
@Controller
public class PlayerMedicalController {

    private final MedicalService medicalService;
    private final CurrentUser currentUser;

    public PlayerMedicalController(MedicalService medicalService, CurrentUser currentUser) {
        this.medicalService = medicalService;
        this.currentUser = currentUser;
    }

    @GetMapping("/player/medical")
    public String own(Model model) {
        model.addAttribute("m", medicalService.own(currentUser.get()));
        return "player/medical";
    }

    @GetMapping("/player/medical/documents/{documentId}")
    public ResponseEntity<Resource> download(@PathVariable Integer documentId) {
        return MedicalFiles.response(medicalService.download(currentUser.get(), documentId));
    }
}
