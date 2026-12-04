package et.epl.config;

import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Simple in-memory cache for the public pages (league table, top scorers, transparency).
 * The entries are cleared every 5 minutes by PublicCacheService, and at once when results or news change.
 */
@Configuration
@EnableCaching
public class CacheConfig {

    public static final String STANDINGS = "standings";
    public static final String TOP_SCORERS = "topScorers";
    public static final String TRANSPARENCY = "transparency";
    /** Stage 13: every public player card of a season (players list, club squads, compare picker). */
    public static final String PLAYER_CARDS = "playerCards";
    /** Stage 13: the tables of /stats per season. */
    public static final String STATS_HUB = "statsHub";

    @Bean
    public CacheManager cacheManager() {
        return new ConcurrentMapCacheManager(STANDINGS, TOP_SCORERS, TRANSPARENCY, PLAYER_CARDS, STATS_HUB);
    }
}
