package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.ReasonForm;
import et.epl.entity.Complaint;
import et.epl.entity.enums.ComplaintStatus;
import et.epl.repository.ClubRepository;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.ComplaintService;
import et.epl.service.WagePaymentService;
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

/** admin/complaints: all complaints, filters, review and resolve, with the player's wage history. */
@Controller
@RequestMapping("/admin/complaints")
public class AdminComplaintController {

    private final ComplaintService complaintService;
    private final WagePaymentService wagePaymentService;
    private final ClubRepository clubRepository;
    private final CurrentUser currentUser;

    public AdminComplaintController(ComplaintService complaintService, WagePaymentService wagePaymentService,
                                    ClubRepository clubRepository, CurrentUser currentUser) {
        this.complaintService = complaintService;
        this.wagePaymentService = wagePaymentService;
        this.clubRepository = clubRepository;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String list(@RequestParam(required = false) ComplaintStatus status,
                       @RequestParam(required = false) Integer clubId, Model model) {
        model.addAttribute("complaints", complaintService.search(status, clubId));
        model.addAttribute("statuses", ComplaintStatus.values());
        model.addAttribute("clubs", clubRepository.findAllByOrderByNameAsc());
        model.addAttribute("status", status);
        model.addAttribute("clubId", clubId);
        return "admin/complaints";
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Integer id, Model model) {
        Complaint complaint = complaintService.get(id);
        model.addAttribute("complaint", complaint);
        model.addAttribute("wages", wagePaymentService.history(complaint.getPlayer().getId()));
        model.addAttribute("unpaid", wagePaymentService.unpaid(complaint.getPlayer().getId()));
        if (!model.containsAttribute("reasonForm")) {
            model.addAttribute("reasonForm", new ReasonForm());
        }
        return "admin/complaint-detail";
    }

    @PostMapping("/{id}/review")
    public String startReview(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        try {
            complaintService.startReview(id, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminComplaint.complaintIsNowInReview", id));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/complaints/" + id;
    }

    @PostMapping("/{id}/resolve")
    public String resolve(@PathVariable Integer id, @Valid @ModelAttribute("reasonForm") ReasonForm form,
                          BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "reasonForm", form, errors);
            return "redirect:/admin/complaints/" + id;
        }
        try {
            complaintService.resolve(id, currentUser.id(), form.getReason(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminComplaint.complaintResolvedThePlayerCan", id));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "reasonForm", form, e.getMessage());
        }
        return "redirect:/admin/complaints/" + id;
    }
}
