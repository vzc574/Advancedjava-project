package et.epl.service.alert;

import java.util.List;

/**
 * One government alert rule (strategy pattern). Every rule is a Spring bean; AlertService runs all of them.
 * A rule only reads the data it needs from AlertData, so it can be tested without a database.
 */
public interface AlertRule {

    /** Short code, the first part of every alert key, e.g. UNPAID_WAGES. */
    String code();

    /** Name of the rule for the filter list, e.g. "Players unpaid 2+ months". */
    String title();

    List<Alert> evaluate(AlertData data);
}
