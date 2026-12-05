package et.epl.controller;

import et.epl.security.CurrentUser;
import et.epl.service.referee.RefereeAssignmentService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Stage 16A, director/officials: the club's next matches with their officials. Officials appear only from their
 * publication time (24 h before kick-off by default); before that the page shows when they will be announced.
 */
@Controller
public class DirectorOfficialsController {

    private final RefereeAssignmentService assignmentService;
    private final CurrentUser currentUser;

    public DirectorOfficialsController(RefereeAssignmentService assignmentService, CurrentUser currentUser) {
        this.assignmentService = assignmentService;
        this.currentUser = currentUser;
    }

    @GetMapping("/director/officials")
    public String officials(Model model) {
        model.addAttribute("matches", assignmentService.clubMatches(currentUser.clubId()));
        return "director/officials";
    }
}
