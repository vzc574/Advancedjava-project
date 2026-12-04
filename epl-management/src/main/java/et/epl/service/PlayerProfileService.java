package et.epl.service;

import et.epl.dto.players.FormBar;
import et.epl.dto.players.PlayerCard;
import et.epl.dto.players.PlayerCompareDto;
import et.epl.dto.players.PlayerFilter;
import et.epl.dto.players.PlayerListPage;
import et.epl.dto.players.PlayerProfileDto;
import et.epl.dto.players.PlayerProfileForm;
import et.epl.dto.players.PlayerStatRows.CareerTotals;
import et.epl.dto.players.PlayerStatRows.SeasonLine;
import et.epl.entity.Player;
import et.epl.entity.enums.AuditAction;
import et.epl.repository.PlayerRepository;
import et.epl.repository.PlayerStatsQueries;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Public player pages (list, profile, compare) and the club-side profile editing (Stage 13).
 * Read methods are read-only transactions; the profile only ever exposes public football data
 * (see {@link PlayerProfileDto}). A player who is not public answers 404.
 */
@Service
@Transactional(readOnly = true)
public class PlayerProfileService {

    public static final int PAGE_SIZE = 24;
    public static final int BIO_MAX = 500;

    private final PlayerStatsService statsService;
    private final PlayerStatsQueries queries;
    private final PlayerRepository playerRepository;
    private final SettingsService settings;
    private final AuditService auditService;
    private final PublicCacheService publicCache;

    public PlayerProfileService(PlayerStatsService statsService, PlayerStatsQueries queries,
                                PlayerRepository playerRepository, SettingsService settings, AuditService auditService,
                                PublicCacheService publicCache) {
        this.statsService = statsService;
        this.queries = queries;
        this.playerRepository = playerRepository;
        this.settings = settings;
        this.auditService = auditService;
        this.publicCache = publicCache;
    }

    // ===================================================================== /players

    public PlayerListPage list(PlayerFilter f) {
        List<PlayerCard> all = statsService.cards(null);
        String q = f.getQ() == null ? "" : f.getQ().trim().toLowerCase(Locale.ROOT);
        List<PlayerCard> found = all.stream()
                .filter(c -> q.isEmpty() || c.name().toLowerCase(Locale.ROOT).contains(q))
                .filter(c -> f.getClub() == null || c.clubId() == f.getClub())
                .filter(c -> f.getPosition() == null || f.getPosition().isBlank() || f.getPosition().equals(c.position()))
                .filter(c -> f.getMinAge() == null || c.age() >= f.getMinAge())
                .filter(c -> f.getMaxAge() == null || c.age() <= f.getMaxAge())
                .filter(c -> f.getNationality() == null || f.getNationality().isBlank()
                        || f.getNationality().equalsIgnoreCase(c.nationality()))
                .filter(c -> f.getMinOverall() == null
                        || (c.overall() != null && c.overall().compareTo(f.getMinOverall()) >= 0))
                .sorted(sort(f.sortOrDefault()))
                .toList();
        int pages = Math.max(1, (found.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.min(Math.max(f.getPage(), 0), pages - 1);
        List<PlayerCard> cards = found.subList(page * PAGE_SIZE, Math.min(found.size(), (page + 1) * PAGE_SIZE));

        Map<Integer, String> clubs = new java.util.TreeMap<>();
        TreeSet<String> nationalities = new TreeSet<>();
        for (PlayerCard c : all) {
            clubs.put(c.clubId(), c.clubName());
            if (c.nationality() != null) {
                nationalities.add(c.nationality());
            }
        }
        List<PlayerListPage.Option> clubOptions = clubs.entrySet().stream()
                .map(e -> new PlayerListPage.Option(e.getKey(), e.getValue()))
                .sorted(Comparator.comparing(PlayerListPage.Option::name)).toList();
        return new PlayerListPage(List.copyOf(cards), page, pages, found.size(), clubOptions,
                List.copyOf(nationalities), List.of("GK", "DEF", "MID", "FWD"));
    }

    /** Highest first; no overall at the end; then name. */
    static Comparator<PlayerCard> sort(String key) {
        Comparator<PlayerCard> byName = Comparator.comparing(PlayerCard::lastName).thenComparing(PlayerCard::firstName)
                .thenComparingInt(PlayerCard::id);
        return switch (key) {
            case "goals" -> Comparator.comparingLong(PlayerCard::goals).reversed().thenComparing(byName);
            case "assists" -> Comparator.comparingLong(PlayerCard::assists).reversed().thenComparing(byName);
            case "appearances" -> Comparator.comparingLong(PlayerCard::appearances).reversed().thenComparing(byName);
            case "name" -> byName;
            default -> Comparator.comparing(PlayerCard::overall, Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(byName);
        };
    }

    // ===================================================================== /players/{id}

    public PlayerProfileDto profile(int playerId, String tabParam, String seasonParam) {
        PlayerCard card = statsService.publicCard(playerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String current = settings.currentSeason();
        String tab = tabParam != null && PlayerProfileDto.TABS.contains(tabParam) ? tabParam : "overview";
        List<String> seasons = new ArrayList<>(queries.seasonsOf(playerId));
        if (!seasons.contains(current)) {
            seasons.add(0, current);
        }
        String season = seasonParam != null && seasons.contains(seasonParam) ? seasonParam : current;
        var extra = queries.profileExtra(playerId);
        return switch (tab) {
            case "matches" -> new PlayerProfileDto(card, extra, current, tab, season, seasons, null, List.of(),
                    queries.matchLog(playerId, season), List.of(), null, List.of(), List.of(), List.of(), List.of());
            case "career" -> new PlayerProfileDto(card, extra, current, tab, season, seasons, null, List.of(), List.of(),
                    queries.careerBySeason(playerId), queries.careerTotals(playerId), queries.spells(playerId),
                    queries.transfers(playerId), List.of(), List.of());
            case "trophies" -> new PlayerProfileDto(card, extra, current, tab, season, seasons, null, List.of(),
                    List.of(), List.of(), null, List.of(), List.of(), queries.awardsOf(playerId),
                    queries.trophiesWhileAtClub(playerId));
            default -> new PlayerProfileDto(card, extra, current, tab, season, seasons,
                    queries.seasonLine(playerId, current), FormBar.of(queries.form(playerId)), List.of(), List.of(),
                    null, List.of(), List.of(), List.of(), List.of());
        };
    }

    /** The card of the logged-in player for the dashboard (also when the profile is not public yet). */
    public PlayerCard myCard(Integer playerId) {
        return playerId == null ? null : statsService.anyCard(playerId).orElse(null);
    }

    /** True when /players/{id} is visible (the dashboard link). */
    public boolean isPublic(Integer playerId) {
        return playerId != null && statsService.publicCard(playerId).isPresent();
    }

    // ===================================================================== /players/compare

    public PlayerCompareDto compare(Integer a, Integer b) {
        String current = settings.currentSeason();
        List<PlayerCard> choices = statsService.cards(null).stream()
                .sorted(Comparator.comparing(PlayerCard::lastName).thenComparing(PlayerCard::firstName)).toList();
        PlayerCompareDto.Side sa = a == null ? null : side(a, current);
        PlayerCompareDto.Side sb = b == null ? null : side(b, current);
        List<PlayerCompareDto.Row> seasonRows = new ArrayList<>();
        List<PlayerCompareDto.Row> careerRows = new ArrayList<>();
        if (sa != null && sb != null) {
            SeasonLine x = sa.season();
            SeasonLine y = sb.season();
            seasonRows.add(row("players.stat.overall", sa.card().overall(), sb.card().overall(), true));
            seasonRows.add(row("players.stat.appearances", x.appearances(), y.appearances(), true));
            seasonRows.add(row("players.stat.minutes", x.minutes(), y.minutes(), true));
            seasonRows.add(row("players.stat.goals", x.goals(), y.goals(), true));
            seasonRows.add(row("players.stat.assists", x.assists(), y.assists(), true));
            seasonRows.add(row("players.stat.cleanSheets", x.cleanSheets(), y.cleanSheets(), true));
            seasonRows.add(row("players.stat.yellow", x.yellowCards(), y.yellowCards(), false));
            seasonRows.add(row("players.stat.red", x.redCards(), y.redCards(), false));
            seasonRows.add(row("players.stat.avgRating", x.averageRating(), y.averageRating(), true));
            CareerTotals cx = sa.career();
            CareerTotals cy = sb.career();
            careerRows.add(row("players.stat.seasons", cx.seasons(), cy.seasons(), true));
            careerRows.add(row("players.stat.appearances", cx.appearances(), cy.appearances(), true));
            careerRows.add(row("players.stat.goals", cx.goals(), cy.goals(), true));
            careerRows.add(row("players.stat.assists", cx.assists(), cy.assists(), true));
            careerRows.add(row("players.stat.cleanSheets", cx.cleanSheets(), cy.cleanSheets(), true));
            careerRows.add(row("players.stat.yellow", cx.yellowCards(), cy.yellowCards(), false));
            careerRows.add(row("players.stat.red", cx.redCards(), cy.redCards(), false));
            careerRows.add(row("players.stat.avgRating", cx.averageRating(), cy.averageRating(), true));
        }
        return new PlayerCompareDto(sa, sb, seasonRows, careerRows, choices, current);
    }

    private PlayerCompareDto.Side side(int id, String season) {
        PlayerCard card = statsService.publicCard(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return new PlayerCompareDto.Side(card, queries.seasonLine(id, season), queries.careerTotals(id),
                FormBar.of(queries.form(id)));
    }

    /** better: 1 when a is better, 2 when b is better, 0 when equal or one value is missing. */
    static PlayerCompareDto.Row row(String key, Object a, Object b, boolean higherIsBetter) {
        int better = 0;
        if (a != null && b != null) {
            int cmp = new BigDecimal(a.toString()).compareTo(new BigDecimal(b.toString()));
            if (cmp != 0) {
                better = (cmp > 0) == higherIsBetter ? 1 : 2;
            }
        }
        // the overall rating keeps its one decimal (as on the card); other averages show two
        int scale = "players.stat.overall".equals(key) ? 1 : 2;
        Function<Object, String> show = v -> v == null ? "-" : v instanceof BigDecimal d
                ? d.setScale(scale, java.math.RoundingMode.HALF_UP).toPlainString() : v.toString();
        return new PlayerCompareDto.Row(key, show.apply(a), show.apply(b), better);
    }

    // ===================================================================== club-side editing

    /** The player of the club (403 for another club's player). */
    public Player clubPlayer(Integer clubId, int playerId) {
        Player p = playerRepository.findWithClubById(playerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (clubId == null || p.getClub() == null || !clubId.equals(p.getClub().getId())) {
            throw new AccessDeniedException("Player " + playerId + " is not in club " + clubId);
        }
        return p;
    }

    public PlayerProfileForm form(Player p) {
        PlayerProfileForm f = new PlayerProfileForm();
        f.setHeightCm(p.getHeightCm());
        f.setWeightKg(p.getWeightKg());
        f.setPreferredFoot(p.getPreferredFoot());
        f.setBio(p.getBio());
        return f;
    }

    /** Saves height, weight, foot and bio of an own-club player; audited with old and new values. */
    @Transactional
    public Player updateProfile(Integer clubId, int playerId, PlayerProfileForm form, Integer userId, String ip) {
        Player p = clubPlayer(clubId, playerId);
        String bio = cleanBio(form.getBio());
        Map<String, Object> before = values(p.getHeightCm(), p.getWeightKg(), p.getPreferredFoot(), p.getBio());
        Map<String, Object> after = values(form.getHeightCm(), form.getWeightKg(), form.getPreferredFoot(), bio);
        if (before.equals(after)) {
            return p;
        }
        p.setHeightCm(form.getHeightCm());
        p.setWeightKg(form.getWeightKg());
        p.setPreferredFoot(form.getPreferredFoot());
        p.setBio(bio);
        playerRepository.save(p);
        Map<String, Object> oldChanged = new LinkedHashMap<>();
        Map<String, Object> newChanged = new LinkedHashMap<>();
        before.forEach((k, v) -> {
            if (!Objects.equals(v, after.get(k))) {
                oldChanged.put(k, v);
                newChanged.put(k, after.get(k));
            }
        });
        newChanged.put("player", p.getFirstName() + " " + p.getLastName());
        auditService.log(userId, AuditAction.UPDATE, "players", p.getId(), AuditJson.of(oldChanged),
                AuditJson.of(newChanged), ip);
        afterCommit(publicCache::evictPlayers);
        return p;
    }

    /** Plain text: control characters removed (line breaks kept), trimmed, empty → null, max 500. */
    static String cleanBio(String bio) {
        if (bio == null) {
            return null;
        }
        String s = bio.replace("\r\n", "\n").replaceAll("[\\p{Cntrl}&&[^\n]]", "").trim();
        if (s.isEmpty()) {
            return null;
        }
        if (s.length() > BIO_MAX) {
            throw new BusinessRuleException(Msg.t("validation.profile.bio"));
        }
        return s;
    }

    private static Map<String, Object> values(Integer height, Integer weight, Object foot, String bio) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("heightCm", height);
        m.put("weightKg", weight);
        m.put("preferredFoot", foot == null ? null : foot.toString());
        m.put("bio", bio);
        return m;
    }

    private static void afterCommit(Runnable r) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    r.run();
                }
            });
        } else {
            r.run();
        }
    }
}
