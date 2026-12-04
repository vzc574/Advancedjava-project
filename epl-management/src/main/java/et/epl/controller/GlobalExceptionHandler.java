package et.epl.controller;

import et.epl.service.Msg;

import et.epl.service.BusinessRuleException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URI;

/**
 * Turns errors that a controller did not handle itself into a red message on the previous page.
 * AccessDeniedException is NOT handled here: Spring Security shows the 403 page for it.
 */
@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessRuleException.class)
    public String businessRule(BusinessRuleException e, HttpServletRequest request, RedirectAttributes ra) {
        Flash.error(ra, e.getMessage());
        return "redirect:" + backUrl(request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public String tooBig(HttpServletRequest request, RedirectAttributes ra) {
        Flash.error(ra, Msg.t("flash.globalExceptionHandler.theFileIsTooBig"));
        return "redirect:" + backUrl(request);
    }

    /** The page the user came from - only if it is a page of this application. */
    static String backUrl(HttpServletRequest request) {
        String referer = request.getHeader("Referer");
        if (referer != null) {
            try {
                URI uri = URI.create(referer);
                if (request.getServerName().equalsIgnoreCase(uri.getHost()) && uri.getRawPath() != null) {
                    String path = uri.getRawPath();
                    String context = request.getContextPath();
                    if (!context.isEmpty() && path.startsWith(context)) {
                        path = path.substring(context.length());
                    }
                    return path + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
                }
            } catch (IllegalArgumentException ignored) {
                // broken Referer header: fall through
            }
        }
        return "/dashboard";
    }
}
