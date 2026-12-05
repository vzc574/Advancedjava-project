package et.epl.repository;

import et.epl.entity.AcademyHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AcademyHistoryRepository extends JpaRepository<AcademyHistory, Integer> {

    @Query("SELECT h FROM AcademyHistory h JOIN FETCH h.club WHERE h.personKey = :key ORDER BY h.fromDate")
    List<AcademyHistory> findByPerson(@Param("key") String personKey);

    /** Same name, different person (date of birth) = possible age fraud. */
    @Query("SELECT h FROM AcademyHistory h JOIN FETCH h.club WHERE h.nameKey = :nameKey AND h.personKey <> :personKey")
    List<AcademyHistory> findSameNameOtherPerson(@Param("nameKey") String nameKey, @Param("personKey") String personKey);

    @Query("SELECT h FROM AcademyHistory h WHERE h.personKey = :key AND h.club.id = :clubId AND h.toDate IS NULL")
    List<AcademyHistory> findOpen(@Param("key") String personKey, @Param("clubId") Integer clubId);
}
