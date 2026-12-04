package et.epl.service;

import et.epl.dto.players.AwardForm;
import et.epl.dto.players.PlayerStatRows.AwardLine;
import et.epl.entity.Club;
import et.epl.entity.Player;
import et.epl.entity.PlayerAward;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.AwardType;
import et.epl.repository.ClubRepository;
import et.epl.repository.PlayerAwardRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.PlayerStatsQueries;
import et.epl.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * Player awards (admin/awards). The club of the award is the club the player played for in that season
 * (last match of the season), or the current club when the player has no match in it.
 * Every give / remove is audited; removing needs a reason.
 */
@Service
@Transactional(readOnly = true)
public class AwardService {

    private final PlayerAwardRepository awardRepository;
    private final PlayerRepository playerRepository;
    private final ClubRepository clubRepository;
    private final UserRepository userRepository;
    private final PlayerStatsQueries queries;
    private final SettingsService settings;
    private final AuditService auditService;
    private final PublicCacheService publicCache;

    public AwardService(PlayerAwardRepository awardRepository, PlayerRepository playerRepository,
                        ClubRepository clubRepository, UserRepository userRepository, PlayerStatsQueries queries,
                        SettingsService settings, AuditService auditService, PublicCacheService publicCache) {
        this.awardRepository = awardRepository;
        this.playerRepository = playerRepository;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.queries = queries;
        this.settings = settings;
        this.auditService = auditService;
        this.publicCache = publicCache;
    }

    public List<AwardLine> all() {
        return queries.allAwards();
    }

    @Transactional
    public PlayerAward give(AwardForm form, Integer adminId, String ip) {
        if (!SettingsService.isSeason(form.getSeason()) || !TrophyService.consecutive(form.getSeason())) {
            throw new BusinessRuleException(Msg.t("error.settings.season"));
        }
        boolean monthly = form.getAward() == AwardType.PLAYER_OF_THE_MONTH;
        if (monthly && form.getMonth() == null) {
            throw new BusinessRuleException(Msg.t("error.award.monthRequired"));
        }
        Integer month = monthly ? form.getMonth() : null;
        Player player = playerRepository.findWithClubById(form.getPlayerId())
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.player.notFound")));
        boolean duplicate = awardRepository.findByAwardAndSeason(form.getAward(), form.getSeason()).stream()
                .anyMatch(a -> a.getPlayer().getId().equals(player.getId()) && Objects.equals(a.getMonth(), month));
        if (duplicate) {
            throw new BusinessRuleException(Msg.t("error.award.duplicate"));
        }
        Club club = clubOf(player, form.getSeason());
        PlayerAward a = new PlayerAward();
        a.setPlayer(player);
        a.setAward(form.getAward());
        a.setSeason(form.getSeason());
        a.setMonth(month);
        a.setClub(club);
        a.setGivenBy(userRepository.getReferenceById(adminId));
        awardRepository.save(a);
        auditService.log(adminId, AuditAction.CREATE, "player_awards", a.getId(), null,
                AuditJson.of("award", a.getAward(), "season", a.getSeason(), "month", month,
                        "player", player.getFirstName() + " " + player.getLastName(), "club", club.getName()), ip);
        publicCache.evictAll();
        return a;
    }

    /** Removes a wrongly given award; the reason is kept in the audit log. */
    @Transactional
    public void remove(Integer awardId, String reason, Integer adminId, String ip) {
        if (reason == null || reason.trim().length() < 5) {
            throw new BusinessRuleException(Msg.t("error.reasonRequired"));
        }
        PlayerAward a = awardRepository.findById(awardId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.award.notFound")));
        String old = AuditJson.of("award", a.getAward(), "season", a.getSeason(), "month", a.getMonth(),
                "player", a.getPlayer().getFirstName() + " " + a.getPlayer().getLastName(), "club", a.getClub().getName());
        awardRepository.delete(a);
        auditService.log(adminId, AuditAction.DELETE, "player_awards", awardId, old, AuditJson.of("reason", reason.trim()), ip);
        publicCache.evictAll();
    }

    /** The club of the player's last match in the season, else the current club. */
    private Club clubOf(Player player, String season) {
        Integer clubId = queries.seasonTotals(season, settings.startOf(season)).stream()
                .filter(t -> t.playerId() == player.getId()).map(t -> t.clubId()).findFirst()
                .orElse(player.getClub() == null ? null : player.getClub().getId());
        if (clubId == null) {
            throw new BusinessRuleException(Msg.t("error.award.noClub"));
        }
        return clubRepository.getReferenceById(clubId);
    }
}
