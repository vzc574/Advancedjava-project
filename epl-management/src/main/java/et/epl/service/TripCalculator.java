package et.epl.service;

import et.epl.dto.TripForm;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * The money rules of a trip request (pure logic, no database):
 * <ul>
 *   <li>at least 2 hotel quotes and 2 transport quotes; one of each is selected;</li>
 *   <li>if a selected quote is not the cheapest, a justification is REQUIRED (anti-corruption);</li>
 *   <li>per diem days = return - departure + 1; per diem = days x daily rate (player or staff rate) per traveller;</li>
 *   <li>planned total = selected hotel + selected transport + all per diems;</li>
 *   <li>a completed trip is over budget when actual total &gt; planned total x (100 + limit) / 100.</li>
 * </ul>
 */
public final class TripCalculator {

    private TripCalculator() {
    }

    public record Plan(int days, int players, int staff, int travelling, BigDecimal playerRate, BigDecimal staffRate,
                       BigDecimal perDiemTotal, int hotelIndex, BigDecimal hotelCost, BigDecimal cheapestHotel,
                       int transportIndex, BigDecimal transportCost, BigDecimal cheapestTransport,
                       boolean justificationNeeded, BigDecimal plannedTotal) {
    }

    /** Days of per diem: departure and return day both count. */
    public static int perDiemDays(LocalDate departure, LocalDate returnDate) {
        if (departure == null || returnDate == null) {
            throw new BusinessRuleException(Msg.t("error.trip.enterTheDepartureAndReturn"));
        }
        if (returnDate.isBefore(departure)) {
            throw new BusinessRuleException(Msg.t("error.trip.theReturnDateCannotBe"));
        }
        return (int) ChronoUnit.DAYS.between(departure, returnDate) + 1;
    }

    public static Plan plan(TripForm form, int players, int staff, BigDecimal playerRate, BigDecimal staffRate) {
        if (players + staff == 0) {
            throw new BusinessRuleException(Msg.t("error.trip.selectAtLeastOnePlayer"));
        }
        int days = perDiemDays(form.getDepartureDate(), form.getReturnDate());

        List<Integer> hotels = new ArrayList<>();
        for (int i = 0; i < form.getHotels().size(); i++) {
            TripForm.HotelQuote h = form.getHotels().get(i);
            if (h.isFilled()) {
                if (h.getNights() == null || h.getNights() < 1 || h.getRooms() == null || h.getRooms() < 1) {
                    throw new BusinessRuleException(Msg.t("error.trip.hotelQuoteNeedsNightsAnd", h.getHotelName().trim()));
                }
                if (h.getCost().signum() < 0) {
                    throw new BusinessRuleException(Msg.t("error.trip.aQuoteCannotHaveA"));
                }
                hotels.add(i);
            }
        }
        List<Integer> transports = new ArrayList<>();
        for (int i = 0; i < form.getTransports().size(); i++) {
            TripForm.TransportQuote t = form.getTransports().get(i);
            if (t.isFilled()) {
                if (t.getType() == null) {
                    throw new BusinessRuleException(Msg.t("error.trip.transportQuoteNeedsAType", t.getProvider().trim()));
                }
                if (t.getCost().signum() < 0) {
                    throw new BusinessRuleException(Msg.t("error.trip.aQuoteCannotHaveA"));
                }
                transports.add(i);
            }
        }
        if (hotels.size() < 2) {
            throw new BusinessRuleException(Msg.t("error.trip.atLeast2HotelQuotes", hotels.size()));
        }
        if (transports.size() < 2) {
            throw new BusinessRuleException(Msg.t("error.trip.atLeast2TransportQuotes", transports.size()));
        }
        Integer h = form.getSelectedHotel();
        Integer t = form.getSelectedTransport();
        if (h == null || !hotels.contains(h)) {
            throw new BusinessRuleException(Msg.t("error.trip.selectOneOfTheHotel"));
        }
        if (t == null || !transports.contains(t)) {
            throw new BusinessRuleException(Msg.t("error.trip.selectOneOfTheTransport"));
        }
        BigDecimal hotelCost = form.getHotels().get(h).getCost();
        BigDecimal transportCost = form.getTransports().get(t).getCost();
        BigDecimal cheapestHotel = hotels.stream().map(i -> form.getHotels().get(i).getCost()).min(BigDecimal::compareTo).orElseThrow();
        BigDecimal cheapestTransport = transports.stream().map(i -> form.getTransports().get(i).getCost()).min(BigDecimal::compareTo).orElseThrow();
        boolean justificationNeeded = hotelCost.compareTo(cheapestHotel) > 0 || transportCost.compareTo(cheapestTransport) > 0;
        if (justificationNeeded && (form.getJustification() == null || form.getJustification().isBlank())) {
            throw new BusinessRuleException(Msg.t("error.trip.youDidNotSelectThe"));
        }
        BigDecimal perDiem = playerRate.multiply(BigDecimal.valueOf((long) players * days))
                .add(staffRate.multiply(BigDecimal.valueOf((long) staff * days)));
        return new Plan(days, players, staff, players + staff, playerRate, staffRate, perDiem, h, hotelCost, cheapestHotel,
                t, transportCost, cheapestTransport, justificationNeeded, hotelCost.add(transportCost).add(perDiem));
    }

    /** actual &gt; planned x (100 + percent) / 100 */
    public static boolean isOverBudget(BigDecimal planned, BigDecimal actual, int percent) {
        if (planned == null || actual == null) {
            return false;
        }
        return actual.multiply(BigDecimal.valueOf(100)).compareTo(planned.multiply(BigDecimal.valueOf(100L + percent))) > 0;
    }
}
