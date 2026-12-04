package et.epl.controller;

import et.epl.entity.Player;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.PhotoService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * The squad of the user's OWN club with photo upload: /manager/squad (MANAGER) and /director/squad (DIRECTOR).
 * The club always comes from the login; a player of another club gives 403 (PhotoService).
 */
@Controller
public class SquadController {

    private final PhotoService photoService;
    private final CurrentUser currentUser;
    private final et.epl.service.PlayerProfileService profileService;

    public SquadController(PhotoService photoService, CurrentUser currentUser,
                           et.epl.service.PlayerProfileService profileService) {
        this.photoService = photoService;
        this.currentUser = currentUser;
        this.profileService = profileService;
    }

    @GetMapping({"/manager/squad", "/director/squad"})
    public String squad(HttpServletRequest request, Model model) {
        model.addAttribute("players", photoService.squad(currentUser.clubId()));
        model.addAttribute("base", base(request));
        return "manager/squad";
    }

    @PostMapping({"/manager/squad/{playerId}/photo", "/director/squad/{playerId}/photo"})
    public String photo(@PathVariable Integer playerId, @RequestParam(value = "photo", required = false) MultipartFile photo,
                        HttpServletRequest request, RedirectAttributes ra) {
        try {
            Player p = photoService.setPlayerPhoto(playerId, photo, currentUser.clubId(), currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("squad.flash.photoSaved", p.getFirstName() + " " + p.getLastName()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:" + base(request) + "#player-" + playerId;
    }

    /** Stage 13: "Edit profile" of an own-club player (height, weight, foot, bio; photo on the same page). */
    @GetMapping({"/manager/squad/{playerId}/profile", "/director/squad/{playerId}/profile"})
    public String profileForm(@PathVariable Integer playerId, HttpServletRequest request, Model model) {
        Player p = profileService.clubPlayer(currentUser.clubId(), playerId);
        model.addAttribute("player", p);
        model.addAttribute("feet", et.epl.entity.enums.PreferredFoot.values());
        model.addAttribute("base", base(request));
        if (!model.containsAttribute("profileForm")) {
            model.addAttribute("profileForm", profileService.form(p));
        }
        return "manager/player-profile-edit";
    }

    @PostMapping({"/manager/squad/{playerId}/profile", "/director/squad/{playerId}/profile"})
    public String saveProfile(@PathVariable Integer playerId,
                              @jakarta.validation.Valid @org.springframework.web.bind.annotation.ModelAttribute("profileForm")
                              et.epl.dto.players.PlayerProfileForm form,
                              org.springframework.validation.BindingResult errors, HttpServletRequest request,
                              RedirectAttributes ra) {
        String back = base(request) + "/" + playerId + "/profile";
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "profileForm", form, errors);
            return "redirect:" + back;
        }
        try {
            Player p = profileService.updateProfile(currentUser.clubId(), playerId, form, currentUser.id(),
                    request.getRemoteAddr());
            Flash.success(ra, Msg.t("squad.flash.profileSaved", p.getFirstName() + " " + p.getLastName()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
            ra.addFlashAttribute("profileForm", form);
            return "redirect:" + back;
        }
        return "redirect:" + base(request) + "#player-" + playerId;
    }

    private static String base(HttpServletRequest request) {
        return request.getServletPath().startsWith("/director") ? "/director/squad" : "/manager/squad";
    }
}
