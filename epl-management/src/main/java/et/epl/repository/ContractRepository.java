package et.epl.repository;

import et.epl.entity.Contract;
import et.epl.entity.enums.ContractStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ContractRepository extends JpaRepository<Contract, Integer> {

    List<Contract> findByClubId(Integer clubId);

    List<Contract> findByPlayerId(Integer playerId);

    // the player's current contract
    Optional<Contract> findFirstByPlayerIdAndStatus(Integer playerId, ContractStatus status);

    List<Contract> findByEndDateBefore(LocalDate date);

    /** Transfers: the contract that is ACTIVE and not yet ended on the day ("under contract"). */
    @Query("SELECT c FROM Contract c WHERE c.player.id = :playerId AND c.status = :status AND c.endDate >= :day "
            + "ORDER BY c.endDate DESC LIMIT 1")
    Optional<Contract> findRunning(@Param("playerId") Integer playerId, @Param("status") ContractStatus status,
                                   @Param("day") LocalDate day);

    /** All ACTIVE contracts of the player (closed when a transfer is approved). */
    List<Contract> findByPlayerIdAndStatus(Integer playerId, ContractStatus status);

    // contracts ending soon
    List<Contract> findByClubIdAndStatusAndEndDateBetween(Integer clubId, ContractStatus status, LocalDate from, LocalDate to);

    /**
     * Payroll: ACTIVE contracts that run during the month (start before its end, end after its start).
     * clubId null = all clubs (the monthly scheduler).
     */
    @Query("SELECT c FROM Contract c WHERE c.status = :status AND c.startDate <= :monthEnd AND c.endDate >= :monthStart "
            + "AND (:clubId IS NULL OR c.club.id = :clubId)")
    List<Contract> findRunningInMonth(@Param("status") ContractStatus status, @Param("monthStart") LocalDate monthStart,
                                      @Param("monthEnd") LocalDate monthEnd, @Param("clubId") Integer clubId);

    /** Contracts of a status ending on one of the days (daily ContractEndingSoonEvent), with player and club. */
    @Query("SELECT c FROM Contract c JOIN FETCH c.player JOIN FETCH c.club WHERE c.status = :status AND c.endDate IN :days")
    List<Contract> findEndingOn(@Param("status") ContractStatus status, @Param("days") java.util.Collection<LocalDate> days);

    /** director/contracts: every contract of the club with its player. */
    @Query("SELECT c FROM Contract c JOIN FETCH c.player WHERE c.club.id = :clubId ORDER BY c.endDate DESC, c.id DESC")
    List<Contract> findForClub(@Param("clubId") Integer clubId);

    /** One contract with player and club (detail pages; the caller checks the club). */
    @Query("SELECT c FROM Contract c JOIN FETCH c.player JOIN FETCH c.club WHERE c.id = :id")
    java.util.Optional<Contract> findFull(@Param("id") Integer id);

    /** player/contract: every contract of the player, newest first. */
    @Query("SELECT c FROM Contract c JOIN FETCH c.club WHERE c.player.id = :playerId ORDER BY c.startDate DESC, c.id DESC")
    List<Contract> findForPlayer(@Param("playerId") Integer playerId);

    /** True if the player has an ACTIVE contract that has not ended before :day. */
    @Query("SELECT COUNT(c) > 0 FROM Contract c WHERE c.player.id = :playerId AND c.status = et.epl.entity.enums.ContractStatus.ACTIVE "
            + "AND c.endDate >= :day")
    boolean hasRunning(@Param("playerId") Integer playerId, @Param("day") LocalDate day);

    /** The running contracts (status, still valid on the day) of many players at once: one query instead of one per player. */
    @Query("SELECT c FROM Contract c WHERE c.player.id IN :playerIds AND c.status = :status AND c.endDate >= :day")
    List<Contract> findRunningForPlayers(@Param("playerIds") java.util.Collection<Integer> playerIds,
                                         @Param("status") ContractStatus status, @Param("day") LocalDate day);
}
