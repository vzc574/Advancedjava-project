package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.DirectTransferForm;
import et.epl.dto.TransferTermsForm;
import et.epl.entity.Transfer;
import et.epl.entity.enums.Role;
import et.epl.entity.enums.TransferStatus;
import et.epl.config.AppProperties;
import et.epl.security.CurrentUser;
import et.epl.service.AgentService;
import et.epl.service.BusinessRuleException;
import et.epl.service.TransferService;
import et.epl.service.TransferWindowService;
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
import java.time.LocalDate;

/**
 * Transfers between clubs (not the auction itself): direct offers (market/direct-transfer), the transfer page
 * with the personal terms of the buying club and the selling club's answer.
 */
@Controller
@RequestMapping("/market")
public class MarketTransferController {

    private final TransferService transferService;
    private final AgentService agentService;
    private final TransferWindowService windowService;
    private final CurrentUser currentUser;
    private final AppProperties app;
    private final Clock clock;

    public MarketTransferController(TransferService transferService, AgentService agentService,
                                    TransferWindowService windowService, CurrentUser currentUser, AppProperties app,
                                    Clock clock) {
        this.transferService = transferService;
        this.agentService = agentService;
        this.windowService = windowService;
        this.currentUser = currentUser;
        this.app = app;
        this.clock = clock;
    }

    // ===================================================================== direct transfer (DIRECTOR)

    @GetMapping("/direct-transfer")
    public String direct(@RequestParam(required = false) Integer playerId, Model model) {
        Integer clubId = currentUser.clubId();
        if (!model.containsAttribute("offerForm")) {
            DirectTransferForm f = new DirectTransferForm();
            f.setPlayerId(playerId);
            LocalDate start = LocalDate.now(clock).plusDays(1);
            f.setStartDate(start);
            f.setEndDate(start.plusYears(2));
            model.addAttribute("offerForm", f);
        }
        model.addAttribute("targets", transferService.targets(clubId));
        model.addAttribute("agents", agentService.registered());
        model.addAttribute("transfers", transferService.allForClub(clubId));
        model.addAttribute("myClubId", clubId);
        model.addAttribute("window", windowService.banner());
        model.addAttribute("maxCommission", app.market().maxCommissionPercent());
        return "market/direct-transfer";
    }

    @PostMapping("/direct-transfer")
    public String offer(@Valid @ModelAttribute("offerForm") DirectTransferForm form, BindingResult errors,
                        HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "offerForm", form, errors);
            return "redirect:/market/direct-transfer";
        }
        try {
            Transfer t = transferService.directOffer(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, t.getStatus() == TransferStatus.AWAITING_SELLER ? Msg.t("flash.marketTransfer.offerSentThePlayerS", t.getId()) : Msg.t("flash.marketTransfer.offerSentToThePlayer", t.getId()));
            return "redirect:/market/transfers/" + t.getId();
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "offerForm", form, e.getMessage());
            return "redirect:/market/direct-transfer";
        }
    }

    // ===================================================================== one transfer (club view)

    @GetMapping("/transfers/{id}")
    public String transfer(@PathVariable Integer id, Model model) {
        Integer clubId = currentUser.clubId();
        Transfer t = transferService.forClub(id, clubId);
        model.addAttribute("t", t);
        model.addAttribute("buyer", t.getToClub().getId().equals(clubId));
        model.addAttribute("seller", t.getFromClub() != null && t.getFromClub().getId().equals(clubId));
        model.addAttribute("isDirector", currentUser.role() == Role.DIRECTOR);
        model.addAttribute("agents", agentService.registered());
        model.addAttribute("maxCommission", app.market().maxCommissionPercent());
        if (!model.containsAttribute("termsForm")) {
            TransferTermsForm f = new TransferTermsForm();
            LocalDate start = LocalDate.now(clock).plusDays(1);
            f.setMonthlyWage(t.getProposedMonthlyWage());
            f.setStartDate(t.getProposedStartDate() == null ? start : t.getProposedStartDate());
            f.setEndDate(t.getProposedEndDate() == null ? start.plusYears(2) : t.getProposedEndDate());
            f.setReleaseClause(t.getProposedReleaseClause());
            f.setAgentId(t.getAgent() == null ? null : t.getAgent().getId());
            f.setAgentCommission(t.getAgentCommission());
            model.addAttribute("termsForm", f);
        }
        return "market/transfer-detail";
    }

    @PostMapping("/transfers/{id}/terms")
    public String terms(@PathVariable Integer id, @Valid @ModelAttribute("termsForm") TransferTermsForm form,
                        BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "termsForm", form, errors);
            return "redirect:/market/transfers/" + id;
        }
        try {
            transferService.setTerms(currentUser.get(), id, form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.marketTransfer.contractOfferSavedThePlayer"));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "termsForm", form, e.getMessage());
        }
        return "redirect:/market/transfers/" + id;
    }

    @PostMapping("/transfers/{id}/seller-decision")
    public String sellerDecision(@PathVariable Integer id, @RequestParam boolean accept,
                                 @RequestParam(required = false) String reason, HttpServletRequest request,
                                 RedirectAttributes ra) {
        try {
            transferService.sellerDecision(currentUser.get(), id, accept, reason, request.getRemoteAddr());
            Flash.success(ra, accept ? Msg.t("flash.marketTransfer.offerAcceptedThePlayerDecides") : Msg.t("flash.marketTransfer.offerRejected"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/market/transfers/" + id;
    }

    @PostMapping("/transfers/{id}/cancel")
    public String cancel(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        try {
            transferService.cancel(currentUser.get(), id, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.marketTransfer.offerWithdrawn", id));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/market/transfers/" + id;
    }
}
