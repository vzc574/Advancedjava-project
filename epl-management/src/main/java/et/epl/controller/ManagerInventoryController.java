package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.InventoryItemForm;
import et.epl.dto.StockMovementForm;
import et.epl.entity.enums.InventoryCategory;
import et.epl.entity.enums.MovementType;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.InventoryService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;

/** manager/inventory: items, stock movements, who has what, stock check, purchase requests. */
@Controller
@RequestMapping("/manager/inventory")
public class ManagerInventoryController {

    private final InventoryService inventoryService;
    private final CurrentUser currentUser;

    public ManagerInventoryController(InventoryService inventoryService, CurrentUser currentUser) {
        this.inventoryService = inventoryService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String page(@RequestParam(required = false) Integer itemId, @RequestParam(required = false) String type,
                       @RequestParam(required = false) String person,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       Model model) {
        Integer clubId = currentUser.clubId();
        MovementType movementType = null;
        if (type != null && !type.isBlank()) {
            try {
                movementType = MovementType.valueOf(type.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // unknown type: no filter
            }
        }
        model.addAttribute("items", inventoryService.items(clubId));
        model.addAttribute("people", inventoryService.people(clubId));
        model.addAttribute("holdings", inventoryService.whoHasWhat(clubId));
        model.addAttribute("equipmentExpenses", inventoryService.paidEquipmentExpenses(clubId));
        model.addAttribute("history", inventoryService.history(clubId, itemId, movementType, person, from, to));
        model.addAttribute("categories", InventoryCategory.values());
        model.addAttribute("types", MovementType.values());
        model.addAttribute("fItem", itemId);
        model.addAttribute("fType", movementType);
        model.addAttribute("fPerson", person);
        model.addAttribute("fFrom", from);
        model.addAttribute("fTo", to);
        if (!model.containsAttribute("itemForm")) {
            model.addAttribute("itemForm", new InventoryItemForm());
        }
        return "manager/inventory";
    }

    @PostMapping("/items")
    public String addItem(@Valid @ModelAttribute("itemForm") InventoryItemForm form, BindingResult errors,
                          HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "itemForm", form, errors);
            return "redirect:/manager/inventory#newItem";
        }
        inventoryService.addItem(currentUser.clubId(), currentUser.id(), form, request.getRemoteAddr());
        Flash.success(ra, Msg.t("flash.managerInventory.itemAdded", form.getItemName().trim()));
        return "redirect:/manager/inventory";
    }

    @PostMapping("/movements")
    public String move(@Valid @ModelAttribute StockMovementForm form, BindingResult errors, HttpServletRequest request,
                       RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
        } else {
            try {
                inventoryService.move(currentUser.get(), form, request.getRemoteAddr());
                Flash.success(ra, Msg.t("flash.managerInventory.ofRecorded", form.getType(), form.getQuantity()));
            } catch (BusinessRuleException e) {
                Flash.error(ra, e.getMessage());
            }
        }
        return "redirect:/manager/inventory";
    }

    @PostMapping("/stock-check")
    public String stockCheck(@RequestParam Integer itemId, @RequestParam Integer counted, HttpServletRequest request,
                             RedirectAttributes ra) {
        try {
            Flash.success(ra, inventoryService.stockCheck(currentUser.clubId(), currentUser.id(), itemId, counted,
                    request.getRemoteAddr()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/manager/inventory";
    }

    @PostMapping("/purchase")
    public String purchase(@RequestParam Integer itemId, @RequestParam Integer quantity, @RequestParam BigDecimal amount,
                           HttpServletRequest request, RedirectAttributes ra) {
        try {
            var e = inventoryService.requestPurchase(currentUser.get(), itemId, quantity, amount, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.managerInventory.purchaseRequestSentAsA", e.getId()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/manager/inventory";
    }
}
