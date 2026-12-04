package et.epl.repository;

import et.epl.entity.Complaint;
import et.epl.entity.User;
import et.epl.entity.enums.ComplaintStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface ComplaintRepository extends JpaRepository<Complaint, Integer> {

    @Query("SELECT c FROM Complaint c LEFT JOIN FETCH c.resolvedBy WHERE c.player.id = :playerId "
            + "ORDER BY c.createdAt DESC, c.id DESC")
    List<Complaint> findByPlayerIdOrderByCreatedAtDesc(@Param("playerId") Integer playerId);

    // player dashboard: the latest complaint
    java.util.Optional<Complaint> findFirstByPlayerIdOrderByCreatedAtDescIdDesc(Integer playerId);

    List<Complaint> findByStatus(ComplaintStatus status);

    // "only one OPEN or IN_REVIEW complaint at a time"
    boolean existsByPlayerIdAndStatusIn(Integer playerId, Collection<ComplaintStatus> statuses);

    // admin/complaints: both filters optional (null = all); the club is the player's club
    @Query("SELECT c FROM Complaint c JOIN FETCH c.player p LEFT JOIN FETCH p.club "
            + "WHERE (:status IS NULL OR c.status = :status) AND (:clubId IS NULL OR p.club.id = :clubId) "
            + "ORDER BY c.createdAt DESC, c.id DESC")
    List<Complaint> search(@Param("status") ComplaintStatus status, @Param("clubId") Integer clubId);

    /** OPEN -> IN_REVIEW, only if still OPEN. Returns the number of changed rows. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Complaint c SET c.status = :newStatus WHERE c.id = :id AND c.status = :expected")
    int changeStatus(@Param("id") Integer id, @Param("expected") ComplaintStatus expected,
                     @Param("newStatus") ComplaintStatus newStatus);

    /** IN_REVIEW -> RESOLVED with a note, only if still IN_REVIEW. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Complaint c SET c.status = :resolved, c.resolutionNote = :note, c.resolvedBy = :admin, "
            + "c.resolvedAt = :now WHERE c.id = :id AND c.status = :expected")
    int resolve(@Param("id") Integer id, @Param("expected") ComplaintStatus expected,
                @Param("resolved") ComplaintStatus resolved, @Param("note") String note,
                @Param("admin") User admin, @Param("now") LocalDateTime now);
}
