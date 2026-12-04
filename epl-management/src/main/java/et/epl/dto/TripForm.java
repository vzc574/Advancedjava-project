package et.epl.dto;

import et.epl.entity.enums.TransportType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A trip request (manager/travel). The page shows 3 hotel and 3 transport rows; empty rows are ignored.
 * The rules (2+ quotes, justification when not the cheapest, ...) are checked in TripService.
 */
@Getter
@Setter
public class TripForm {

    public static final int QUOTE_ROWS = 3;

    @NotNull(message = "{validation.tripForm.chooseTheAwayMatch}")
    private Integer fixtureId;

    @NotNull(message = "{validation.tripForm.enterTheDepartureDate}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate departureDate;

    @NotNull(message = "{validation.tripForm.enterTheReturnDate}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate returnDate;

    private List<Integer> playerIds = new ArrayList<>();

    private List<Integer> staffIds = new ArrayList<>();

    private List<HotelQuote> hotels = new ArrayList<>();

    private List<TransportQuote> transports = new ArrayList<>();

    /** Index (0-2) of the selected hotel / transport row. */
    private Integer selectedHotel;

    private Integer selectedTransport;

    @Size(max = 255, message = "{validation.tripForm.theJustificationCanHaveAt}")
    private String justification;

    public TripForm() {
        for (int i = 0; i < QUOTE_ROWS; i++) {
            hotels.add(new HotelQuote());
            transports.add(new TransportQuote());
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class HotelQuote {
        private String hotelName;
        private Integer nights;
        private Integer rooms;
        private BigDecimal cost;
        private String note;

        /** A row counts as a quote when the hotel and the cost are filled in. */
        public boolean isFilled() {
            return hotelName != null && !hotelName.isBlank() && cost != null;
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class TransportQuote {
        private TransportType type;
        private String provider;
        private BigDecimal cost;
        private String note;

        public boolean isFilled() {
            return provider != null && !provider.isBlank() && cost != null;
        }
    }
}
