package et.epl.service;

import et.epl.config.CacheConfig;
import et.epl.dto.players.PlayerCard;
import et.epl.dto.players.PlayerStatRows.CardRow;
import et.epl.repository.PlayerStatsQueries;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Player cards with the overall rating. All public cards of a season come from ONE query and are cached
 * ({@link CacheConfig#PLAYER_CARDS}, cleared when a match result is saved or edited, a photo / profile changes,
 * and every 5 minutes).
 */
@Service
@Transactional(readOnly = true)
public class PlayerStatsService {

    private final PlayerStatsQueries queries;
    private final OverallRatingCalculator calculator;
    private final SettingsService settings;

    public PlayerStatsService(PlayerStatsQueries queries, OverallRatingCalculator calculator, SettingsService settings) {
        this.queries = queries;
        this.calculator = calculator;
        this.settings = settings;
    }

    /** Every public player of the season (the current season when null). */
    @Cacheable(cacheNames = CacheConfig.PLAYER_CARDS, key = "#season == null ? 'current' : #season")
    public List<PlayerCard> cards(String season) {
        String s = season == null ? settings.currentSeason() : season;
        return queries.publicCards(s).stream().map(this::toCard).toList();
    }

    /** One public player of the current season, or empty when the player has no public profile. */
    public Optional<PlayerCard> publicCard(int playerId) {
        return queries.publicCard(playerId, settings.currentSeason()).map(this::toCard);
    }

    /** The card of any player (the player's own dashboard shows it even before the profile is public). */
    public Optional<PlayerCard> anyCard(int playerId) {
        return queries.anyCard(playerId, settings.currentSeason()).map(this::toCard);
    }

    public PlayerCard toCard(CardRow r) {
        BigDecimal overall = calculator.overall(r.formAverage(), r.seasonAverage(), r.careerAverage(), r.ratedMatches());
        return new PlayerCard(r.id(), r.firstName(), r.lastName(), r.position(), r.shirtNumber(), r.clubId(),
                r.clubName(), r.clubLogo(), r.nationality(), r.age(), r.photoUrl(), "ACTIVE".equals(r.status()),
                r.appearances(), r.goals(), r.assists(), r.cleanSheets(), r.saves(), r.seasonAverage(), overall,
                calculator.tier(overall), r.ratedMatches());
    }
}
