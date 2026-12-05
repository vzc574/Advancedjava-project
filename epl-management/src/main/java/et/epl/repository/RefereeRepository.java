package et.epl.repository;

import et.epl.entity.Referee;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RefereeRepository extends JpaRepository<Referee, Integer> {

    @Query("SELECT r FROM Referee r JOIN FETCH r.user ORDER BY r.user.fullName")
    List<Referee> findAllWithUser();

    @Query("SELECT r FROM Referee r JOIN FETCH r.user WHERE r.id = :id")
    Optional<Referee> findWithUser(@Param("id") Integer id);

    @Query("SELECT r FROM Referee r JOIN FETCH r.user WHERE r.user.id = :userId")
    Optional<Referee> findByUserId(@Param("userId") Integer userId);

    boolean existsByLicenceNo(String licenceNo);
}
