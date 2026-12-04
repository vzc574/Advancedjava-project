package et.epl.service;

/**
 * A rule of the system was broken (e.g. "the requester cannot approve", "amount paid is more than due").
 * The message is written for the user: controllers show it as a red flash message.
 */
public class BusinessRuleException extends RuntimeException {

    public BusinessRuleException(String message) {
        super(message);
    }
}
