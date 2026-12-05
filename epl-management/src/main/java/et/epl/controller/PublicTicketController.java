package et.epl.controller;

import et.epl.dto.TicketBuyForm;
import et.epl.dto.TicketFindForm;
import et.epl.entity.Ticket;
import et.epl.entity.TicketOrder;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.SettingsService;
import et.epl.service.ticket.QrCodes;
import et.epl.service.ticket.TicketCodes;
import et.epl.service.ticket.TicketOrderService;
import et.epl.service.ticket.TicketPdfWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Optional;

/**
 * Stage 15A, PUBLIC ticket pages (no login): fixtures on sale, buying, the order page with QR codes, PDF tickets and
 * "Find my tickets". No buyer name is shown, the phone only masked. Rate-limited per IP (TicketRateLimiter).
 */
@Controller
public class PublicTicketController {

    private final TicketOrderService orderService;
    private final TicketCodes codes;
    private final TicketPdfWriter pdfWriter;
    private final SettingsService settings;

    public PublicTicketController(TicketOrderService orderService, TicketCodes codes, TicketPdfWriter pdfWriter,
                                  SettingsService settings) {
        this.orderService = orderService;
        this.codes = codes;
        this.pdfWriter = pdfWriter;
        this.settings = settings;
    }

    @GetMapping("/tickets")
    public String index(Model model) {
        model.addAttribute("fixtures", orderService.onSale());
        if (!model.containsAttribute("findForm")) {
            model.addAttribute("findForm", new TicketFindForm());
        }
        return "tickets/index";
    }

    @GetMapping("/tickets/fixture/{id}")
    public String fixture(@PathVariable Integer id, Model model) {
        model.addAttribute("sale", orderService.onSale(id));
        model.addAttribute("maxPerOrder", orderService.maxPerOrder());
        model.addAttribute("maxPerPhone", orderService.maxPerPhone());
        model.addAttribute("paymentMinutes", orderService.paymentMinutes());
        if (!model.containsAttribute("buyForm")) {
            model.addAttribute("buyForm", new TicketBuyForm());
        }
        return "tickets/fixture";
    }

    @PostMapping("/tickets/fixture/{id}")
    public String buy(@PathVariable Integer id, @Valid @ModelAttribute("buyForm") TicketBuyForm form, BindingResult errors,
                      HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "buyForm", form, errors);
            return "redirect:/tickets/fixture/" + id;
        }
        try {
            TicketOrder o = orderService.placeOrder(id, form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("tickets.flash.reserved", o.getQuantity(), o.getOrderCode()));
            return "redirect:/tickets/order/" + o.getOrderCode();
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "buyForm", form, e.getMessage());
            return "redirect:/tickets/fixture/" + id;
        }
    }

    @GetMapping("/tickets/order/{code}")
    public String order(@PathVariable String code, Model model) {
        model.addAttribute("v", orderService.order(code));
        model.addAttribute("online", orderService.hasOnlineCheckout());
        return "tickets/order";
    }

    /** Pay: to the online checkout (dev: the mock Telebirr) or back with the manual payment instructions. */
    @PostMapping("/tickets/order/{code}/pay")
    public String pay(@PathVariable String code, RedirectAttributes ra) {
        try {
            Optional<String> url = orderService.startPayment(code);
            if (url.isPresent()) {
                return "redirect:" + url.get();
            }
            Flash.warning(ra, Msg.t("tickets.flash.payManually"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/tickets/order/" + code;
    }

    /** QR code of one ticket of a PAID order, as PNG (made here with ZXing; never cached by shared caches). */
    @GetMapping("/tickets/order/{code}/ticket/{ticketId}/qr.png")
    public ResponseEntity<byte[]> qr(@PathVariable String code, @PathVariable Integer ticketId) {
        TicketOrderService.OrderView v = orderService.order(code);
        Ticket t = v.tickets().stream().filter(x -> x.getId().equals(ticketId)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.noStore().cachePrivate())
                .body(QrCodes.png(codes.qrText(t.getTicketCode()), 320));
    }

    @GetMapping("/tickets/order/{code}/tickets.pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable String code) {
        TicketOrderService.OrderView v = orderService.order(code);
        if (!v.isPaid() || v.tickets().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        byte[] pdf = pdfWriter.write(settings.leagueName(), v.order(), v.tickets());
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header("Content-Disposition", ContentDisposition.attachment()
                        .filename("tickets-" + v.order().getOrderCode() + ".pdf").build().toString())
                .body(pdf);
    }

    @PostMapping("/tickets/find")
    public String find(@Valid @ModelAttribute("findForm") TicketFindForm form, BindingResult errors, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "findForm", form, errors);
            return "redirect:/tickets#find";
        }
        Optional<TicketOrder> o = orderService.find(form.getOrderCode(), form.getBuyerPhone());
        if (o.isEmpty()) {
            Flash.formRuleError(ra, "findForm", form, Msg.t("tickets.flash.notFound"));
            return "redirect:/tickets#find";
        }
        return "redirect:/tickets/order/" + o.get().getOrderCode();
    }
}
