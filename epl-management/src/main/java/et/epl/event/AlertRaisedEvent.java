package et.epl.event;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A government alert appeared that was not there at the previous daily check (and is not reviewed). */
public record AlertRaisedEvent(String alertKey, String ruleCode, Integer clubId, String severity, String title,
                               BigDecimal amount, LocalDate date) {
}
