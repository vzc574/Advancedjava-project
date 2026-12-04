package et.epl.repository;

import et.epl.entity.User;
import et.epl.entity.enums.Role;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Integer> {

    // login
    Optional<User> findByUsername(String username);

    boolean existsByUsername(String username);

    // director: staff and users page
    List<User> findByClubId(Integer clubId);

    List<User> findByRole(Role role);

    Optional<User> findByPlayerId(Integer playerId);

    // "is there another director who can approve my request?"
    long countByClubIdAndRoleAndActiveTrueAndIdNot(Integer clubId, Role role, Integer userId);

    // staff users page
    List<User> findByClubIdOrderByFullNameAsc(Integer clubId);

    boolean existsByUsernameIgnoreCase(String username);

    /** admin/users: every filter optional (null = all). */
    @org.springframework.data.jpa.repository.Query("SELECT u FROM User u LEFT JOIN FETCH u.club "
            + "WHERE (:clubId IS NULL OR u.club.id = :clubId) AND (:role IS NULL OR u.role = :role) "
            + "AND (:active IS NULL OR u.active = :active) ORDER BY u.fullName")
    List<User> search(@org.springframework.data.repository.query.Param("clubId") Integer clubId,
                      @org.springframework.data.repository.query.Param("role") Role role,
                      @org.springframework.data.repository.query.Param("active") Boolean active);

    /** Successful login: remember when. */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @org.springframework.data.jpa.repository.Query("UPDATE User u SET u.lastLoginAt = :now WHERE u.id = :id")
    int touchLastLogin(@org.springframework.data.repository.query.Param("id") Integer id,
                       @org.springframework.data.repository.query.Param("now") java.time.LocalDateTime now);

    // travel and inventory: staff of a club
    List<User> findByClubIdAndRoleInAndActiveTrueOrderByFullNameAsc(Integer clubId, java.util.Collection<Role> roles);

    // audit log "User" filter
    List<User> findAllByOrderByFullNameAsc();

    @org.springframework.data.jpa.repository.Query("SELECT u.photoUrl FROM User u WHERE u.id = :id AND u.photoUrl IS NOT NULL")
    java.util.Optional<String> findPhotoUrl(@org.springframework.data.repository.query.Param("id") Integer id);

    /** Users with a profile picture (admin/photos). */
    @org.springframework.data.jpa.repository.Query("SELECT u FROM User u LEFT JOIN FETCH u.club WHERE u.photoUrl IS NOT NULL ORDER BY u.fullName")
    List<User> findWithPhoto();

    /** At least one ACTIVE user with this role (FirstAdminCreator: the inactive "system" admin does not count). */
    boolean existsByRoleAndActiveTrue(Role role);
}
