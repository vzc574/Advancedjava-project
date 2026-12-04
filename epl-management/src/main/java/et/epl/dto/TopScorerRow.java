package et.epl.dto;

/** One line of a top scorers table (from v_top_scorers). */
public record TopScorerRow(
        long position,
        Integer playerId,
        String playerName,
        Integer clubId,
        String clubName,
        long goals,
        long assists,
        long appearances) {
}
