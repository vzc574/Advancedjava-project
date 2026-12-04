package et.epl.dto.publicpages;

/** A club on the public /clubs page. */
public record ClubListItem(Integer id, String name, String city, String logoUrl, String licenceStatus,
                           Integer foundedYear, String stadiumName, long players,
                           String primaryColor, String secondaryColor, String shortDescription) {

    /** CSS for the club accent: --club-primary / --club-secondary (only validated #RRGGBB values reach the page). */
    public String accentStyle() {
        return primaryColor == null ? null : "--club-primary: " + primaryColor + "; --club-secondary: "
                + (secondaryColor == null ? primaryColor : secondaryColor) + ";";
    }
}
