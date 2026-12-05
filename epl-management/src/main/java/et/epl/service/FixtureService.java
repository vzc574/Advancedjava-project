package et.epl.service;

import et.epl.dto.FixtureForm;
import et.epl.dto.RescheduleForm;
import et.epl.entity.Club;
import et.epl.entity.Fixture;
import et.epl.entity.Stadium;
import et.epl.entity.StadiumBooking;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.FixtureStatus;
import et.epl.repository.ClubRepository;
import et.epl.repository.FixtureRepository;
import et.epl.repository.StadiumBookingRepository;
import et.epl.repository.StadiumRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * admin/fixtures: one fixture by hand, reschedule (new date + reason), postpone (reason), the list and the
 * stadium conflicts. Every saved or rescheduled fixture has one stadium_bookings row (fee = the stadium's rental fee).
 */
@Service
public class FixtureService {

    /** A match blocks the stadium for 3 hours from kick-off. */
    static final int BOOKING_HOURS = 3;

    private final FixtureRepository fixtureRepository;
    private final ClubRepository clubRepository;
    private final StadiumRepository stadiumRepository;
    private final StadiumBookingRepository bookingRepository;
    private final AuditService auditService;

    public FixtureService(FixtureRepository fixtureRepository, ClubRepository clubRepository,
                          StadiumRepository stadiumRepository, StadiumBookingRepository bookingRepository,
                          AuditService auditService) {
        this.fixtureRepository = fixtureRepository;
        this.clubRepository = clubRepository;
        this.stadiumRepository = stadiumRepository;
        this.bookingRepository = bookingRepository;
        this.auditService = auditService;
    }

    /** Stage 15A: tells the ticketing that a fixture was postponed (no-op publisher in unit tests). */
    private org.springframework.context.ApplicationEventPublisher domainEvents = event -> { };

    @org.springframework.beans.factory.annotation.Autowired
    public void setDomainEvents(org.springframework.context.ApplicationEventPublisher domainEvents) {
        this.domainEvents = domainEvents;
    }

    public record Filter(String season, Integer week, Integer clubId, FixtureStatus status) {
    }

    @Transactional(readOnly = true)
    public List<Fixture> search(Filter f) {
        return fixtureRepository.search(blank(f.season()), f.week(), f.clubId(), f.status());
    }

    @Transactional(readOnly = true)
    public List<String> seasons() {
        return fixtureRepository.findSeasons();
    }

    /** A conflict: two (not postponed) matches in the same stadium on the same day. */
    public record Conflict(Fixture first, Fixture second) {
    }

    /** Conflicts among the given fixtures (the filtered list). */
    public static List<Conflict> conflicts(List<Fixture> fixtures) {
        Map<String, Fixture> seen = new HashMap<>();
        List<Conflict> result = new ArrayList<>();
        for (Fixture f : fixtures) {
            if (f.getStadium() == null || f.getStatus() == FixtureStatus.POSTPONED) {
                continue;
            }
            String key = f.getStadium().getId() + "|" + f.getMatchDate().toLocalDate();
            Fixture other = seen.putIfAbsent(key, f);
            if (other != null) {
                result.add(new Conflict(other, f));
            }
        }
        return result;
    }

    @Transactional
    public Fixture create(FixtureForm form, Integer adminId, String ip) {
        if (form.getHomeClubId().equals(form.getAwayClubId())) {
            throw new BusinessRuleException(Msg.t("error.fixture.aClubCannotPlayAgainst"));
        }
        Club home = clubRepository.findById(form.getHomeClubId())
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.fixture.homeClubNotFound")));
        Club away = clubRepository.findById(form.getAwayClubId())
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.fixture.awayClubNotFound")));
        for (Club c : List.of(home, away)) {
            if (fixtureRepository.countClubInWeek(form.getSeason(), form.getWeek(), c.getId(), null) > 0) {
                throw new BusinessRuleException(Msg.t("error.fixture.alreadyHasAMatchIn", c.getName(), form.getWeek(), form.getSeason()));
            }
        }
        Stadium stadium = form.getStadiumId() != null
                ? stadiumRepository.findById(form.getStadiumId()).orElseThrow(() -> new BusinessRuleException(Msg.t("error.fixture.stadiumNotFound")))
                : home.getStadium();
        Fixture f = new Fixture();
        f.setSeason(form.getSeason());
        f.setWeek(form.getWeek());
        f.setHomeClub(home);
        f.setAwayClub(away);
        f.setStadium(stadium);
        f.setMatchDate(form.getDate().atTime(form.getTime()));
        f.setStatus(FixtureStatus.SCHEDULED);
        fixtureRepository.save(f);
        if (stadium != null) {
            bookingRepository.save(newBooking(f));
        }
        auditService.log(adminId, AuditAction.CREATE, "fixtures", f.getId(), null,
                AuditJson.of("season", f.getSeason(), "week", f.getWeek(), "home", home.getName(), "away", away.getName(),
                        "date", f.getMatchDate(), "stadium", stadium == null ? null : stadium.getName()), ip);
        return f;
    }

    /** Other matches in the same stadium that day: shown as a warning, not blocked (the admin fixes it by hand). */
    @Transactional(readOnly = true)
    public List<Fixture> sameStadiumSameDay(Fixture f) {
        if (f.getStadium() == null) {
            return List.of();
        }
        LocalDateTime day = f.getMatchDate().toLocalDate().atStartOfDay();
        return fixtureRepository.findSameStadiumSameDay(f.getStadium().getId(), day, day.plusDays(1), f.getId());
    }

    @Transactional
    public Fixture reschedule(Integer fixtureId, RescheduleForm form, Integer adminId, String ip) {
        Fixture f = fixtureRepository.findByIdForUpdate(fixtureId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.fixture.fixtureNotFound")));
        if (f.getStatus() == FixtureStatus.PLAYED) {
            throw new BusinessRuleException(Msg.t("error.fixture.aPlayedMatchCannotBe"));
        }
        LocalDateTime old = f.getMatchDate();
        FixtureStatus oldStatus = f.getStatus();
        f.setMatchDate(form.getDate().atTime(form.getTime()));
        f.setStatus(FixtureStatus.SCHEDULED);
        f.setScheduleNote("Rescheduled: " + form.getReason().trim());
        fixtureRepository.save(f);
        updateBooking(f);
        auditService.log(adminId, AuditAction.UPDATE, "fixtures", f.getId(),
                AuditJson.of("date", old, "status", oldStatus),
                AuditJson.of("date", f.getMatchDate(), "status", f.getStatus(), "reason", form.getReason().trim()), ip);
        return f;
    }

    @Transactional
    public void postpone(Integer fixtureId, String reason, Integer adminId, String ip) {
        Fixture f = fixtureRepository.findByIdForUpdate(fixtureId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.fixture.fixtureNotFound")));
        if (f.getStatus() != FixtureStatus.SCHEDULED) {
            throw new BusinessRuleException(Msg.t("error.fixture.onlyAScheduledMatchCan", f.getStatus()));
        }
        f.setStatus(FixtureStatus.POSTPONED);
        f.setScheduleNote("Postponed: " + reason.trim());
        fixtureRepository.save(f);
        auditService.log(adminId, AuditAction.UPDATE, "fixtures", f.getId(), AuditJson.of("status", "SCHEDULED"),
                AuditJson.of("status", "POSTPONED", "reason", reason.trim()), ip);
        // Stage 15A: its ticket orders are cancelled / refunded and the seats released, in this transaction
        domainEvents.publishEvent(new et.epl.event.FixturePostponedEvent(f.getId(), adminId, ip));
    }

    /** The booking of a fixture: home club, the stadium's rental fee, kick-off + 3 hours. */
    static StadiumBooking newBooking(Fixture f) {
        StadiumBooking b = new StadiumBooking();
        b.setFixture(f);
        b.setStadium(f.getStadium());
        b.setClub(f.getHomeClub());
        b.setStartTime(f.getMatchDate());
        b.setEndTime(f.getMatchDate().plusHours(BOOKING_HOURS));
        b.setFee(f.getStadium().getRentalFee() == null ? BigDecimal.ZERO : f.getStadium().getRentalFee());
        return b;
    }

    private void updateBooking(Fixture f) {
        if (f.getStadium() == null) {
            return;
        }
        StadiumBooking b = bookingRepository.findByFixtureId(f.getId()).orElseGet(() -> newBooking(f));
        b.setStadium(f.getStadium());
        b.setStartTime(f.getMatchDate());
        b.setEndTime(f.getMatchDate().plusHours(BOOKING_HOURS));
        bookingRepository.save(b);
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
