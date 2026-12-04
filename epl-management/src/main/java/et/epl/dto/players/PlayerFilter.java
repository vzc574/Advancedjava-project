package et.epl.dto.players;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** The filters of /players (GET parameters, all optional). */
@Getter
@Setter
public class PlayerFilter {

    public static final java.util.List<String> SORTS = java.util.List.of("overall", "goals", "assists", "appearances", "name");

    private String q;
    private Integer club;
    private String position;
    private Integer minAge;
    private Integer maxAge;
    private String nationality;
    private BigDecimal minOverall;
    private String sort = "overall";
    private int page;

    /** A known sort key (overall when the parameter is unknown). */
    public String sortOrDefault() {
        return sort != null && SORTS.contains(sort) ? sort : "overall";
    }
}
