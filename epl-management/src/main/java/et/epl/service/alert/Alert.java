package et.epl.service.alert;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One government alert.
 * key: stable while the same problem exists (e.g. UNPAID_WAGES:club3:player12), used to remember the review.
 * clubId / clubName are null for league-level alerts (e.g. the league TV contract). link: the evidence page.
 */
public record Alert(String key, String ruleCode, String ruleTitle, Integer clubId, String clubName, Severity severity,
                    String title, String description, BigDecimal amount, LocalDate date, String link) {

    public Alert {
        if (key == null || key.isBlank() || key.length() > 120) {
            throw new IllegalArgumentException("alert key must be 1-120 characters: " + key);
        }
    }

    /** Evidence page of a club on the government finance page (with an anchor), or the funding page for the league. */
    public static String clubLink(Integer clubId, String anchor) {
        return clubId == null ? "/government/funding" : "/government/club-finance/" + clubId + "#" + anchor;
    }
}
