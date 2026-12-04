package et.epl.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * SQL of the transfer market (Stage 10): market cards with season statistics, the club's money for bids,
 * my bids, transfer history.
 */
@Repository
public class TransferQueries {

    /** Statuses of a transfer that still needs money from the buying club. */
    private static final String OPEN_TRANSFER = "('AWAITING_SELLER','AWAITING_PLAYER','PENDING')";

    /** The current highest bid of listing l (highest amount, earliest on a tie). */
    private static final String TOP_BID_ID =
            "(SELECT b2.id FROM bids b2 WHERE b2.listing_id = l.id ORDER BY b2.amount DESC, b2.id ASC LIMIT 1)";

    private final NamedParameterJdbcTemplate jdbc;

    public TransferQueries(DataSource dataSource) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    // ================================================================== money

    /**
     * The club's money for transfers:
     * balance = income - approved/paid expenses (v_club_finance);
     * committed = fees + commissions of its transfers still in progress (as buyer)
     *           + its LEADING bids on other OPEN auctions (it may still have to pay them);
     * available = balance - committed.
     */
    public record Funds(BigDecimal balance, BigDecimal committed, BigDecimal available) {
    }

    public Funds funds(Integer clubId, Integer excludeListingId, Integer excludeTransferId) {
        return jdbc.queryForObject("""
                SELECT f.total_income - f.total_expenses AS balance,
                  COALESCE((SELECT SUM(t.fee + COALESCE(t.agent_commission, 0)) FROM transfers t
                            WHERE t.to_club_id = :clubId AND t.status IN %s AND t.id <> :exTransfer), 0)
                + COALESCE((SELECT SUM(b.amount) FROM transfer_listings l JOIN bids b ON b.id = %s
                            WHERE l.status = 'OPEN' AND l.id <> :exListing AND b.bidding_club_id = :clubId), 0) AS committed
                FROM v_club_finance f WHERE f.club_id = :clubId
                """.formatted(OPEN_TRANSFER, TOP_BID_ID),
                new MapSqlParameterSource("clubId", clubId)
                        .addValue("exListing", excludeListingId == null ? -1 : excludeListingId)
                        .addValue("exTransfer", excludeTransferId == null ? -1 : excludeTransferId),
                (rs, i) -> {
                    BigDecimal balance = rs.getBigDecimal("balance");
                    BigDecimal committed = rs.getBigDecimal("committed");
                    return new Funds(balance, committed, balance.subtract(committed));
                });
    }

    // ================================================================== market cards

    public record MarketCard(Integer listingId, Integer playerId, String playerName, String photoUrl, LocalDate dateOfBirth,
                             int age, String position, Integer sellingClubId, String sellingClub, BigDecimal startingPrice,
                             BigDecimal minIncrement, BigDecimal currentPrice, long bidCount, LocalDateTime endTime,
                             long goals, long assists, BigDecimal rating, String leadingClub, Integer leadingClubId) {
        public boolean hasBids() {
            return bidCount > 0;
        }
    }

    /** OPEN auctions with filters; every filter may be null. sort: "price", "rating" or ending soon (default). */
    public List<MarketCard> market(LocalDate today, String season, String position, LocalDate bornAfter, LocalDate bornOnOrBefore,
                                   BigDecimal maxPrice, Integer clubId, String sort) {
        MapSqlParameterSource p = new MapSqlParameterSource("season", season).addValue("today", today);
        List<String> where = new ArrayList<>();
        if (position != null) {
            where.add("x.position = :position");
            p.addValue("position", position);
        }
        if (bornAfter != null) {
            where.add("x.date_of_birth > :bornAfter");
            p.addValue("bornAfter", bornAfter);
        }
        if (bornOnOrBefore != null) {
            where.add("x.date_of_birth <= :bornBefore");
            p.addValue("bornBefore", bornOnOrBefore);
        }
        if (maxPrice != null) {
            where.add("x.current_price <= :maxPrice");
            p.addValue("maxPrice", maxPrice);
        }
        if (clubId != null) {
            where.add("x.selling_club_id = :clubId");
            p.addValue("clubId", clubId);
        }
        String order = switch (Objects.requireNonNullElse(sort, "")) {
            case "price" -> "x.current_price DESC, x.end_time";
            case "rating" -> "x.rating IS NULL, x.rating DESC, x.end_time";
            default -> "x.end_time, x.listing_id";
        };
        return jdbc.query("""
                SELECT * FROM (
                  SELECT l.id AS listing_id, p.id AS player_id, CONCAT(p.first_name, ' ', p.last_name) AS player_name,
                         p.photo_url, p.date_of_birth, TIMESTAMPDIFF(YEAR, p.date_of_birth, :today) AS age, p.position, l.selling_club_id, c.name AS selling_club,
                         l.starting_price, l.min_increment, l.end_time,
                         COALESCE((SELECT MAX(b.amount) FROM bids b WHERE b.listing_id = l.id), l.starting_price) AS current_price,
                         (SELECT COUNT(*) FROM bids b WHERE b.listing_id = l.id) AS bid_count,
                         COALESCE(s.goals, 0) AS goals, COALESCE(s.assists, 0) AS assists, s.average_rating AS rating,
                         (SELECT bc.name FROM bids b JOIN clubs bc ON bc.id = b.bidding_club_id WHERE b.id = %s) AS leading_club,
                         (SELECT b.bidding_club_id FROM bids b WHERE b.id = %s) AS leading_club_id
                  FROM transfer_listings l
                  JOIN players p ON p.id = l.player_id
                  JOIN clubs c ON c.id = l.selling_club_id
                  LEFT JOIN v_player_season_stats s ON s.player_id = p.id AND s.club_id = l.selling_club_id AND s.season = :season
                  WHERE l.status = 'OPEN'
                ) x
                %s
                ORDER BY %s
                """.formatted(TOP_BID_ID, TOP_BID_ID, where.isEmpty() ? "" : "WHERE " + String.join(" AND ", where), order),
                p, (rs, i) -> new MarketCard(rs.getInt("listing_id"), rs.getInt("player_id"), rs.getString("player_name"),
                        rs.getString("photo_url"), rs.getObject("date_of_birth", LocalDate.class), rs.getInt("age"),
                        rs.getString("position"),
                        rs.getInt("selling_club_id"), rs.getString("selling_club"), rs.getBigDecimal("starting_price"),
                        rs.getBigDecimal("min_increment"), rs.getBigDecimal("current_price"), rs.getLong("bid_count"),
                        rs.getObject("end_time", LocalDateTime.class), rs.getLong("goals"), rs.getLong("assists"),
                        rs.getBigDecimal("rating"), rs.getString("leading_club"), rs.getObject("leading_club_id", Integer.class)));
    }

    /** Season statistics of one player at one club (auction room). [goals, assists, appearances, rating] */
    public record Stats(long appearances, long goals, long assists, BigDecimal rating) {
    }

    public Stats stats(Integer playerId, Integer clubId, String season) {
        List<Stats> rows = jdbc.query("""
                SELECT appearances, goals, assists, average_rating FROM v_player_season_stats
                WHERE player_id = :playerId AND club_id = :clubId AND season = :season
                """, new MapSqlParameterSource("playerId", playerId).addValue("clubId", clubId).addValue("season", season),
                (rs, i) -> new Stats(rs.getLong("appearances"), rs.getLong("goals"), rs.getLong("assists"),
                        rs.getBigDecimal("average_rating")));
        return rows.isEmpty() ? new Stats(0, 0, 0, null) : rows.get(0);
    }

    // ================================================================== my bids

    /**
     * The club's bids per auction: its best bid, the highest bid, the auction status and whether a transfer exists.
     * status: WINNING / OUTBID while the auction is OPEN; WON / LOST when it is CLOSED; CANCELLED.
     */
    public record MyBid(Integer listingId, String playerName, String sellingClub, BigDecimal ourBest, BigDecimal highest,
                        String leadingClub, LocalDateTime endTime, String listingStatus, boolean leading) {
        public String status() {
            if ("CANCELLED".equals(listingStatus)) {
                return "CANCELLED";
            }
            if ("OPEN".equals(listingStatus)) {
                return leading ? "WINNING" : "OUTBID";
            }
            return leading ? "WON" : "LOST";
        }
    }

    public List<MyBid> myBids(Integer clubId) {
        return jdbc.query("""
                SELECT l.id, CONCAT(p.first_name, ' ', p.last_name) AS player_name, c.name AS selling_club,
                       MAX(b.amount) AS our_best,
                       (SELECT MAX(b3.amount) FROM bids b3 WHERE b3.listing_id = l.id) AS highest,
                       (SELECT bc.name FROM bids tb JOIN clubs bc ON bc.id = tb.bidding_club_id WHERE tb.id = %s) AS leading_club,
                       (SELECT tb.bidding_club_id FROM bids tb WHERE tb.id = %s) = :clubId AS is_leading,
                       l.end_time, l.status
                FROM bids b
                JOIN transfer_listings l ON l.id = b.listing_id
                JOIN players p ON p.id = l.player_id
                JOIN clubs c ON c.id = l.selling_club_id
                WHERE b.bidding_club_id = :clubId
                GROUP BY l.id, p.first_name, p.last_name, c.name, l.end_time, l.status
                ORDER BY l.status = 'OPEN' DESC, l.end_time DESC
                """.formatted(TOP_BID_ID, TOP_BID_ID), new MapSqlParameterSource("clubId", clubId),
                (rs, i) -> new MyBid(rs.getInt("id"), rs.getString("player_name"), rs.getString("selling_club"),
                        rs.getBigDecimal("our_best"), rs.getBigDecimal("highest"), rs.getString("leading_club"),
                        rs.getObject("end_time", LocalDateTime.class), rs.getString("status"), rs.getBoolean("is_leading")));
    }

    /** The club's own listings with bid count, highest bid and leading club. */
    public record OwnListing(Integer listingId, String playerName, String position, BigDecimal startingPrice,
                             BigDecimal highest, long bidCount, String leadingClub, LocalDateTime endTime, String status,
                             String cancelledReason) {
    }

    public List<OwnListing> ownListings(Integer clubId) {
        return jdbc.query("""
                SELECT l.id, CONCAT(p.first_name, ' ', p.last_name) AS player_name, p.position, l.starting_price,
                       (SELECT MAX(b.amount) FROM bids b WHERE b.listing_id = l.id) AS highest,
                       (SELECT COUNT(*) FROM bids b WHERE b.listing_id = l.id) AS bid_count,
                       (SELECT bc.name FROM bids tb JOIN clubs bc ON bc.id = tb.bidding_club_id WHERE tb.id = %s) AS leading_club,
                       l.end_time, l.status, l.cancelled_reason
                FROM transfer_listings l JOIN players p ON p.id = l.player_id
                WHERE l.selling_club_id = :clubId
                ORDER BY l.status = 'OPEN' DESC, l.end_time DESC
                """.formatted(TOP_BID_ID), new MapSqlParameterSource("clubId", clubId),
                (rs, i) -> new OwnListing(rs.getInt("id"), rs.getString("player_name"), rs.getString("position"),
                        rs.getBigDecimal("starting_price"), rs.getBigDecimal("highest"), rs.getLong("bid_count"),
                        rs.getString("leading_club"), rs.getObject("end_time", LocalDateTime.class), rs.getString("status"),
                        rs.getString("cancelled_reason")));
    }

    /** Director dashboard: auctions where the club is currently the highest bidder. */
    public long leadingBids(Integer clubId) {
        Long n = jdbc.queryForObject("""
                SELECT COUNT(*) FROM transfer_listings l JOIN bids b ON b.id = %s
                WHERE l.status = 'OPEN' AND b.bidding_club_id = :clubId
                """.formatted(TOP_BID_ID), new MapSqlParameterSource("clubId", clubId), Long.class);
        return n == null ? 0 : n;
    }

    /** Director dashboard: OPEN auctions the club has bid on. */
    public long openBids(Integer clubId) {
        Long n = jdbc.queryForObject("""
                SELECT COUNT(DISTINCT l.id) FROM transfer_listings l JOIN bids b ON b.listing_id = l.id
                WHERE l.status = 'OPEN' AND b.bidding_club_id = :clubId
                """, new MapSqlParameterSource("clubId", clubId), Long.class);
        return n == null ? 0 : n;
    }

    // ================================================================== history

    public record HistoryRow(Integer id, LocalDate date, String playerName, String fromClub, String toClub, BigDecimal fee,
                             String agentName, BigDecimal commission, boolean auction) {
    }

    /** APPROVED transfers; season and club optional. */
    public List<HistoryRow> history(LocalDate from, LocalDate toExclusive, Integer clubId) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        StringBuilder where = new StringBuilder("t.status = 'APPROVED'");
        if (from != null) {
            where.append(" AND t.transfer_date >= :from AND t.transfer_date < :to");
            p.addValue("from", from).addValue("to", toExclusive);
        }
        if (clubId != null) {
            where.append(" AND (t.from_club_id = :clubId OR t.to_club_id = :clubId)");
            p.addValue("clubId", clubId);
        }
        return jdbc.query("""
                SELECT t.id, t.transfer_date, CONCAT(p.first_name, ' ', p.last_name) AS player_name,
                       fc.name AS from_club, tc.name AS to_club, t.fee, a.full_name AS agent_name,
                       t.agent_commission, t.listing_id IS NOT NULL AS auction
                FROM transfers t
                JOIN players p ON p.id = t.player_id
                LEFT JOIN clubs fc ON fc.id = t.from_club_id
                JOIN clubs tc ON tc.id = t.to_club_id
                LEFT JOIN agents a ON a.id = t.agent_id
                WHERE %s
                ORDER BY t.transfer_date DESC, t.id DESC
                """.formatted(where), p,
                (rs, i) -> new HistoryRow(rs.getInt("id"), rs.getObject("transfer_date", LocalDate.class),
                        rs.getString("player_name"), rs.getString("from_club"), rs.getString("to_club"),
                        rs.getBigDecimal("fee"), rs.getString("agent_name"), rs.getBigDecimal("agent_commission"),
                        rs.getBoolean("auction")));
    }
}
