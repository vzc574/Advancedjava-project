package et.epl.repository;

import java.util.Optional;
import et.epl.entity.StadiumBooking;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface StadiumBookingRepository extends JpaRepository<StadiumBooking, Integer> {

    // check for double bookings
    List<StadiumBooking> findByStadiumIdAndStartTimeBetween(Integer stadiumId, LocalDateTime from, LocalDateTime to);

    List<StadiumBooking> findByClubId(Integer clubId);

    Optional<StadiumBooking> findByFixtureId(Integer fixtureId);
}
