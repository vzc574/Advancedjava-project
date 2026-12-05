package et.epl.controller;

import et.epl.payment.MockTelebirrGateway;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.ticket.TicketOrderService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * DEV PROFILE ONLY: the test page of {@link MockTelebirrGateway}. The tester chooses whether the payment succeeds; on
 * success the "callback" confirms the order through TicketOrderService.confirmOnline (which asks the gateway again).
 */
@Controller
@Profile("dev")
public class MockTelebirrController {

    private final MockTelebirrGateway gateway;
    private final TicketOrderService orderService;

    public MockTelebirrController(MockTelebirrGateway gateway, TicketOrderService orderService) {
        this.gateway = gateway;
        this.orderService = orderService;
    }

    @GetMapping("/tickets/mock-telebirr/{txn}")
    public String page(@PathVariable String txn, Model model) {
        model.addAttribute("txn", gateway.find(txn).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
        return "tickets/mock-telebirr";
    }

    @PostMapping("/tickets/mock-telebirr/{txn}")
    public String result(@PathVariable String txn, @RequestParam String result, HttpServletRequest request,
                         RedirectAttributes ra) {
        MockTelebirrGateway.Txn t = gateway.complete(txn, "success".equals(result))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (t.status() == MockTelebirrGateway.TxnStatus.SUCCEEDED) {
            try {
                orderService.confirmOnline(t.returnKey(), t.id(), request.getRemoteAddr());
                Flash.success(ra, Msg.t("tickets.flash.paid"));
            } catch (BusinessRuleException e) {
                Flash.error(ra, e.getMessage());
            }
        } else {
            Flash.error(ra, Msg.t("tickets.flash.paymentFailed"));
        }
        return "redirect:/tickets/order/" + t.returnKey();
    }
}
