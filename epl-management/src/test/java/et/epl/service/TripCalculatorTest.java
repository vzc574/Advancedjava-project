package et.epl.service;

import et.epl.dto.TripForm;
import et.epl.entity.enums.TransportType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TripCalculatorTest {

    private static final BigDecimal PLAYER = new BigDecimal("1500");
    private static final BigDecimal STAFF = new BigDecimal("2000");

    /** 3 days, hotels 120,000 / 100,000, transports 60,000 / 80,000; selected: the cheapest of each. */
    private static TripForm form() {
        TripForm f = new TripForm();
        f.setFixtureId(1);
        f.setDepartureDate(LocalDate.of(2027, 1, 9));
        f.setReturnDate(LocalDate.of(2027, 1, 11));
        hotel(f, 0, "Haile Resort", "120000");
        hotel(f, 1, "Lewi Hotel", "100000");
        transport(f, 0, "Selam Bus", "60000");
        transport(f, 1, "Sky Bus", "80000");
        f.setSelectedHotel(1);
        f.setSelectedTransport(0);
        return f;
    }

    private static void hotel(TripForm f, int i, String name, String cost) {
        TripForm.HotelQuote h = f.getHotels().get(i);
        h.setHotelName(name);
        h.setNights(2);
        h.setRooms(12);
        h.setCost(new BigDecimal(cost));
    }

    private static void transport(TripForm f, int i, String provider, String cost) {
        TripForm.TransportQuote t = f.getTransports().get(i);
        t.setType(TransportType.BUS);
        t.setProvider(provider);
        t.setCost(new BigDecimal(cost));
    }

    @Test
    void perDiemDaysCountBothEnds() {
        assertThat(TripCalculator.perDiemDays(LocalDate.of(2027, 1, 9), LocalDate.of(2027, 1, 11))).isEqualTo(3);
        assertThat(TripCalculator.perDiemDays(LocalDate.of(2027, 1, 9), LocalDate.of(2027, 1, 9))).isEqualTo(1);
        assertThatThrownBy(() -> TripCalculator.perDiemDays(LocalDate.of(2027, 1, 9), LocalDate.of(2027, 1, 8)))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void plannedTotalIsHotelPlusTransportPlusPerDiems() {
        TripCalculator.Plan p = TripCalculator.plan(form(), 20, 3, PLAYER, STAFF);
        // per diem: 20 x 1,500 x 3 + 3 x 2,000 x 3 = 90,000 + 18,000
        assertThat(p.days()).isEqualTo(3);
        assertThat(p.travelling()).isEqualTo(23);
        assertThat(p.perDiemTotal()).isEqualByComparingTo("108000");
        assertThat(p.plannedTotal()).isEqualByComparingTo("268000");   // 100,000 + 60,000 + 108,000
        assertThat(p.justificationNeeded()).isFalse();
    }

    @Test
    void fewerThanTwoQuotesIsRejected() {
        TripForm f = form();
        f.getHotels().get(0).setHotelName(null);
        f.getHotels().get(0).setCost(null);
        assertThatThrownBy(() -> TripCalculator.plan(f, 20, 3, PLAYER, STAFF)).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("2 hotel quotes");

        TripForm g = form();
        g.getTransports().get(1).setProvider("  ");
        assertThatThrownBy(() -> TripCalculator.plan(g, 20, 3, PLAYER, STAFF)).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("2 transport quotes");
    }

    @Test
    void notCheapestWithoutJustificationIsRejected() {
        TripForm f = form();
        f.setSelectedHotel(0);   // 120,000 while 100,000 exists
        assertThatThrownBy(() -> TripCalculator.plan(f, 20, 3, PLAYER, STAFF)).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("justification");

        f.setJustification("The cheaper hotel is 25 km from the stadium");
        TripCalculator.Plan p = TripCalculator.plan(f, 20, 3, PLAYER, STAFF);
        assertThat(p.justificationNeeded()).isTrue();
        assertThat(p.plannedTotal()).isEqualByComparingTo("288000");
    }

    @Test
    void nobodyTravellingIsRejected() {
        assertThatThrownBy(() -> TripCalculator.plan(form(), 0, 0, PLAYER, STAFF)).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void overBudgetMeansMoreThanTenPercentAbovePlan() {
        BigDecimal planned = new BigDecimal("268000");
        assertThat(TripCalculator.isOverBudget(planned, new BigDecimal("294800"), 10)).isFalse();     // exactly +10%
        assertThat(TripCalculator.isOverBudget(planned, new BigDecimal("294800.01"), 10)).isTrue();
        assertThat(TripCalculator.isOverBudget(planned, new BigDecimal("200000"), 10)).isFalse();
        assertThat(TripCalculator.isOverBudget(planned, null, 10)).isFalse();
    }
}
