package et.epl.service;

import et.epl.config.CacheConfig;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Clears the public page caches.
 * - every 5 minutes automatically (so cached numbers are at most 5 minutes old)
 * - evictResults(): call it after match results are entered (Stage 11); also clears the player cards and /stats (Stage 13)
 * - evictAll(): called when news is published or changed
 */
@Service
public class PublicCacheService {

    private final CacheManager cacheManager;

    public PublicCacheService(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    /** League table and top scorers (and transparency, whose totals depend on the same season data). */
    public void evictResults() {
        clear(CacheConfig.STANDINGS);
        clear(CacheConfig.TOP_SCORERS);
        clear(CacheConfig.TRANSPARENCY);
        clear(CacheConfig.PLAYER_CARDS);
        clear(CacheConfig.STATS_HUB);
    }

    /** Stage 13: player cards (photo, bio, height ... changed). */
    public void evictPlayers() {
        clear(CacheConfig.PLAYER_CARDS);
    }

    public void evictAll() {
        for (String name : cacheManager.getCacheNames()) {
            clear(name);
        }
    }

    @Scheduled(fixedRate = 5 * 60 * 1000, initialDelay = 5 * 60 * 1000)
    public void expireEveryFiveMinutes() {
        evictAll();
    }

    private void clear(String name) {
        Cache cache = cacheManager.getCache(name);
        if (cache != null) {
            cache.clear();
        }
    }
}
