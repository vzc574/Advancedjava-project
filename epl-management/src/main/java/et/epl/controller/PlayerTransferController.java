package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.PlayerDecisionForm;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.TransferService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** player/transfer-offers: the player sees the offers made for him and accepts or rejects them. */
@Controller
public class PlayerTransferController {

    private final TransferService transferService;
    private final CurrentUser currentUser;

    public PlayerTransferController(TransferService transferService, CurrentUser currentUser) {
        this.transferService = transferService;
        this.currentUser = currentUser;
    }

    @GetMapping("/player/transfer-offers")
    public String offers(Model model) {
        model.addAttribute("offers", transferService.offersForPlayer(currentUser.playerId()));
        return "player/transfer-offers";
    }

    @PostMapping("/player/transfer-offers/{id}/decision")
    public String decide(@PathVariable Integer id, @Valid @ModelAttribute PlayerDecisionForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return "redirect:/player/transfer-offers";
        }
        try {
            transferService.playerDecision(currentUser.get(), id, form, request.getRemoteAddr());
            Flash.success(ra, Boolean.TRUE.equals(form.getAccept()) ? Msg.t("flash.playerTransfer.youAcceptedTheOfferThe") : Msg.t("flash.playerTransfer.youRejectedTheOfferYou"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/player/transfer-offers";
    }
}
