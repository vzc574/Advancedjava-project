package et.epl.service;

import et.epl.dto.FixtureGenerateForm;
import et.epl.entity.Club;
import et.epl.entity.Fixture;
import et.epl.entity.Stadium;
import et.epl.entity.StadiumBooking;
import et.epl.entity.User;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.FixtureStatus;
import et.epl.repository.ClubRepository;
import et.epl.repository.FixtureRepository;
import et.epl.repository.StadiumBookingRepository;
import et.epl.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Generates a whole season with the round-robin CIRCLE METHOD.
 * <pre>
 *   n clubs (an odd number gets a "rest" place, so one club rests each week)
 *   first half: n-1 weeks. Club 0 stays in its place; the others turn one place each week.
 *     week r: place i plays place n-1-i.  Home: for the pair with place 0, home in even weeks and away in odd weeks;
 *     for the other pairs, the club in place i is at home when i is odd. This keeps home and away within 1 of each
 *     other in each half (within 2 with an odd number of clubs, because of the rest weeks).
 *   second half: the same weeks again with home and away swapped -> every pair plays twice, once at each home.
 * </pre>
 * The stadium is the home club's stadium; two matches in the same stadium on the same day are shown as conflicts.
 */
@Service
public class FixtureGeneratorService {

    private final FixtureRepository fixtureRepository;
    private final ClubRepository clubRepository;
    private final StadiumBookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;

    public FixtureGeneratorService(FixtureRepository fixtureRepository, ClubRepository clubRepository,
                                   StadiumBookingRepository bookingRepository, UserRepository userRepository,
                                   AuditService auditService) {
        this.fixtureRepository = fixtureRepository;
        this.clubRepository = clubRepository;
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    /** One match of the plan: week (1..), home and away club ids. */
    public record Pairing(int week, int homeId, int awayId) {
    }

    /** The double round-robin for these clubs (ids), week by week. Pure: no database. */
    public static List<Pairing> roundRobin(List<Integer> clubIds) {
        if (clubIds.size() < 2) {
            throw new BusinessRuleException(Msg.t("error.fixtureGenerator.atLeast2ClubsAre"));
        }
        List<Integer> places = new ArrayList<>(clubIds);
        if (places.size() % 2 == 1) {
            places.add(null);   // the club drawn against "null" rests that week
        }
        int n = places.size();
        int weeksPerHalf = n - 1;
        List<Pairing> firstHalf = new ArrayList<>();
        for (int r = 0; r < weeksPerHalf; r++) {
            for (int i = 0; i < n / 2; i++) {
                Integer a = places.get(i);
                Integer b = places.get(n - 1 - i);
                if (a == null || b == null) {
                    continue;
                }
                boolean aHome = i == 0 ? r % 2 == 0 : i % 2 == 1;
                firstHalf.add(aHome ? new Pairing(r + 1, a, b) : new Pairing(r + 1, b, a));
            }
            // turn: the last place moves to place 1, everybody else (except place 0) one place further
            places.add(1, places.remove(n - 1));
        }
        List<Pairing> all = new ArrayList<>(firstHalf);
        for (Pairing p : firstHalf) {
            all.add(new Pairing(p.week() + weeksPerHalf, p.awayId(), p.homeId()));
        }
        return all;
    }

    /** Number of match weeks for n clubs: 2 * (n - 1), or 2 * n with an odd number of clubs. */
    public static int weeksFor(int clubs) {
        int even = clubs % 2 == 0 ? clubs : clubs + 1;
        return 2 * (even - 1);
    }

    public record PlannedMatch(int week, Club home, Club away, LocalDateTime kickOff, Stadium stadium, boolean conflict) {
    }

    public record Preview(String season, List<PlannedMatch> matches, int weeks, List<String> conflicts,
                          Map<Integer, List<PlannedMatch>> byWeek, Map<Integer, String> restingByWeek) {
    }

    /** The plan with dates, kick-off times and stadiums. Nothing is saved. */
    @Transactional(readOnly = true)
    public Preview preview(FixtureGenerateForm form) {
        if (fixtureRepository.existsBySeason(form.getSeason())) {
            throw new BusinessRuleException(Msg.t("error.fixtureGenerator.seasonAlreadyHasFixturesA", form.getSeason()));
        }
        List<Integer> ids = form.getClubIds().stream().distinct().sorted().toList();
        Map<Integer, Club> clubs = new LinkedHashMap<>();
        for (Club c : clubRepository.findAllWithStadium()) {
            if (ids.contains(c.getId())) {
                clubs.put(c.getId(), c);
            }
        }
        if (clubs.size() < 2) {
            throw new BusinessRuleException(Msg.t("error.fixtureGenerator.chooseAtLeast2Clubs"));
        }
        List<LocalTime> times = kickOffs(form.getKickOffTimes());
        List<Pairing> plan = roundRobin(new ArrayList<>(clubs.keySet()));

        Map<Integer, Integer> countInWeek = new HashMap<>();
        List<PlannedMatch> raw = new ArrayList<>();
        for (Pairing p : plan) {
            int index = countInWeek.merge(p.week(), 1, Integer::sum) - 1;
            LocalDate day = form.getFirstMatchDate().plusDays((long) (p.week() - 1) * form.getDaysBetweenWeeks());
            Club home = clubs.get(p.homeId());
            raw.add(new PlannedMatch(p.week(), home, clubs.get(p.awayId()), day.atTime(times.get(index % times.size())),
                    home.getStadium(), false));
        }
        // conflicts: the same stadium on the same day
        Map<String, Integer> perStadiumDay = new HashMap<>();
        for (PlannedMatch m : raw) {
            if (m.stadium() != null) {
                perStadiumDay.merge(m.stadium().getId() + "|" + m.kickOff().toLocalDate(), 1, Integer::sum);
            }
        }
        List<PlannedMatch> matches = new ArrayList<>();
        List<String> conflicts = new ArrayList<>();
        for (PlannedMatch m : raw) {
            boolean conflict = m.stadium() != null
                    && perStadiumDay.get(m.stadium().getId() + "|" + m.kickOff().toLocalDate()) > 1;
            matches.add(new PlannedMatch(m.week(), m.home(), m.away(), m.kickOff(), m.stadium(), conflict));
            if (conflict) {
                conflicts.add("Week " + m.week() + ": " + m.home().getName() + " - " + m.away().getName() + " at "
                        + m.stadium().getName() + " on " + ViewDates.date(m.kickOff().toLocalDate())
                        + " (another match there the same day)");
            }
            if (m.stadium() == null) {
                conflicts.add("Week " + m.week() + ": " + m.home().getName() + " has no stadium - assign one on the Clubs page.");
            }
        }
        Map<Integer, List<PlannedMatch>> byWeek = new LinkedHashMap<>();
        for (PlannedMatch m : matches) {
            byWeek.computeIfAbsent(m.week(), w -> new ArrayList<>()).add(m);
        }
        Map<Integer, String> resting = new LinkedHashMap<>();
        if (clubs.size() % 2 == 1) {
            for (Map.Entry<Integer, List<PlannedMatch>> e : byWeek.entrySet()) {
                List<Integer> playing = new ArrayList<>();
                e.getValue().forEach(m -> {
                    playing.add(m.home().getId());
                    playing.add(m.away().getId());
                });
                clubs.values().stream().filter(c -> !playing.contains(c.getId())).findFirst()
                        .ifPresent(c -> resting.put(e.getKey(), c.getName()));
            }
        }
        return new Preview(form.getSeason(), List.copyOf(matches), weeksFor(clubs.size()), List.copyOf(conflicts),
                byWeek, resting);
    }

    /** Saves the previewed season: fixtures + one stadium booking per match (fee = the stadium's rental fee). */
    @Transactional
    public int save(FixtureGenerateForm form, Integer adminId, String ip) {
        Preview preview = preview(form);
        User admin = userRepository.getReferenceById(adminId);
        for (PlannedMatch m : preview.matches()) {
            Fixture f = new Fixture();
            f.setSeason(preview.season());
            f.setWeek(m.week());
            f.setHomeClub(m.home());
            f.setAwayClub(m.away());
            f.setStadium(m.stadium());
            f.setMatchDate(m.kickOff());
            f.setStatus(FixtureStatus.SCHEDULED);
            fixtureRepository.save(f);
            if (m.stadium() != null) {
                StadiumBooking b = FixtureService.newBooking(f);
                bookingRepository.save(b);
            }
            auditService.log(admin.getId(), AuditAction.CREATE, "fixtures", f.getId(), null,
                    AuditJson.of("season", f.getSeason(), "week", f.getWeek(), "home", m.home().getName(),
                            "away", m.away().getName(), "date", f.getMatchDate(), "generated", true), ip);
        }
        return preview.matches().size();
    }

    static List<LocalTime> kickOffs(String text) {
        List<LocalTime> times = new ArrayList<>();
        for (String part : text.split(",")) {
            if (!part.isBlank()) {
                times.add(LocalTime.parse(part.trim()));
            }
        }
        if (times.isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.fixtureGenerator.atLeastOneKickOff"));
        }
        Collections.sort(times);
        return times;
    }
}
