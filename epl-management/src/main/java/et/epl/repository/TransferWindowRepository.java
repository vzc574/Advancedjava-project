package et.epl.repository;

import et.epl.entity.TransferWindow;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TransferWindowRepository extends JpaRepository<TransferWindow, Integer> {

    List<TransferWindow> findAllByOrderByStartDateDesc();

    /** The window that contains the day (windows never overlap, see TransferWindowService). */
    @Query("SELECT w FROM TransferWindow w WHERE w.startDate <= :day AND w.endDate >= :day ORDER BY w.endDate DESC")
    List<TransferWindow> findOpenOn(@Param("day") LocalDate day);

    /** The next window that starts after the day. */
    Optional<TransferWindow> findFirstByStartDateAfterOrderByStartDateAsc(LocalDate day);

    /** Any window that overlaps [start, end]. */
    @Query("SELECT COUNT(w) > 0 FROM TransferWindow w WHERE w.startDate <= :end AND w.endDate >= :start")
    boolean overlaps(@Param("start") LocalDate start, @Param("end") LocalDate end);
}
