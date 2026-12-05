package et.epl.repository;

import et.epl.entity.MedicalRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MedicalRecordRepository extends JpaRepository<MedicalRecord, Integer> {

    @Query("SELECT r FROM MedicalRecord r JOIN FETCH r.player JOIN FETCH r.club JOIN FETCH r.createdBy WHERE r.id = :id")
    Optional<MedicalRecord> findFull(@Param("id") Integer id);

    /** Records of a player written by one club's medical staff, newest first. */
    @Query("SELECT r FROM MedicalRecord r JOIN FETCH r.createdBy WHERE r.player.id = :playerId AND r.club.id = :clubId "
            + "ORDER BY r.recordDate DESC, r.id DESC")
    List<MedicalRecord> findByPlayerAndClub(@Param("playerId") Integer playerId, @Param("clubId") Integer clubId);

    /** Every record of a player (the player's own view), newest first. */
    @Query("SELECT r FROM MedicalRecord r JOIN FETCH r.club JOIN FETCH r.createdBy WHERE r.player.id = :playerId "
            + "ORDER BY r.recordDate DESC, r.id DESC")
    List<MedicalRecord> findByPlayer(@Param("playerId") Integer playerId);

    /** Open injuries / illnesses / surgeries of a club (not returned yet). */
    @Query("SELECT r FROM MedicalRecord r JOIN FETCH r.player WHERE r.club.id = :clubId "
            + "AND r.type <> et.epl.entity.enums.MedicalRecordType.CHECKUP AND r.actualReturn IS NULL ORDER BY r.expectedReturn")
    List<MedicalRecord> findOpenByClub(@Param("clubId") Integer clubId);

    /** Open injuries of one player. */
    @Query("SELECT r FROM MedicalRecord r WHERE r.player.id = :playerId "
            + "AND r.type <> et.epl.entity.enums.MedicalRecordType.CHECKUP AND r.actualReturn IS NULL ORDER BY r.recordDate")
    List<MedicalRecord> findOpenByPlayer(@Param("playerId") Integer playerId);

    /** Injury counts of a period: club id, club name, body part, severity, count (no personal data). */
    @Query("SELECT r.club.id, r.club.name, r.bodyPart, r.severity, COUNT(r) FROM MedicalRecord r "
            + "WHERE r.type = et.epl.entity.enums.MedicalRecordType.INJURY AND r.recordDate >= :from AND r.recordDate < :to "
            + "GROUP BY r.club.id, r.club.name, r.bodyPart, r.severity ORDER BY r.club.name, r.bodyPart")
    List<Object[]> injuryCounts(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** A club's records whose player is no longer at the club (retention review). */
    @Query("SELECT r FROM MedicalRecord r JOIN FETCH r.player p LEFT JOIN p.club pc WHERE r.club.id = :clubId "
            + "AND (pc IS NULL OR pc.id <> :clubId OR p.status = et.epl.entity.enums.PlayerStatus.RELEASED) ORDER BY r.recordDate")
    List<MedicalRecord> findOfFormerPlayers(@Param("clubId") Integer clubId);
}
