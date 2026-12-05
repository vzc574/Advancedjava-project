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
    /** Stage 15A anti-scalping limits: seats per ticket order, seats per phone number and fixture. */
    public static final String TICKET_MAX_PER_ORDER = "ticket_max_per_order";
    public static final String TICKET_MAX_PER_PHONE = "ticket_max_per_phone";

    /** Stage 16A referee rules (edited on admin/referees). */
    public static final String REFEREE_HOME_CITY_RULE = "referee_home_city_rule";
    public static final String REFEREE_REST_DAYS = "referee_rest_days";
    public static final String REFEREE_MAX_SAME_CLUB = "referee_max_same_club";
    public static final String REFEREE_PUBLISH_HOURS = "referee_publish_hours";
    public static final String REFEREE_RATINGS_VISIBLE = "referee_ratings_visible";
    /** Fee keys: referee_fee_{grade}_{main|assistant|fourth}, e.g. referee_fee_national_a_main. */
    public static final List<String> REFEREE_FEE_KEYS = feeKeys();

    /** Stage 16B medical rules (edited on admin/medical). */
    public static final String MEDICAL_CHECKUP_MONTHS = "medical_checkup_months";
    public static final String MEDICAL_CHECKUP_MIN_PERCENT = "medical_checkup_min_percent";
    public static final String MEDICAL_RETENTION_YEARS = "medical_retention_years";
    public static final List<String> MEDICAL_KEYS = List.of(MEDICAL_CHECKUP_MONTHS, MEDICAL_CHECKUP_MIN_PERCENT,
            MEDICAL_RETENTION_YEARS);

    /** Stage 17A academy rules (edited on admin/academy). */
    public static final String ACADEMY_MIN_PRO_AGE = "academy_min_pro_age";
    public static final String ACADEMY_COMP_MAX_AGE = "academy_comp_max_age";
    public static final String ACADEMY_COMP_PERCENT = "academy_comp_percent";
    public static final String ACADEMY_MIN_TEAMS = "academy_min_teams";

    /** The referee keys (admin/referees form), in page order. */
    public static final List<String> REFEREE_KEYS = refereeKeys();

    /** Every key, in the order of the settings page. */
    public static final List<String> KEYS = allKeys();

    private static List<String> feeKeys() {
        List<String> keys = new java.util.ArrayList<>();
        for (String grade : List.of("fifa", "national_a", "national_b", "regional")) {
            for (String role : List.of("main", "assistant", "fourth")) {
                keys.add("referee_fee_" + grade + "_" + role);
            }
        }
        return List.copyOf(keys);
    }

    private static List<String> refereeKeys() {
        List<String> keys = new java.util.ArrayList<>(List.of(REFEREE_HOME_CITY_RULE, REFEREE_REST_DAYS, REFEREE_MAX_SAME_CLUB,
                REFEREE_PUBLISH_HOURS, REFEREE_RATINGS_VISIBLE));
        keys.addAll(REFEREE_FEE_KEYS);
        return List.copyOf(keys);
    }

    private static List<String> allKeys() {
        List<String> keys = new java.util.ArrayList<>(List.of(APP_NAME, LEAGUE_NAME, LEAGUE_SHORT_NAME, LEAGUE_LOGO_URL,
                FAVICON_URL, FOOTER_TEXT, CONTACT_EMAIL, CONTACT_PHONE, CURRENT_SEASON, SEASON_START, SEASON_END,
                STATS_MIN_APPEARANCES, TICKET_MAX_PER_ORDER, TICKET_MAX_PER_PHONE));
        keys.addAll(refereeKeys());
        keys.addAll(List.of("medical_checkup_months", "medical_checkup_min_percent", "medical_retention_years"));
        keys.addAll(List.of("academy_min_pro_age", "academy_comp_max_age", "academy_comp_percent", "academy_min_teams"));
        return List.copyOf(keys);
    }

    /** Default fee of a grade and role in ETB (used when the setting is missing). */
    static String defaultFee(String key) {
        int grade = key.contains("fifa") ? 0 : key.contains("national_a") ? 1 : key.contains("national_b") ? 2 : 3;
        int[] main = {6000, 5000, 4000, 3000};
        int[] assistant = {4000, 3500, 3000, 2000};
        int[] fourth = {3000, 2500, 2000, 1500};
        int[] row = key.endsWith("_main") ? main : key.endsWith("_assistant") ? assistant : fourth;
        return String.valueOf(row[grade]);
    }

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
        d.put(TICKET_MAX_PER_ORDER, "6");
        d.put(TICKET_MAX_PER_PHONE, "10");
        d.put(REFEREE_HOME_CITY_RULE, "true");
        d.put(REFEREE_REST_DAYS, "3");
        d.put(REFEREE_MAX_SAME_CLUB, "2");
        d.put(REFEREE_PUBLISH_HOURS, "24");
        d.put(REFEREE_RATINGS_VISIBLE, "false");
        REFEREE_FEE_KEYS.forEach(k -> d.put(k, defaultFee(k)));
        d.put(MEDICAL_CHECKUP_MONTHS, "12");
        d.put(MEDICAL_CHECKUP_MIN_PERCENT, "90");
        d.put(MEDICAL_RETENTION_YEARS, "5");
        d.put(ACADEMY_MIN_PRO_AGE, "16");
        d.put(ACADEMY_COMP_MAX_AGE, "23");
        d.put(ACADEMY_COMP_PERCENT, "5");
        d.put(ACADEMY_MIN_TEAMS, "2");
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

    /** Most seats in one ticket order (default 6). */
    public int ticketMaxPerOrder() {
        return intOr(TICKET_MAX_PER_ORDER, 6);
    }

    /** Most seats one phone number may hold for one fixture (default 10). */
    public int ticketMaxPerPhone() {
        return intOr(TICKET_MAX_PER_PHONE, 10);
    }

    /** Stage 16A: referees are never assigned to clubs of their home city (default on). */
    public boolean refereeHomeCityRule() {
        return !"false".equals(getOr(REFEREE_HOME_CITY_RULE, "true"));
    }

    /** Stage 16A: minimum full rest days between two matches of a referee (default 3). */
    public int refereeRestDays() {
        return intOr(REFEREE_REST_DAYS, 3);
    }

    /** Stage 16A: most matches the same MAIN referee may have with one club per season (default 2). */
    public int refereeMaxSameClub() {
        return intOr(REFEREE_MAX_SAME_CLUB, 2);
    }

    /** Stage 16A: assignments become visible to clubs and the public this many hours before kick-off (default 24). */
    public int refereePublishHours() {
        return intOr(REFEREE_PUBLISH_HOURS, 24);
    }

    /** Stage 16A: referees see their average rating during the season (default off: only after the season). */
    public boolean refereeRatingsVisible() {
        return "true".equals(getOr(REFEREE_RATINGS_VISIBLE, "false"));
    }

    /** Stage 16A: fee of a grade ("national_a") and role ("main" / "assistant" / "fourth") in ETB. */
    public java.math.BigDecimal refereeFee(String grade, String role) {
        String key = "referee_fee_" + grade + "_" + role;
        try {
            return new java.math.BigDecimal(getOr(key, defaultFee(key))).setScale(2, java.math.RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return new java.math.BigDecimal(defaultFee(key)).setScale(2, java.math.RoundingMode.HALF_UP);
        }
    }

    /** Stage 17A: minimum age for a promotion from the academy to the first team (default 16). */
    public int academyMinProAge() {
        return intOr(ACADEMY_MIN_PRO_AGE, 16);
    }

    /** Stage 17A: training compensation applies to transfers of players under this age (default 23). */
    public int academyCompMaxAge() {
        return intOr(ACADEMY_COMP_MAX_AGE, 23);
    }

    /** Stage 17A: training compensation = this % of the transfer fee (default 5). */
    public int academyCompPercent() {
        return intOr(ACADEMY_COMP_PERCENT, 5);
    }

    /** Stage 17A: licensing needs at least this many academy teams in the current season (default 2). */
    public int academyMinTeams() {
        return intOr(ACADEMY_MIN_TEAMS, 2);
    }

    /** Stage 16B: a pre-season checkup is valid this many months (default 12). */
    public int medicalCheckupMonths() {
        return intOr(MEDICAL_CHECKUP_MONTHS, 12);
    }

    /** Stage 16B: licensing needs at least this % of the squad with a valid checkup (default 90). */
    public int medicalCheckupMinPercent() {
        return intOr(MEDICAL_CHECKUP_MIN_PERCENT, 90);
    }

    /** Stage 16B: medical records are kept this many years after the player left the club (default 5). */
    public int medicalRetentionYears() {
        return intOr(MEDICAL_RETENTION_YEARS, 5);
    }

    private int intOr(String key, int fallback) {
        try {
            return Integer.parseInt(getOr(key, String.valueOf(fallback)));
        } catch (NumberFormatException e) {
            return fallback;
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

    private static int number(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        return value.matches("\\d{1,3}") ? Integer.parseInt(value) : -1;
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
        int perOrder = number(v.get(TICKET_MAX_PER_ORDER), 6);
        int perPhone = number(v.get(TICKET_MAX_PER_PHONE), 10);
        if (perOrder < 1 || perOrder > 20 || perPhone < 1 || perPhone > 50 || perPhone < perOrder) {
            throw new BusinessRuleException(Msg.t("error.settings.ticketLimits"));
        }
        int rest = number(v.get(REFEREE_REST_DAYS), 3);
        int sameClub = number(v.get(REFEREE_MAX_SAME_CLUB), 2);
        int publish = number(v.get(REFEREE_PUBLISH_HOURS), 24);
        if (rest < 0 || rest > 14 || sameClub < 1 || sameClub > 30 || publish < 1 || publish > 168) {
            throw new BusinessRuleException(Msg.t("error.settings.refereeRules"));
        }
        for (String flag : List.of(REFEREE_HOME_CITY_RULE, REFEREE_RATINGS_VISIBLE)) {
            String f = v.get(flag);
            if (f != null && !f.equals("true") && !f.equals("false")) {
                throw new BusinessRuleException(Msg.t("error.settings.refereeRules"));
            }
        }
        for (String fee : REFEREE_FEE_KEYS) {
            String f = v.get(fee);
            if (f != null && !f.matches("\\d{1,7}(\\.\\d{1,2})?")) {
                throw new BusinessRuleException(Msg.t("error.settings.refereeFee"));
            }
        }
        int proAge = number(v.get(ACADEMY_MIN_PRO_AGE), 16);
        int compAge = number(v.get(ACADEMY_COMP_MAX_AGE), 23);
        int compPercent = number(v.get(ACADEMY_COMP_PERCENT), 5);
        int minTeams = number(v.get(ACADEMY_MIN_TEAMS), 2);
        if (proAge < 16 || proAge > 21 || compAge < 18 || compAge > 30 || compPercent < 0 || compPercent > 20
                || minTeams < 0 || minTeams > 4) {
            throw new BusinessRuleException(Msg.t("error.settings.academyRules"));
        }
        int months = number(v.get(MEDICAL_CHECKUP_MONTHS), 12);
        int percent = number(v.get(MEDICAL_CHECKUP_MIN_PERCENT), 90);
        int years = number(v.get(MEDICAL_RETENTION_YEARS), 5);
        if (months < 1 || months > 24 || percent < 0 || percent > 100 || years < 1 || years > 30) {
            throw new BusinessRuleException(Msg.t("error.settings.medicalRules"));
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
