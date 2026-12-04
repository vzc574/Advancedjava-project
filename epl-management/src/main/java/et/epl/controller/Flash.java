package et.epl.controller;

import org.springframework.validation.BindingResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * POST-redirect-GET helpers. Messages are shown by templates/fragments/messages.html.
 * After a failed form, the form values and their errors are flashed so the GET page shows them again.
 */
final class Flash {

    static final String SUCCESS = "successMessage";
    static final String WARNING = "warningMessage";
    static final String ERROR = "errorMessage";

    private Flash() {
    }

    static void success(RedirectAttributes ra, String message) {
        ra.addFlashAttribute(SUCCESS, message);
    }

    static void warning(RedirectAttributes ra, String message) {
        ra.addFlashAttribute(WARNING, message);
    }

    static void error(RedirectAttributes ra, String message) {
        ra.addFlashAttribute(ERROR, message);
    }

    /** Keeps the typed values and the field errors for the next GET. */
    static void formErrors(RedirectAttributes ra, String formName, Object form, BindingResult errors) {
        ra.addFlashAttribute(formName, form);
        ra.addFlashAttribute(BindingResult.MODEL_KEY_PREFIX + formName, errors);
    }

    /** Keeps the typed values and shows a red message (a business rule was broken). */
    static void formRuleError(RedirectAttributes ra, String formName, Object form, String message) {
        ra.addFlashAttribute(formName, form);
        ra.addFlashAttribute(ERROR, message);
    }

    /** The first validation message, for small inline forms in tables. */
    static String firstError(BindingResult errors) {
        return errors.getAllErrors().isEmpty() ? "Please check the form." : errors.getAllErrors().get(0).getDefaultMessage();
    }
}
