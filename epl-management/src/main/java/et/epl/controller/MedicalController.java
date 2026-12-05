package et.epl.controller;

import et.epl.dto.ExpenseRequestForm;
import et.epl.dto.FitnessTestForm;
import et.epl.dto.MedicalClearanceForm;
import et.epl.dto.MedicalRecordForm;
import et.epl.entity.Expense;
import et.epl.entity.MedicalRecord;
import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.FitnessTestType;
import et.epl.entity.enums.InjurySeverity;
import et.epl.entity.enums.MedicalRecordType;
import et.epl.entity.enums.PaymentMethod;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.ExpenseService;
import et.epl.service.Msg;
import et.epl.service.medical.MedicalService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;

/**
 * Stage 16B, the medical staff portal (role MEDICAL, own club only - checked in {@link MedicalService}):
 * dashboard, one player's file (records, documents, clearances, fitness), fitness tests and MEDICAL expense requests.
 */
@Controller
@RequestMapping("/medical")
public class MedicalController {

    private final MedicalService medicalService;
    private final ExpenseService expenseService;
    private final CurrentUser currentUser;

    public MedicalController(MedicalService medicalService, ExpenseService expenseService, CurrentUser currentUser) {
        this.medicalService = medicalService;
        this.expenseService = expenseService;
        this.currentUser = currentUser;
    }

    @GetMapping({"", "/dashboard"})
    public String dashboard(Model model) {
        model.addAttribute("d", medicalService.dashboard(currentUser.get()));
        return "medical/dashboard";
    }

    // ------------------------------------------------------------------ one player

    @GetMapping("/player/{playerId}")
    public String player(@PathVariable Integer playerId, Model model) {
        MedicalService.PlayerFile f = medicalService.playerFile(currentUser.get(), playerId);
        model.addAttribute("f", f);
        model.addAttribute("types", MedicalRecordType.values());
        model.addAttribute("severities", InjurySeverity.values());
        model.addAttribute("testTypes", FitnessTestType.values());
        if (!model.containsAttribute("recordForm")) {
            MedicalRecordForm form = new MedicalRecordForm();
            form.setType(MedicalRecordType.INJURY);
            form.setRecordDate(LocalDate.now());
            model.addAttribute("recordForm", form);
        }
        if (!model.containsAttribute("clearanceForm")) {
            model.addAttribute("clearanceForm", new MedicalClearanceForm());
        }
        if (!model.containsAttribute("fitnessForm")) {
            FitnessTestForm form = new FitnessTestForm();
            form.setPlayerId(playerId);
            form.setTestDate(LocalDate.now());
            model.addAttribute("fitnessForm", form);
        }
        return "medical/player";
    }

    @PostMapping("/player/{playerId}/records")
    public String createRecord(@PathVariable Integer playerId, @Valid @ModelAttribute("recordForm") MedicalRecordForm form,
                               BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        String back = "redirect:/medical/player/" + playerId;
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "recordForm", form, errors);
            return back + "#newRecord";
        }
        try {
            MedicalRecord r = medicalService.createRecord(currentUser.get(), playerId, form, request.getRemoteAddr());
            Flash.success(ra, Msg.t(r.isOpen() ? "medical.flash.injuryCreated" : "medical.flash.recordCreated"));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "recordForm", form, e.getMessage());
            return back + "#newRecord";
        }
        return back;
    }

    @PostMapping("/records/{recordId}")
    public String updateRecord(@PathVariable Integer recordId, @RequestParam Integer playerId,
                               @Valid @ModelAttribute("editForm") MedicalRecordForm form, BindingResult errors,
                               HttpServletRequest request, RedirectAttributes ra) {
        String back = "redirect:/medical/player/" + playerId;
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return back;
        }
        try {
            medicalService.updateRecord(currentUser.get(), recordId, form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("medical.flash.recordUpdated"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return back + "#record-" + recordId;
    }

    @PostMapping("/player/{playerId}/clearances")
    public String clear(@PathVariable Integer playerId, @Valid @ModelAttribute("clearanceForm") MedicalClearanceForm form,
                        BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        String back = "redirect:/medical/player/" + playerId;
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "clearanceForm", form, errors);
            return back + "#clearance";
        }
        try {
            medicalService.clear(currentUser.get(), playerId, form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("medical.flash.clearanceSaved"));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "clearanceForm", form, e.getMessage());
            return back + "#clearance";
        }
        return back;
    }

    @PostMapping("/records/{recordId}/documents")
    public String upload(@PathVariable Integer recordId, @RequestParam Integer playerId,
                         @RequestParam("file") MultipartFile file, HttpServletRequest request, RedirectAttributes ra) {
        try {
            medicalService.addDocument(currentUser.get(), recordId, file, request.getRemoteAddr());
            Flash.success(ra, Msg.t("medical.flash.documentSaved"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/medical/player/" + playerId + "#record-" + recordId;
    }

    @GetMapping("/documents/{documentId}")
    public ResponseEntity<Resource> download(@PathVariable Integer documentId) {
        return MedicalFiles.response(medicalService.download(currentUser.get(), documentId));
    }

    // ------------------------------------------------------------------ fitness

    @GetMapping("/fitness")
    public String fitness(Model model) {
        model.addAttribute("page", medicalService.fitness(currentUser.get()));
        model.addAttribute("testTypes", FitnessTestType.values());
        if (!model.containsAttribute("fitnessForm")) {
            FitnessTestForm form = new FitnessTestForm();
            form.setTestDate(LocalDate.now());
            model.addAttribute("fitnessForm", form);
        }
        return "medical/fitness";
    }

    @PostMapping("/fitness")
    public String addTest(@Valid @ModelAttribute("fitnessForm") FitnessTestForm form, BindingResult errors,
                          @RequestParam(required = false) String back, HttpServletRequest request, RedirectAttributes ra) {
        String target = "player".equals(back) && form.getPlayerId() != null
                ? "redirect:/medical/player/" + form.getPlayerId() : "redirect:/medical/fitness";
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "fitnessForm", form, errors);
            return target + "#fitness";
        }
        try {
            medicalService.addFitnessTest(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("medical.flash.testSaved"));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "fitnessForm", form, e.getMessage());
            return target + "#fitness";
        }
        return target;
    }

    // ------------------------------------------------------------------ MEDICAL expenses

    @GetMapping("/expenses")
    public String expenses(Model model) {
        model.addAttribute("rows", expenseService.myRequests(currentUser.id()));
        model.addAttribute("methods", PaymentMethod.values());
        if (!model.containsAttribute("expenseForm")) {
            ExpenseRequestForm form = new ExpenseRequestForm();
            form.setCategory(ExpenseCategory.MEDICAL);
            model.addAttribute("expenseForm", form);
        }
        return "medical/expenses";
    }

    @PostMapping("/expenses")
    public String requestExpense(@Valid @ModelAttribute("expenseForm") ExpenseRequestForm form, BindingResult errors,
                                 HttpServletRequest request, RedirectAttributes ra) {
        form.setCategory(ExpenseCategory.MEDICAL);   // medical staff request MEDICAL expenses only
        if (errors.hasErrors()) {
            form.setReceipt(null);
            Flash.formErrors(ra, "expenseForm", form, errors);
            return "redirect:/medical/expenses#newExpense";
        }
        try {
            Expense e = expenseService.request(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.managerExpense.spendingRequestSentADirector", e.getId()));
        } catch (BusinessRuleException e) {
            form.setReceipt(null);
            Flash.formRuleError(ra, "expenseForm", form, e.getMessage());
            return "redirect:/medical/expenses#newExpense";
        }
        return "redirect:/medical/expenses";
    }
}
