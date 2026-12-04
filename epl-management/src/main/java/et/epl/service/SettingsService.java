package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.entity.SystemSetting;
import et.epl.entity.enums.AuditAction;
import et.epl.repository.SystemSettingRepository;
import et.epl.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The editable system settings (table system_settings, page admin/settings), cached in memory and refreshed on save.
 * <p>
 * The SEASON (current season, first and last day) comes from here, not from application.properties:
 * app.current-season / app.season-start / app.season-end are only the values written on the very first start
 * (when a key is missing in the table).
 */
@Service
public class SettingsService {

    private static final Logger log = LoggerFactory.getLogger(SettingsService.class);

    public static final String APP_NAME = "app.name";
    public static final String LEAGUE_NAME = "league.name";
    public static final String LEAGUE_SHORT_NAME = "league.short_name";
    public static final String LEAGUE_LOGO_URL = "league.logo_url";
    public static final String FAVICON_URL = "favicon_url";
    public static final String FOOTER_TEXT = "footer_text";
    public static final String CONTACT_EMAIL = "contact_email";
    public static final String CONTACT_PHONE = "contact_phone";
    public static final String CURRENT_SEASON = "current_season";
    public static final String SEASON_START = "season_start";
    public static final String SEASON_END = "season_end";
    /** Stage 13: minimum appearances for the "best average rating" table of /stats. */
    public static final String STATS_MIN_APPEARANCES = "stats_min_appearances";

    /** Every key, in the order of the settings page. */
    public static final List<String> KEYS = List.of(APP_NAME, LEAGUE_NAME, LEAGUE_SHORT_NAME, LEAGUE_LOGO_URL, FAVICON_URL,
            FOOTER_TEXT, CONTACT_EMAIL, CONTACT_PHONE, CURRENT_SEASON, SEASON_START, SEASON_END, STATS_MIN_APPEARANCES);

    private final SystemSettingRepository repository;
    private final UserRepository userRepository;
    private final AuditService auditService;
    private final Map<String, String> defaults;

    /** The cache: replaced as a whole (never changed in place), so readers never see half an update. */
    private volatile Map<String, String> cache;

    @Autowired
    public SettingsService(SystemSettingRepository repository, UserRepository userRepository, AuditService auditService,
                           AppProperties app) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.auditService = auditService;
        this.defaults = defaults(app.currentSeason(), app.seasonStart(), app.seasonEnd());
    }

    /** Fixed settings without a database (unit tests). */
    private SettingsService(Map<String, String> values) {
        this.repository = null;
        this.userRepository = null;
        this.auditService = null;
        this.defaults = values;
        this.cache = Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    /** For unit tests: the default settings with this season. */
    public static SettingsService fixed(String season, LocalDate start, LocalDate end) {
        return new SettingsService(defaults(season, start, end));
    }

    static Map<String, String> defaults(String season, LocalDate start, LocalDate end) {
        Map<String, String> d = new LinkedHashMap<>();
        d.put(APP_NAME, "EPL Manager");
        d.put(LEAGUE_NAME, "Ethiopian Premier League");
        d.put(LEAGUE_SHORT_NAME, "EPL");
        d.put(LEAGUE_LOGO_URL, null);
        d.put(FAVICON_URL, null);
        d.put(FOOTER_TEXT, "© " + start.getYear() + " Ethiopian Premier League Management System");
        d.put(CONTACT_EMAIL, null);
        d.put(CONTACT_PHONE, null);
        d.put(CURRENT_SEASON, season);
        d.put(SEASON_START, start.toString());
        d.put(SEASON_END, end.toString());
        d.put(STATS_MIN_APPEARANCES, "5");
        return d;
    }

    // ===================================================================== reading

    /** All settings (key -> value, value may be null). */
    public Map<String, String> all() {
        Map<String, String> c = cache;
        if (c == null) {
            synchronized (this) {
                if (cache == null) {
                    reload();
                }
                c = cache;
            }
        }
        return c;
    }

    public String get(String key) {
        return all().get(key);
    }

    private String getOr(String key, String fallback) {
        String v = get(key);
        return v == null || v.isBlank() ? fallback : v;
    }

    public String appName() {
        return getOr(APP_NAME, "EPL Manager");
    }

    public String leagueName() {
        return getOr(LEAGUE_NAME, "Ethiopian Premier League");
    }

    public String currentSeason() {
        return get(CURRENT_SEASON);
    }

    /** Minimum appearances for the best-rating table (default 5). */
    public int statsMinAppearances() {
        try {
            return Integer.parseInt(getOr(STATS_MIN_APPEARANCES, "5"));
        } catch (NumberFormatException e) {
            return 5;
        }
    }

    public LocalDate seasonStart() {
        return LocalDate.parse(get(SEASON_START));
    }

    public LocalDate seasonEnd() {
        return LocalDate.parse(get(SEASON_END));
    }

    /** True if the text looks like a season, e.g. "2026/27". */
    public static boolean isSeason(String text) {
        return text != null && text.matches("\\d{4}/\\d{2}");
    }

    /** The season a date belongs to, e.g. 2026-12-02 -> "2026/27" (a season starts on the season start's day and month). */
    public String seasonOf(LocalDate date) {
        LocalDate startThisYear = seasonStart().withYear(date.getYear());
        int startYear = date.isBefore(startThisYear) ? date.getYear() - 1 : date.getYear();
        return startYear + "/" + String.format("%02d", (startYear + 1) % 100);
    }

    /** First day of a season, e.g. "2025/26" -> 2025-09-01 (same month and day as the current season's start). */
    public LocalDate startOf(String season) {
        int year = Integer.parseInt(season.substring(0, 4));
        LocalDate start = seasonStart();
        return start.withYear(year + (start.getYear() - Integer.parseInt(currentSeason().substring(0, 4))));
    }

    /** First day AFTER a season (the day after its last day), for "date < end" queries. */
    public LocalDate endExclusiveOf(String season) {
        int year = Integer.parseInt(season.substring(0, 4));
        LocalDate end = seasonEnd();
        int offset = end.getYear() - Integer.parseInt(currentSeason().substring(0, 4));
        return end.withYear(year + offset).plusDays(1);
    }

    /** "2026/27" -> "2027/28" */
    public static String nextSeason(String season) {
        int y = Integer.parseInt(season.substring(0, 4)) + 1;
        return y + "/" + String.format("%02d", (y + 1) % 100);
    }

    // ===================================================================== writing

    /**
     * Saves the changed values (only keys of KEYS), audits each change (old and new value) and refreshes the cache.
     * Returns the keys that changed.
     */
    @Transactional
    public List<String> save(Map<String, String> values, Integer userId, String ip) {
        Map<String, String> clean = new LinkedHashMap<>(all());
        values.forEach((k, v) -> {
            if (!KEYS.contains(k)) {
                throw new IllegalArgumentException("Unknown setting " + k);
            }
            clean.put(k, v == null || v.isBlank() ? null : v.trim());
        });
        validate(clean);
        List<String> changed = new java.util.ArrayList<>();
        for (String key : KEYS) {
            String old = all().get(key);
            String now = clean.get(key);
            if (Objects.equals(old, now)) {
                continue;
            }
            SystemSetting s = repository.findById(key).orElseGet(() -> new SystemSetting(key, null));
            s.setValue(now);
            s.setUpdatedBy(userRepository.getReferenceById(userId));
            repository.save(s);
            auditService.log(userId, AuditAction.UPDATE, "system_settings", null, AuditJson.of("key", key, "value", old),
                    AuditJson.of("key", key, "value", now), ip);
            changed.add(key);
        }
        repository.flush();
        reload();
        return changed;
    }

    /** Season format, dates and order; the season start must be in the season's first year. */
    static void validate(Map<String, String> v) {
        String season = v.get(CURRENT_SEASON);
        if (!isSeason(season)) {
            throw new BusinessRuleException(Msg.t("error.settings.season"));
        }
        int first = Integer.parseInt(season.substring(0, 4));
        if (Integer.parseInt(season.substring(5)) != (first + 1) % 100) {
            throw new BusinessRuleException(Msg.t("error.settings.seasonYears", season));
        }
        LocalDate start;
        LocalDate end;
        try {
            start = LocalDate.parse(v.get(SEASON_START));
            end = LocalDate.parse(v.get(SEASON_END));
        } catch (DateTimeParseException | NullPointerException e) {
            throw new BusinessRuleException(Msg.t("error.settings.dates"));
        }
        if (start.getYear() != first) {
            throw new BusinessRuleException(Msg.t("error.settings.startYear", season, String.valueOf(first)));
        }
        if (!end.isAfter(start) || end.isAfter(start.plusYears(1))) {
            throw new BusinessRuleException(Msg.t("error.settings.endAfterStart"));
        }
        if (v.get(APP_NAME) == null || v.get(LEAGUE_NAME) == null) {
            throw new BusinessRuleException(Msg.t("error.settings.namesRequired"));
        }
        String min = v.get(STATS_MIN_APPEARANCES);
        if (min != null && (!min.matches("\\d{1,2}") || Integer.parseInt(min) < 1 || Integer.parseInt(min) > 38)) {
            throw new BusinessRuleException(Msg.t("error.settings.minAppearances"));
        }
        String email = v.get(CONTACT_EMAIL);
        if (email != null && !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new BusinessRuleException(Msg.t("error.settings.email"));
        }
    }

    /** Reads the table; a missing key is written with its default (first start). */
    @Transactional
    public synchronized void reload() {
        Map<String, String> fresh = new LinkedHashMap<>();
        Map<String, SystemSetting> stored = new LinkedHashMap<>();
        repository.findAll().forEach(s -> stored.put(s.getKey(), s));
        for (String key : KEYS) {
            SystemSetting s = stored.get(key);
            if (s == null) {
                s = repository.save(new SystemSetting(key, defaults.get(key)));
                log.info("Setting {} created with its default value", key);
            }
            fresh.put(key, s.getValue());
        }
        cache = Collections.unmodifiableMap(fresh);
    }
}
