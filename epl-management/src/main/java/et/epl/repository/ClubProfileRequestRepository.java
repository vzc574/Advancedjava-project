package et.epl.repository;

import et.epl.entity.ClubProfileRequest;
import et.epl.entity.enums.ProfileRequestStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ClubProfileRequestRepository extends JpaRepository<ClubProfileRequest, Integer> {

    boolean existsByClubIdAndStatus(Integer clubId, ProfileRequestStatus status);

    @Query("SELECT r FROM ClubProfileRequest r JOIN FETCH r.club c LEFT JOIN FETCH c.stadium JOIN FETCH r.requestedBy "
            + "LEFT JOIN FETCH r.reviewedBy WHERE r.status = :status ORDER BY r.createdAt, r.id")
    List<ClubProfileRequest> findByStatusFull(@Param("status") ProfileRequestStatus status);

    @Query("SELECT r FROM ClubProfileRequest r JOIN FETCH r.club JOIN FETCH r.requestedBy LEFT JOIN FETCH r.reviewedBy "
            + "WHERE r.club.id = :clubId ORDER BY r.createdAt DESC, r.id DESC")
    List<ClubProfileRequest> findByClubFull(@Param("clubId") Integer clubId);

    @Query("SELECT r FROM ClubProfileRequest r JOIN FETCH r.club JOIN FETCH r.requestedBy LEFT JOIN FETCH r.reviewedBy "
            + "WHERE r.status <> et.epl.entity.enums.ProfileRequestStatus.PENDING ORDER BY r.reviewedAt DESC, r.id DESC LIMIT 30")
    List<ClubProfileRequest> findRecentDecisions();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ClubProfileRequest r JOIN FETCH r.club WHERE r.id = :id")
    Optional<ClubProfileRequest> findByIdForUpdate(@Param("id") Integer id);
}
