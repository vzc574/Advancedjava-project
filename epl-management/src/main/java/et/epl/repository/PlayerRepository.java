package et.epl.repository;

import et.epl.entity.Player;
import et.epl.entity.enums.PlayerStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PlayerRepository extends JpaRepository<Player, Integer> {

    // squad page
    List<Player> findByClubId(Integer clubId);

    List<Player> findByClubIdAndStatus(Integer clubId, PlayerStatus status);

    List<Player> findByClubIdAndStatusInOrderByLastNameAscFirstNameAsc(Integer clubId, Collection<PlayerStatus> statuses);

    long countByClubIdAndStatusIn(Integer clubId, Collection<PlayerStatus> statuses);

    // admin: PENDING players waiting for approval
    List<Player> findByStatusOrderByRegisteredAtAsc(PlayerStatus status);

    // stops double registration
    Optional<Player> findByNationalId(String nationalId);

    boolean existsByNationalId(String nationalId);

    /**
     * "List a player": ACTIVE players of the club with an ACTIVE contract that has not ended, who are not on the
     * market already and not in a transfer that is still in progress.
     */
    @Query("SELECT p FROM Player p WHERE p.club.id = :clubId AND p.status = et.epl.entity.enums.PlayerStatus.ACTIVE "
            + "AND EXISTS (SELECT c FROM Contract c WHERE c.player = p AND c.status = et.epl.entity.enums.ContractStatus.ACTIVE "
            + "  AND c.endDate >= :today) "
            + "AND NOT EXISTS (SELECT l FROM TransferListing l WHERE l.player = p AND l.status = et.epl.entity.enums.ListingStatus.OPEN) "
            + "AND NOT EXISTS (SELECT t FROM Transfer t WHERE t.player = p AND t.status IN "
            + "  (et.epl.entity.enums.TransferStatus.AWAITING_SELLER, et.epl.entity.enums.TransferStatus.AWAITING_PLAYER, "
            + "   et.epl.entity.enums.TransferStatus.PENDING)) "
            + "ORDER BY p.lastName, p.firstName")
    List<Player> findListable(@Param("clubId") Integer clubId, @Param("today") java.time.LocalDate today);

    /** Direct transfer: players of OTHER clubs (ACTIVE / INJURED) and free agents (no club). */
    @Query("SELECT p FROM Player p LEFT JOIN FETCH p.club WHERE (p.club IS NULL OR p.club.id <> :clubId) "
            + "AND p.status IN (et.epl.entity.enums.PlayerStatus.ACTIVE, et.epl.entity.enums.PlayerStatus.INJURED) "
            + "ORDER BY p.lastName, p.firstName")
    List<Player> findTransferTargets(@Param("clubId") Integer clubId);

    /** ACTIVE players of a club who do not have a user account yet (for new PLAYER accounts). */
    @Query("SELECT p FROM Player p WHERE p.club.id = :clubId AND p.status = :status "
            + "AND NOT EXISTS (SELECT u FROM User u WHERE u.player = p) ORDER BY p.lastName, p.firstName")
    List<Player> findWithoutAccount(@Param("clubId") Integer clubId, @Param("status") PlayerStatus status);

    /** Players with a photo (admin/photos). */
    @Query("SELECT p FROM Player p LEFT JOIN FETCH p.club WHERE p.photoUrl IS NOT NULL ORDER BY p.lastName, p.firstName")
    List<Player> findWithPhoto();

    /** admin/player-approvals: registrations waiting, oldest first, with the club. */
    @Query("SELECT p FROM Player p JOIN FETCH p.club WHERE p.status = et.epl.entity.enums.PlayerStatus.PENDING "
            + "ORDER BY p.registeredAt, p.id")
    List<Player> findPendingWithClub();

    /** admin/player-approvals: the last rejected registrations. */
    @Query("SELECT p FROM Player p LEFT JOIN FETCH p.club WHERE p.status = et.epl.entity.enums.PlayerStatus.REJECTED "
            + "ORDER BY p.registeredAt DESC, p.id DESC LIMIT 20")
    List<Player> findRecentlyRejected();

    /** Is the shirt number used by another registered (not rejected / released) player of the club? */
    @Query("SELECT COUNT(p) > 0 FROM Player p WHERE p.club.id = :clubId AND p.shirtNumber = :number AND p.id <> :exceptId "
            + "AND p.status NOT IN (et.epl.entity.enums.PlayerStatus.REJECTED, et.epl.entity.enums.PlayerStatus.RELEASED)")
    boolean shirtTaken(@Param("clubId") Integer clubId, @Param("number") Integer number, @Param("exceptId") Integer exceptId);

    /** Same name and date of birth as another player (a possible double registration). */
    @Query("SELECT COUNT(p) > 0 FROM Player p WHERE LOWER(p.firstName) = LOWER(:first) AND LOWER(p.lastName) = LOWER(:last) "
            + "AND p.dateOfBirth = :dob AND p.id <> :exceptId")
    boolean samePersonExists(@Param("first") String first, @Param("last") String last, @Param("dob") java.time.LocalDate dob,
                             @Param("exceptId") Integer exceptId);

    /** Registered players of the club without a running contract (director: "New contract"). */
    @Query("SELECT p FROM Player p WHERE p.club.id = :clubId AND p.status IN (et.epl.entity.enums.PlayerStatus.ACTIVE, "
            + "et.epl.entity.enums.PlayerStatus.INJURED, et.epl.entity.enums.PlayerStatus.SUSPENDED) AND NOT EXISTS ("
            + "SELECT c FROM Contract c WHERE c.player = p AND c.status = et.epl.entity.enums.ContractStatus.ACTIVE AND c.endDate >= :today) "
            + "ORDER BY p.lastName, p.firstName")
    List<Player> findWithoutRunningContract(@Param("clubId") Integer clubId, @Param("today") java.time.LocalDate today);

    /** Players of the club in these statuses (squad size for the approval checks). */
    @Query("SELECT p FROM Player p WHERE p.club.id = :clubId AND p.status IN :statuses")
    List<Player> findByClubAndStatuses(@Param("clubId") Integer clubId, @Param("statuses") java.util.Collection<et.epl.entity.enums.PlayerStatus> statuses);

    /** Players in these statuses WITH their club, sorted by club and name (admin/discipline: one query, no lazy loading). */
    @Query("SELECT p FROM Player p JOIN FETCH p.club c WHERE p.status IN :statuses ORDER BY c.name, p.lastName, p.firstName")
    List<Player> findWithClubByStatusIn(@Param("statuses") Collection<PlayerStatus> statuses);

    /** Squad size per club (players in these statuses): [clubId, count] rows, one query for the admin club list. */
    @Query("SELECT p.club.id, COUNT(p) FROM Player p WHERE p.club IS NOT NULL AND p.status IN :statuses GROUP BY p.club.id")
    List<Object[]> countPerClub(@Param("statuses") Collection<PlayerStatus> statuses);

    /** Stage 13: a player with the club loaded (club-side profile editing). */
    @Query("SELECT p FROM Player p LEFT JOIN FETCH p.club WHERE p.id = :id")
    Optional<Player> findWithClubById(@Param("id") Integer id);
}
