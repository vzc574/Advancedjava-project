package et.epl.dto.players;

import et.epl.service.OverallRatingCalculator.Tier;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * A public player card (players list, profile header, club squad, compare). Public football data only:
 * the age instead of the date of birth, AVAILABLE / UNAVAILABLE instead of the injury.
 */
public record PlayerCard(int id, String firstName, String lastName, String position, Integer shirtNumber, int clubId,
                         String clubName, String clubLogo, String nationality, int age, String photoUrl, boolean available,
                         long appearances, long goals, long assists, long cleanSheets, long saves,
                         BigDecimal seasonRating, BigDecimal overall, Tier tier, long ratedMatches) {

    public String name() {
        return firstName + " " + lastName;
    }

    public boolean goalkeeper() {
        return "GK".equals(position);
    }

    /** The uploaded photo, or the placeholder image of the position. */
    public String photo() {
        return photoUrl != null ? photoUrl : "/images/players/" + position.toLowerCase(Locale.ROOT) + ".svg";
    }

    /** CSS class of the rating badge: tier-bronze / -silver / -gold / -elite, tier-none without an overall. */
    public String tierClass() {
        return tier == null ? "tier-none" : "tier-" + tier.name().toLowerCase(Locale.ROOT);
    }
}
