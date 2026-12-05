package et.epl.controller;

import et.epl.security.CurrentUser;
import et.epl.service.Msg;
import et.epl.service.ViewDates;
import et.epl.service.ticket.TicketScanService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Stage 15A, gate/scan (role GATE): phone page with camera scanning (static/js/gate-scan.js + vendor/jsQR.js) and a manual
 * code field. The gate name is chosen at the start of the shift and kept in the session.
 * The camera posts to /gate/scan/check (JSON); the manual form posts to /gate/scan (POST-redirect-GET with the result).
 */
@Controller
@RequestMapping("/gate")
public class GateController {

    static final String GATE_NAME = "gateName";

    private final TicketScanService scanService;
    private final CurrentUser currentUser;

    public GateController(TicketScanService scanService, CurrentUser currentUser) {
        this.scanService = scanService;
        this.currentUser = currentUser;
    }

    @GetMapping({"", "/scan"})
    public String page(HttpSession session, Model model) {
        model.addAttribute("gateName", session.getAttribute(GATE_NAME));
        model.addAttribute("day", scanService.today(currentUser.get()));
        return "gate/scan";
    }

    @PostMapping("/shift")
    public String startShift(@RequestParam(required = false) String gate, HttpSession session, RedirectAttributes ra) {
        String g = gate == null ? "" : gate.trim();
        if (g.isEmpty() || g.length() > 30) {
            Flash.error(ra, Msg.t("gate.flash.gateName"));
        } else {
            session.setAttribute(GATE_NAME, g);
        }
        return "redirect:/gate/scan";
    }

    @PostMapping("/shift/end")
    public String endShift(HttpSession session) {
        session.removeAttribute(GATE_NAME);
        return "redirect:/gate/scan";
    }

    /** Manual code (or a scanner that types like a keyboard). */
    @PostMapping("/scan")
    public String scan(@RequestParam(required = false) String code, HttpSession session, HttpServletRequest request,
                       RedirectAttributes ra) {
        String gate = (String) session.getAttribute(GATE_NAME);
        if (gate == null) {
            Flash.error(ra, Msg.t("gate.flash.gateName"));
            return "redirect:/gate/scan";
        }
        ra.addFlashAttribute("result", view(scanService.scan(currentUser.get(), gate, code, request.getRemoteAddr())));
        return "redirect:/gate/scan";
    }

    /** Camera scan from gate-scan.js: JSON {valid, outcome, title, detail, scanned}. */
    @PostMapping(value = "/scan/check", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public Map<String, Object> check(@RequestParam(required = false) String code, HttpSession session,
                                     HttpServletRequest request) {
        String gate = (String) session.getAttribute(GATE_NAME);
        if (gate == null) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("valid", false);
            m.put("outcome", "NO_GATE");
            m.put("title", Msg.t("gate.flash.gateName"));
            m.put("detail", "");
            return m;
        }
        return view(scanService.scan(currentUser.get(), gate, code, request.getRemoteAddr()));
    }

    /** The texts of a result (current language). */
    static Map<String, Object> view(TicketScanService.ScanResult r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("valid", r.isValid());
        m.put("outcome", r.outcome().name());
        m.put("title", r.isValid() ? Msg.t("gate.result.VALID", r.category()) : Msg.t("gate.result." + r.outcome().name()));
        String detail = switch (r.outcome()) {
            case ALREADY_USED -> Msg.t("gate.detail.usedAt", r.usedAt() == null ? "?" : ViewDates.time(r.usedAt()),
                    r.usedGate() == null ? "-" : r.usedGate());
            case WRONG_MATCH, WRONG_DAY -> r.match() == null ? "" : Msg.t("gate.detail.ticketFor", r.match());
            case VALID -> r.match() == null ? "" : r.match();
            default -> "";
        };
        m.put("detail", detail);
        m.put("scanned", r.scannedCount());
        return m;
    }
}
