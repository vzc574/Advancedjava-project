package et.epl.service;

import et.epl.dto.players.ClubTrophyForm;
import et.epl.dto.players.PlayerStatRows.AwardLine;
import et.epl.dto.players.PlayerStatRows.TrophyWin;
import et.epl.dto.players.TrophyForm;
import et.epl.entity.Club;
import et.epl.entity.ClubTrophy;
import et.epl.entity.Trophy;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.TrophyType;
import et.epl.repository.ClubRepository;
import et.epl.repository.ClubTrophyRepository;
import et.epl.repository.PlayerStatsQueries;
import et.epl.repository.TrophyRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Trophies (admin/trophies) and the public /trophies page. A trophy has at most ONE winner per season
 * (UNIQUE trophy_id + season in MySQL). Every change is written to the audit log.
 */
@Service
@Transactional(readOnly = true)
public class TrophyService {

    private final TrophyRepository trophyRepository;
    private final ClubTrophyRepository clubTrophyRepository;
    private final ClubRepository clubRepository;
    private final PlayerStatsQueries queries;
    private final AuditService auditService;
    private final PublicCacheService publicCache;

    public TrophyService(TrophyRepository trophyRepository, ClubTrophyRepository clubTrophyRepository,
                         ClubRepository clubRepository, PlayerStatsQueries queries, AuditService auditService,
                         PublicCacheService publicCache) {
        this.trophyRepository = trophyRepository;
        this.clubTrophyRepository = clubTrophyRepository;
        this.clubRepository = clubRepository;
        this.queries = queries;
        this.auditService = auditService;
        this.publicCache = publicCache;
    }

    /** One trophy with its winners, newest season first. */
    public record TrophyCabinet(int trophyId, String name, String type, String description, List<TrophyWin> winners) {
    }

    /** The awards of one season. */
    public record SeasonAwards(String season, List<AwardLine> awards) {
    }

    /** Public /trophies: every trophy with its winners, and the awards per season. */
    public record TrophiesPage(List<TrophyCabinet> trophies, List<SeasonAwards> awards) {
    }

    public TrophiesPage page() {
        Map<Integer, List<TrophyWin>> wins = new LinkedHashMap<>();
        for (TrophyWin w : queries.allTrophyWins()) {
            wins.computeIfAbsent(w.trophyId(), k -> new ArrayList<>()).add(w);
        }
        List<TrophyCabinet> trophies = trophyRepository.findAll(org.springframework.data.domain.Sort.by("name")).stream()
                .map(t -> new TrophyCabinet(t.getId(), t.getName(), t.getType().name(), t.getDescription(),
                        wins.getOrDefault(t.getId(), List.of()))).toList();
        Map<String, List<AwardLine>> bySeason = new TreeMap<>(java.util.Comparator.reverseOrder());
        for (AwardLine a : queries.allAwards()) {
            bySeason.computeIfAbsent(a.season(), k -> new ArrayList<>()).add(a);
        }
        List<SeasonAwards> awards = bySeason.entrySet().stream().map(e -> new SeasonAwards(e.getKey(), e.getValue())).toList();
        return new TrophiesPage(trophies, awards);
    }

    /** The trophy cabinet of a club: one line per trophy with the seasons it was won. */
    public List<TrophyCabinet> cabinet(int clubId) {
        Map<Integer, TrophyCabinet> byTrophy = new LinkedHashMap<>();
        for (TrophyWin w : queries.clubTrophyWins(clubId)) {
            byTrophy.computeIfAbsent(w.trophyId(), k -> new TrophyCabinet(w.trophyId(), w.trophyName(), w.trophyType(),
                    null, new ArrayList<>())).winners().add(w);
        }
        return List.copyOf(byTrophy.values());
    }

    public List<Trophy> trophies() {
        return trophyRepository.findAll(org.springframework.data.domain.Sort.by("name"));
    }

    public List<TrophyWin> wins() {
        return queries.allTrophyWins();
    }

    /** The LEAGUE trophy (for the champion suggestion), or null. */
    public Trophy leagueTrophy() {
        return trophyRepository.findByType(TrophyType.LEAGUE).stream().findFirst().orElse(null);
    }

    public TrophyForm form(Integer id) {
        TrophyForm f = new TrophyForm();
        if (id != null) {
            Trophy t = trophy(id);
            f.setId(t.getId());
            f.setName(t.getName());
            f.setType(t.getType());
            f.setDescription(t.getDescription());
        }
        return f;
    }

    @Transactional
    public Trophy save(TrophyForm form, Integer adminId, String ip) {
        String name = form.getName().trim();
        trophyRepository.findByName(name).filter(t -> !t.getId().equals(form.getId())).ifPresent(t -> {
            throw new BusinessRuleException(Msg.t("error.trophy.nameUsed", name));
        });
        boolean create = form.getId() == null;
        Trophy t = create ? new Trophy() : trophy(form.getId());
        String old = create ? null : AuditJson.of("name", t.getName(), "type", t.getType(), "description", t.getDescription());
        t.setName(name);
        t.setType(form.getType());
        t.setDescription(form.getDescription() == null || form.getDescription().isBlank() ? null : form.getDescription().trim());
        trophyRepository.save(t);
        auditService.log(adminId, create ? AuditAction.CREATE : AuditAction.UPDATE, "trophies", t.getId(), old,
                AuditJson.of("name", t.getName(), "type", t.getType(), "description", t.getDescription()), ip);
        return t;
    }

    /** A club won the trophy in the season (one winner per trophy and season). */
    @Transactional
    public ClubTrophy assign(ClubTrophyForm form, Integer adminId, String ip) {
        if (!SettingsService.isSeason(form.getSeason()) || !consecutive(form.getSeason())) {
            throw new BusinessRuleException(Msg.t("error.settings.season"));
        }
        Trophy trophy = trophy(form.getTrophyId());
        Club club = clubRepository.findById(form.getClubId())
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.adminClub.clubNotFound")));
        clubTrophyRepository.findByTrophyIdAndSeason(trophy.getId(), form.getSeason()).ifPresent(ct -> {
            throw new BusinessRuleException(Msg.t("error.trophy.alreadyWon", trophy.getName(), form.getSeason(),
                    ct.getClub().getName()));
        });
        ClubTrophy ct = new ClubTrophy();
        ct.setTrophy(trophy);
        ct.setClub(club);
        ct.setSeason(form.getSeason());
        try {
            clubTrophyRepository.saveAndFlush(ct);
        } catch (DataIntegrityViolationException e) {
            // two admins at the same moment: the UNIQUE key decides
            throw new BusinessRuleException(Msg.t("error.trophy.alreadyWon", trophy.getName(), form.getSeason(), "-"));
        }
        auditService.log(adminId, AuditAction.CREATE, "club_trophies", ct.getId(), null,
                AuditJson.of("trophy", trophy.getName(), "club", club.getName(), "season", ct.getSeason()), ip);
        publicCache.evictAll();
        return ct;
    }

    /** Removes a wrongly assigned trophy; the reason is kept in the audit log. */
    @Transactional
    public void remove(Integer clubTrophyId, String reason, Integer adminId, String ip) {
        if (reason == null || reason.trim().length() < 5) {
            throw new BusinessRuleException(Msg.t("error.reasonRequired"));
        }
        ClubTrophy ct = clubTrophyRepository.findById(clubTrophyId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.trophy.notFound")));
        String old = AuditJson.of("trophy", ct.getTrophy().getName(), "club", ct.getClub().getName(), "season", ct.getSeason());
        clubTrophyRepository.delete(ct);
        auditService.log(adminId, AuditAction.DELETE, "club_trophies", clubTrophyId, old,
                AuditJson.of("reason", reason.trim()), ip);
        publicCache.evictAll();
    }

    private Trophy trophy(Integer id) {
        return trophyRepository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.trophy.notFound")));
    }

    static boolean consecutive(String season) {
        int first = Integer.parseInt(season.substring(0, 4));
        return Integer.parseInt(season.substring(5)) == (first + 1) % 100;
    }
}
