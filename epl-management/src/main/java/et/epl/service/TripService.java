package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.dto.TripCompleteForm;
import et.epl.dto.TripForm;
import et.epl.entity.Fixture;
import et.epl.entity.HotelBooking;
import et.epl.entity.PerDiem;
import et.epl.entity.Player;
import et.epl.entity.TransportBooking;
import et.epl.entity.Trip;
import et.epl.entity.User;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.BookingStatus;
import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.FixtureStatus;
import et.epl.entity.enums.PerDiemStatus;
import et.epl.entity.enums.PlayerStatus;
import et.epl.entity.enums.Role;
import et.epl.entity.enums.TripStatus;
import et.epl.repository.ClubRepository;
import et.epl.repository.FixtureRepository;
import et.epl.repository.HotelBookingRepository;
import et.epl.repository.PerDiemRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.TransportBookingRepository;
import et.epl.repository.TripRepository;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Away trips: request with quotes (MANAGER), approve / reject (another DIRECTOR of the club), per diems, completion.
 * The money rules are in TripCalculator; expenses are created through ExpenseService (no duplicated expense logic).
 */
@Service
public class TripService {

    private static final Set<Role> STAFF_ROLES = EnumSet.of(Role.MANAGER, Role.DIRECTOR);

    private final TripRepository tripRepository;
    private final HotelBookingRepository hotelRepository;
    private final TransportBookingRepository transportRepository;
    private final PerDiemRepository perDiemRepository;
    private final FixtureRepository fixtureRepository;
    private final PlayerRepository playerRepository;
    private final UserRepository userRepository;
    private final ClubRepository clubRepository;
    private final ExpenseService expenseService;
    private final BudgetService budgetService;
    private final ImageStorageService storage;
    private final AuditService auditService;
    private final AppProperties app;
    private final SettingsService settings;
    private final Clock clock;

    public TripService(TripRepository tripRepository, HotelBookingRepository hotelRepository,
                       TransportBookingRepository transportRepository, PerDiemRepository perDiemRepository,
                       FixtureRepository fixtureRepository, PlayerRepository playerRepository, UserRepository userRepository,
                       ClubRepository clubRepository, ExpenseService expenseService, BudgetService budgetService,
                       ImageStorageService storage, AuditService auditService, AppProperties app, SettingsService settings, Clock clock) {
        this.tripRepository = tripRepository;
        this.hotelRepository = hotelRepository;
        this.transportRepository = transportRepository;
        this.perDiemRepository = perDiemRepository;
        this.fixtureRepository = fixtureRepository;
        this.playerRepository = playerRepository;
        this.userRepository = userRepository;
        this.clubRepository = clubRepository;
        this.expenseService = expenseService;
        this.budgetService = budgetService;
        this.storage = storage;
        this.auditService = auditService;
        this.app = app;
        this.settings = settings;
        this.clock = clock;
    }

    // ===================================================================== options for the form

    public record FixtureOption(Integer id, String label, LocalDateTime matchDate, String destination,
                                LocalDate defaultDeparture, LocalDate defaultReturn) {
    }

    public record PersonOption(Integer id, String name, String detail, boolean selectable) {
    }

    @Transactional(readOnly = true)
    public List<FixtureOption> upcomingAwayFixtures(Integer clubId) {
        return fixtureRepository.findUpcomingAway(clubId, FixtureStatus.SCHEDULED, LocalDateTime.now(clock)).stream()
                .map(f -> new FixtureOption(f.getId(), "Week " + f.getWeek() + ": at " + f.getHomeClub().getName(),
                        f.getMatchDate(), destination(f), f.getMatchDate().toLocalDate().minusDays(1),
                        f.getMatchDate().toLocalDate().plusDays(1))).toList();
    }

    /** All squad players; only ACTIVE ones can travel (injured / suspended are shown greyed out). */
    @Transactional(readOnly = true)
    public List<PersonOption> playerOptions(Integer clubId) {
        return playerRepository.findByClubIdAndStatusInOrderByLastNameAscFirstNameAsc(clubId,
                        EnumSet.of(PlayerStatus.ACTIVE, PlayerStatus.INJURED, PlayerStatus.SUSPENDED)).stream()
                .map(p -> new PersonOption(p.getId(), p.getFirstName() + " " + p.getLastName(),
                        p.getPosition() + (p.getStatus() == PlayerStatus.ACTIVE ? "" : " - " + p.getStatus()),
                        p.getStatus() == PlayerStatus.ACTIVE)).toList();
    }

    @Transactional(readOnly = true)
    public List<PersonOption> staffOptions(Integer clubId) {
        return userRepository.findByClubIdAndRoleInAndActiveTrueOrderByFullNameAsc(clubId, STAFF_ROLES).stream()
                .map(u -> new PersonOption(u.getId(), u.getFullName(), u.getRole().name(), true)).toList();
    }

    private static String destination(Fixture f) {
        return f.getStadium() != null ? f.getStadium().getCity() : f.getHomeClub().getCity();
    }

    // ===================================================================== request

    /** Checks the request and calculates the breakdown (also used for the preview before submitting). */
    @Transactional(readOnly = true)
    public TripCalculator.Plan preview(Integer clubId, TripForm form) {
        checkFixture(clubId, form.getFixtureId());
        List<Player> players = travellingPlayers(clubId, form.getPlayerIds());
        List<User> staff = travellingStaff(clubId, form.getStaffIds());
        if (form.getDepartureDate() != null && form.getDepartureDate().isBefore(LocalDate.now(clock))) {
            throw new BusinessRuleException(Msg.t("error.trip.theDepartureDateCannotBe"));
        }
        return TripCalculator.plan(form, players.size(), staff.size(), app.perDiem().player(), app.perDiem().staff());
    }

    @Transactional
    public Trip create(UserPrincipal manager, TripForm form, String ip) {
        if (manager.getRole() != Role.MANAGER) {
            throw new AccessDeniedException("Only a team manager requests trips");
        }
        Integer clubId = manager.getClubId();
        Fixture fixture = checkFixture(clubId, form.getFixtureId());
        List<Player> players = travellingPlayers(clubId, form.getPlayerIds());
        List<User> staff = travellingStaff(clubId, form.getStaffIds());
        TripCalculator.Plan plan = preview(clubId, form);

        Trip trip = new Trip();
        trip.setClub(clubRepository.getReferenceById(clubId));
        trip.setFixture(fixture);
        trip.setDestination(destination(fixture));
        trip.setDepartureDate(form.getDepartureDate());
        trip.setReturnDate(form.getReturnDate());
        trip.setRequestedBy(userRepository.getReferenceById(manager.getId()));
        trip.setStatus(TripStatus.PENDING);
        trip.setSelectionJustification(plan.justificationNeeded() ? form.getJustification().trim() : blankToNull(form.getJustification()));
        trip.setPlannedTotal(plan.plannedTotal());
        trip.setTravellingCount(plan.travelling());
        tripRepository.save(trip);

        for (int i = 0; i < form.getHotels().size(); i++) {
            TripForm.HotelQuote q = form.getHotels().get(i);
            if (q.isFilled()) {
                HotelBooking h = new HotelBooking();
                h.setTrip(trip);
                h.setHotelName(q.getHotelName().trim());
                h.setNights(q.getNights());
                h.setRooms(q.getRooms());
                h.setCost(q.getCost());
                h.setQuoteNote(blankToNull(q.getNote()));
                h.setIsSelected(i == plan.hotelIndex());
                h.setStatus(BookingStatus.REQUESTED);
                hotelRepository.save(h);
            }
        }
        for (int i = 0; i < form.getTransports().size(); i++) {
            TripForm.TransportQuote q = form.getTransports().get(i);
            if (q.isFilled()) {
                TransportBooking t = new TransportBooking();
                t.setTrip(trip);
                t.setType(q.getType());
                t.setProvider(q.getProvider().trim());
                t.setCost(q.getCost());
                t.setQuoteNote(blankToNull(q.getNote()));
                t.setIsSelected(i == plan.transportIndex());
                t.setStatus(BookingStatus.REQUESTED);
                transportRepository.save(t);
            }
        }
        for (Player p : players) {
            perDiemRepository.save(perDiem(trip, null, p, app.perDiem().player(), plan.days()));
        }
        for (User u : staff) {
            perDiemRepository.save(perDiem(trip, u, null, app.perDiem().staff(), plan.days()));
        }
        auditService.log(manager.getId(), AuditAction.CREATE, "trips", trip.getId(), null,
                AuditJson.of("status", "PENDING", "destination", trip.getDestination(), "fixtureId", fixture.getId(),
                        "travelling", plan.travelling(), "hotel", plan.hotelCost(), "transport", plan.transportCost(),
                        "perDiem", plan.perDiemTotal(), "plannedTotal", plan.plannedTotal(),
                        "cheapestSelected", !plan.justificationNeeded()), ip);
        return trip;
    }

    private static PerDiem perDiem(Trip trip, User user, Player player, BigDecimal rate, int days) {
        PerDiem pd = new PerDiem();
        pd.setTrip(trip);
        pd.setUser(user);
        pd.setPlayer(player);
        pd.setDailyAmount(rate);
        pd.setDays(days);
        pd.setStatus(PerDiemStatus.UNPAID);
        return pd;
    }

    private Fixture checkFixture(Integer clubId, Integer fixtureId) {
        if (fixtureId == null) {
            throw new BusinessRuleException(Msg.t("error.trip.chooseTheAwayMatch"));
        }
        Fixture f = fixtureRepository.findById(fixtureId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.trip.matchNotFound")));
        if (!f.getAwayClub().getId().equals(clubId)) {
            throw new BusinessRuleException(Msg.t("error.trip.tripsAreOnlyForAway"));
        }
        if (f.getStatus() != FixtureStatus.SCHEDULED || f.getMatchDate().isBefore(LocalDateTime.now(clock))) {
            throw new BusinessRuleException(Msg.t("error.trip.thisMatchIsNotAn"));
        }
        return f;
    }

    private List<Player> travellingPlayers(Integer clubId, List<Integer> ids) {
        List<Player> list = new ArrayList<>();
        for (Integer id : new LinkedHashSet<>(ids == null ? List.<Integer>of() : ids)) {
            Player p = playerRepository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.trip.playerNotFound")));
            if (p.getClub() == null || !p.getClub().getId().equals(clubId)) {
                throw new AccessDeniedException("Player of another club");
            }
            if (p.getStatus() != PlayerStatus.ACTIVE) {
                throw new BusinessRuleException(Msg.t("error.trip.isAndCannotTravel", p.getFirstName(), p.getLastName(), p.getStatus()));
            }
            list.add(p);
        }
        return list;
    }

    private List<User> travellingStaff(Integer clubId, List<Integer> ids) {
        List<User> list = new ArrayList<>();
        for (Integer id : new LinkedHashSet<>(ids == null ? List.<Integer>of() : ids)) {
            User u = userRepository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.trip.staffMemberNotFound")));
            if (u.getClub() == null || !u.getClub().getId().equals(clubId) || !STAFF_ROLES.contains(u.getRole())
                    || !Boolean.TRUE.equals(u.getActive())) {
                throw new AccessDeniedException("Not a staff member of this club");
            }
            list.add(u);
        }
        return list;
    }

    // ===================================================================== views

    public record TripView(Trip trip, String requesterName, String approverName, List<HotelBooking> hotels,
                           List<TransportBooking> transports, List<PerDiem> perDiems, BigDecimal perDiemTotal,
                           BigDecimal cheapestHotel, BigDecimal cheapestTransport, List<String> budgetWarnings,
                           boolean overBudget) {
        public HotelBooking selectedHotel() {
            return hotels.stream().filter(h -> Boolean.TRUE.equals(h.getIsSelected())).findFirst().orElse(null);
        }

        public TransportBooking selectedTransport() {
            return transports.stream().filter(t -> Boolean.TRUE.equals(t.getIsSelected())).findFirst().orElse(null);
        }
    }

    /** manager/travel: filter by status and season (both optional). */
    @Transactional(readOnly = true)
    public List<Trip> list(Integer clubId, TripStatus status, String season) {
        boolean valid = season != null && SettingsService.isSeason(season);
        return tripRepository.search(clubId, status, valid ? settings.startOf(season) : null, valid ? settings.endExclusiveOf(season) : null);
    }

    @Transactional(readOnly = true)
    public TripView view(Integer tripId, Integer clubId) {
        return view(getForClub(tripId, clubId), false);
    }

    /** director/trip-approvals: the PENDING trips, with quotes, travellers and budget warnings. */
    @Transactional(readOnly = true)
    public List<TripView> pending(Integer clubId) {
        return tripRepository.search(clubId, TripStatus.PENDING, null, null).stream().map(t -> view(t, true)).toList();
    }

    private TripView view(Trip t, boolean withBudget) {
        List<HotelBooking> hotels = hotelRepository.findByTripIdOrderByCostAscIdAsc(t.getId());
        List<TransportBooking> transports = transportRepository.findByTripIdOrderByCostAscIdAsc(t.getId());
        List<PerDiem> perDiems = perDiemRepository.findForTrip(t.getId());
        BigDecimal perDiemTotal = perDiemRepository.totalForTrip(t.getId());
        List<String> warnings = new ArrayList<>();
        if (withBudget) {
            HotelBooking h = hotels.stream().filter(x -> Boolean.TRUE.equals(x.getIsSelected())).findFirst().orElse(null);
            TransportBooking tr = transports.stream().filter(x -> Boolean.TRUE.equals(x.getIsSelected())).findFirst().orElse(null);
            Integer clubId = t.getClub().getId();
            if (h != null) {
                warnings.add(budgetService.overBudgetWarning(clubId, ExpenseCategory.HOTEL, h.getCost(), t.getDepartureDate()));
            }
            if (tr != null) {
                warnings.add(budgetService.overBudgetWarning(clubId, ExpenseCategory.TRANSPORT, tr.getCost(), t.getDepartureDate()));
            }
            warnings.add(budgetService.overBudgetWarning(clubId, ExpenseCategory.TRAVEL, perDiemTotal, t.getDepartureDate()));
            warnings.removeIf(Objects::isNull);
        }
        return new TripView(t, t.getRequestedBy().getFullName(), t.getApprovedBy() == null ? null : t.getApprovedBy().getFullName(),
                hotels, transports, perDiems, perDiemTotal,
                hotels.stream().map(HotelBooking::getCost).min(BigDecimal::compareTo).orElse(null),
                transports.stream().map(TransportBooking::getCost).min(BigDecimal::compareTo).orElse(null),
                List.copyOf(warnings),
                TripCalculator.isOverBudget(t.getPlannedTotal(), t.getActualTotal(), app.trip().overBudgetPercent()));
    }

    // ===================================================================== decide

    /**
     * APPROVE in ONE transaction: trip APPROVED; selected quotes BOOKED, others CANCELLED; 3 APPROVED expenses
     * (HOTEL, TRANSPORT, TRAVEL = per diems) with requested_by = the manager and approved_by = the director.
     */
    @Transactional
    public void approve(Integer tripId, UserPrincipal director, String ip) {
        Trip t = forDecision(tripId, director);
        Integer requesterId = t.getRequestedBy().getId();
        Integer clubId = t.getClub().getId();
        String destination = t.getDestination();
        HotelBooking hotel = hotelRepository.findByTripId(tripId).stream().filter(h -> Boolean.TRUE.equals(h.getIsSelected()))
                .findFirst().orElseThrow(() -> new BusinessRuleException(Msg.t("error.trip.theTripHasNoSelected")));
        TransportBooking transport = transportRepository.findByTripId(tripId).stream()
                .filter(x -> Boolean.TRUE.equals(x.getIsSelected())).findFirst()
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.trip.theTripHasNoSelected2")));
        BigDecimal perDiem = perDiemRepository.totalForTrip(tripId);
        String hotelText = "Trip to " + destination + " - hotel " + hotel.getHotelName();
        String transportText = "Trip to " + destination + " - " + transport.getType() + " " + transport.getProvider();
        BigDecimal hotelCost = hotel.getCost();
        BigDecimal transportCost = transport.getCost();

        if (tripRepository.decide(tripId, TripStatus.PENDING, TripStatus.APPROVED,
                userRepository.getReferenceById(director.getId()), null) == 0) {
            throw concurrentChange();
        }
        hotelRepository.setStatus(tripId, true, BookingStatus.BOOKED);
        hotelRepository.setStatus(tripId, false, BookingStatus.CANCELLED);
        transportRepository.setStatus(tripId, true, BookingStatus.BOOKED);
        transportRepository.setStatus(tripId, false, BookingStatus.CANCELLED);

        expenseService.createApprovedTripExpense(clubId, tripId, ExpenseCategory.HOTEL, hotelText, hotelCost, requesterId,
                director.getId(), ip);
        expenseService.createApprovedTripExpense(clubId, tripId, ExpenseCategory.TRANSPORT, transportText, transportCost,
                requesterId, director.getId(), ip);
        expenseService.createApprovedTripExpense(clubId, tripId, ExpenseCategory.TRAVEL,
                "Trip to " + destination + " - per diems", perDiem, requesterId, director.getId(), ip);

        auditService.log(director.getId(), AuditAction.APPROVE, "trips", tripId, AuditJson.of("status", "PENDING"),
                AuditJson.of("status", "APPROVED", "hotel", hotelCost, "transport", transportCost, "perDiem", perDiem), ip);
    }

    @Transactional
    public void reject(Integer tripId, UserPrincipal director, String reason, String ip) {
        String clean = reason == null ? "" : reason.trim();
        if (clean.isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.trip.aReasonIsRequiredTo"));
        }
        forDecision(tripId, director);
        if (tripRepository.decide(tripId, TripStatus.PENDING, TripStatus.REJECTED,
                userRepository.getReferenceById(director.getId()), clean) == 0) {
            throw concurrentChange();
        }
        hotelRepository.setStatus(tripId, true, BookingStatus.CANCELLED);
        hotelRepository.setStatus(tripId, false, BookingStatus.CANCELLED);
        transportRepository.setStatus(tripId, true, BookingStatus.CANCELLED);
        transportRepository.setStatus(tripId, false, BookingStatus.CANCELLED);
        auditService.log(director.getId(), AuditAction.REJECT, "trips", tripId, AuditJson.of("status", "PENDING"),
                AuditJson.of("status", "REJECTED", "reason", clean), ip);
    }

    /** A DIRECTOR of the trip's club, NOT the requester, and only while PENDING. */
    private Trip forDecision(Integer tripId, UserPrincipal director) {
        if (director.getRole() != Role.DIRECTOR) {
            throw new AccessDeniedException("Only a director decides on trips");
        }
        Trip t = getForClub(tripId, director.getClubId());
        if (t.getRequestedBy().getId().equals(director.getId())) {
            throw new BusinessRuleException(Msg.t("error.trip.youRequestedThisTripYourself"));
        }
        if (t.getStatus() != TripStatus.PENDING) {
            throw new BusinessRuleException(Msg.t("error.trip.onlyPendingTripsCanBe", t.getStatus()));
        }
        return t;
    }

    // ===================================================================== complete

    public record Completion(boolean overBudget, BigDecimal planned, BigDecimal actual, BigDecimal extra) {
    }

    /**
     * After the trip: actual hotel and transport cost with their receipts. actual total = both + all per diems.
     * Over budget (more than app.trip.over-budget-percent above the plan) needs an explanation.
     */
    @Transactional
    public Completion complete(Integer tripId, UserPrincipal user, TripCompleteForm form, String ip) {
        if (user.getRole() != Role.MANAGER && user.getRole() != Role.DIRECTOR) {
            throw new AccessDeniedException("Only club staff complete trips");
        }
        Trip t = getForClub(tripId, user.getClubId());
        if (t.getStatus() != TripStatus.APPROVED) {
            throw new BusinessRuleException(Msg.t("error.trip.onlyApprovedTripsCanBe", t.getStatus()));
        }
        if (form.getHotelReceipt() == null || form.getHotelReceipt().isEmpty()
                || form.getTransportReceipt() == null || form.getTransportReceipt().isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.trip.uploadTheHotelReceiptAnd"));
        }
        BigDecimal perDiem = perDiemRepository.totalForTrip(tripId);
        BigDecimal actual = form.getActualHotelCost().add(form.getActualTransportCost()).add(perDiem);
        BigDecimal planned = t.getPlannedTotal();
        boolean over = TripCalculator.isOverBudget(planned, actual, app.trip().overBudgetPercent());
        String note = blankToNull(form.getExplanation());
        if (over && note == null) {
            throw new BusinessRuleException(Msg.t("error.trip.theTripIsOverBudget", Money.format(actual), Money.format(planned)));
        }
        String hotelReceipt = storage.storeReceipt(form.getHotelReceipt());
        String transportReceipt = storage.storeReceipt(form.getTransportReceipt());
        try {
            HotelBooking h = hotelRepository.findByTripId(tripId).stream().filter(x -> Boolean.TRUE.equals(x.getIsSelected()))
                    .findFirst().orElseThrow();
            h.setActualCost(form.getActualHotelCost());
            h.setReceiptUrl(hotelReceipt);
            hotelRepository.save(h);
            TransportBooking tr = transportRepository.findByTripId(tripId).stream()
                    .filter(x -> Boolean.TRUE.equals(x.getIsSelected())).findFirst().orElseThrow();
            tr.setActualCost(form.getActualTransportCost());
            tr.setReceiptUrl(transportReceipt);
            transportRepository.save(tr);
            if (tripRepository.complete(tripId, TripStatus.APPROVED, TripStatus.COMPLETED, actual, note) == 0) {
                throw concurrentChange();
            }
        } catch (RuntimeException e) {
            storage.deleteReceipt(hotelReceipt);
            storage.deleteReceipt(transportReceipt);
            throw e;
        }
        auditService.log(user.getId(), AuditAction.UPDATE, "trips", tripId, AuditJson.of("status", "APPROVED"),
                AuditJson.of("status", "COMPLETED", "plannedTotal", planned, "actualTotal", actual, "overBudget", over,
                        "note", note), ip);
        return new Completion(over, planned, actual, actual.subtract(planned));
    }

    // ===================================================================== helpers

    private Trip getForClub(Integer tripId, Integer clubId) {
        Trip t = tripRepository.findById(tripId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.trip.tripNotFound")));
        if (!t.getClub().getId().equals(clubId)) {
            throw new AccessDeniedException("Trip of another club");
        }
        return t;
    }

    private static BusinessRuleException concurrentChange() {
        return new BusinessRuleException(Msg.t("error.trip.thisTripWasChangedBy"));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
