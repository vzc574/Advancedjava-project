package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.entity.Club;
import et.epl.entity.HotelBooking;
import et.epl.entity.TransportBooking;
import et.epl.entity.Trip;
import et.epl.entity.User;
import et.epl.entity.enums.BookingStatus;
import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.Role;
import et.epl.entity.enums.TransportType;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TripServiceTest {

    private final TripRepository trips = mock(TripRepository.class);
    private final HotelBookingRepository hotels = mock(HotelBookingRepository.class);
    private final TransportBookingRepository transports = mock(TransportBookingRepository.class);
    private final PerDiemRepository perDiems = mock(PerDiemRepository.class);
    private final ExpenseService expenseService = mock(ExpenseService.class);
    private final AppProperties app = mock(AppProperties.class);
    private TripService service;

    private final UserPrincipal manager = principal(2, Role.MANAGER);
    private final UserPrincipal director = principal(3, Role.DIRECTOR);

    private static UserPrincipal principal(int id, Role role) {
        return new UserPrincipal(id, "u" + id, "x", "User " + id, role, 1, "Club", null, true, true);
    }

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-15T09:00:00Z"), ZoneId.of("Africa/Addis_Ababa"));
        when(app.perDiem()).thenReturn(new AppProperties.PerDiem(new BigDecimal("1500"), new BigDecimal("2000")));
        when(app.trip()).thenReturn(new AppProperties.Trip(10));
        service = new TripService(trips, hotels, transports, perDiems, mock(FixtureRepository.class),
                mock(PlayerRepository.class), mock(UserRepository.class), mock(ClubRepository.class), expenseService,
                mock(BudgetService.class), mock(ImageStorageService.class), mock(AuditService.class), app,
                SettingsService.fixed("2026/27", java.time.LocalDate.of(2026, 9, 1), java.time.LocalDate.of(2027, 6, 30)), clock);

        Club club = new Club();
        club.setId(1);
        User requester = new User();
        requester.setId(2);
        Trip trip = new Trip();
        trip.setId(7);
        trip.setClub(club);
        trip.setRequestedBy(requester);
        trip.setDestination("Hawassa");
        trip.setStatus(TripStatus.PENDING);
        trip.setDepartureDate(LocalDate.of(2027, 1, 9));
        trip.setReturnDate(LocalDate.of(2027, 1, 11));
        trip.setPlannedTotal(new BigDecimal("268000"));
        when(trips.findById(7)).thenReturn(Optional.of(trip));

        HotelBooking h1 = new HotelBooking();
        h1.setHotelName("Lewi Hotel");
        h1.setCost(new BigDecimal("100000"));
        h1.setIsSelected(true);
        HotelBooking h2 = new HotelBooking();
        h2.setHotelName("Haile Resort");
        h2.setCost(new BigDecimal("120000"));
        h2.setIsSelected(false);
        when(hotels.findByTripId(7)).thenReturn(List.of(h1, h2));
        TransportBooking t1 = new TransportBooking();
        t1.setProvider("Selam Bus");
        t1.setType(TransportType.BUS);
        t1.setCost(new BigDecimal("60000"));
        t1.setIsSelected(true);
        TransportBooking t2 = new TransportBooking();
        t2.setProvider("Sky Bus");
        t2.setType(TransportType.BUS);
        t2.setCost(new BigDecimal("80000"));
        t2.setIsSelected(false);
        when(transports.findByTripId(7)).thenReturn(List.of(t1, t2));
        when(perDiems.totalForTrip(7)).thenReturn(new BigDecimal("108000"));
        when(trips.decide(eq(7), any(), any(), any(), any())).thenReturn(1);
    }

    @Test
    void requesterCannotApproveOwnTrip() {
        UserPrincipal sameUserAsDirector = principal(2, Role.DIRECTOR);
        assertThatThrownBy(() -> service.approve(7, sameUserAsDirector, "ip")).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("requested this trip yourself");
        verify(trips, never()).decide(anyInt(), any(), any(), any(), any());
        verify(expenseService, never()).createApprovedTripExpense(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void managerCannotApprove() {
        assertThatThrownBy(() -> service.approve(7, manager, "ip"))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    @Test
    void approvalBooksQuotesAndCreatesExactlyThreeExpenses() {
        service.approve(7, director, "ip");

        verify(trips).decide(eq(7), eq(TripStatus.PENDING), eq(TripStatus.APPROVED), any(), eq(null));
        verify(hotels).setStatus(7, true, BookingStatus.BOOKED);
        verify(hotels).setStatus(7, false, BookingStatus.CANCELLED);
        verify(transports).setStatus(7, true, BookingStatus.BOOKED);
        verify(transports).setStatus(7, false, BookingStatus.CANCELLED);

        verify(expenseService, times(3)).createApprovedTripExpense(any(), any(), any(), anyString(), any(), any(), any(), any());
        verify(expenseService).createApprovedTripExpense(eq(1), eq(7), eq(ExpenseCategory.HOTEL), anyString(),
                eq(new BigDecimal("100000")), eq(2), eq(3), eq("ip"));
        verify(expenseService).createApprovedTripExpense(eq(1), eq(7), eq(ExpenseCategory.TRANSPORT), anyString(),
                eq(new BigDecimal("60000")), eq(2), eq(3), eq("ip"));
        verify(expenseService).createApprovedTripExpense(eq(1), eq(7), eq(ExpenseCategory.TRAVEL), anyString(),
                eq(new BigDecimal("108000")), eq(2), eq(3), eq("ip"));
    }

    @Test
    void approvalByTwoDirectorsAtOnceOnlyWorksOnce() {
        when(trips.decide(eq(7), any(), any(), any(), any())).thenReturn(0);   // the other director was faster
        assertThatThrownBy(() -> service.approve(7, director, "ip")).isInstanceOf(BusinessRuleException.class);
        verify(expenseService, never()).createApprovedTripExpense(any(), any(), any(), any(), any(), any(), any(), any());
        verify(hotels, never()).setStatus(anyInt(), anyBoolean(), any());
    }

    @Test
    void rejectNeedsAReason() {
        assertThatThrownBy(() -> service.reject(7, director, "  ", "ip")).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("reason");
        service.reject(7, director, "Too expensive", "ip");
        verify(trips).decide(eq(7), eq(TripStatus.PENDING), eq(TripStatus.REJECTED), any(), eq("Too expensive"));
    }

    @Test
    void otherClubTripIsForbidden() {
        UserPrincipal otherClub = new UserPrincipal(9, "d9", "x", "D", Role.DIRECTOR, 2, "Other", null, true, true);
        assertThatThrownBy(() -> service.approve(7, otherClub, "ip"))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }
}
