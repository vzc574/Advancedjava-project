package et.epl.controller;

import et.epl.security.CurrentUser;
import et.epl.service.ExpenseService;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * GET /expenses/{id}/receipt - the only way to open a receipt (they are not in /uploads).
 * ExpenseService decides who may see it: a director of that club, the requester, admin and government.
 */
@Controller
public class ReceiptController {

    private final ExpenseService expenseService;
    private final et.epl.service.CommercialService commercialService;
    private final CurrentUser currentUser;

    public ReceiptController(ExpenseService expenseService, et.epl.service.CommercialService commercialService,
                             CurrentUser currentUser) {
        this.expenseService = expenseService;
        this.commercialService = commercialService;
        this.currentUser = currentUser;
    }

    /** The signed contract PDF (CommercialService checks who may see it). */
    @GetMapping("/contracts/{id}/document")
    public ResponseEntity<Resource> contractDocument(@PathVariable Integer id) {
        return file(commercialService.document(id, currentUser.get()));
    }

    @GetMapping("/expenses/{id}/receipt")
    public ResponseEntity<Resource> receipt(@PathVariable Integer id) {
        return file(expenseService.receipt(id, currentUser.get()));
    }

    private static ResponseEntity<Resource> file(ExpenseService.ReceiptFile file) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(file.fileName()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(file.resource());
    }
}
