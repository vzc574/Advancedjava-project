package et.epl.security;

import et.epl.entity.enums.Role;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * The logged-in user, kept by Spring Security in the HTTP session.
 * Built by {@link CustomUserDetailsService} from the users table.
 *
 * In controllers use {@link CurrentUser} (or @AuthenticationPrincipal UserPrincipal user).
 * In Thymeleaf use sec:authentication="principal.fullName" or ${#authentication.principal.clubId}.
 */
public class UserPrincipal implements UserDetails, CredentialsContainer {

    private final Integer id;
    private final String username;
    private String password;            // BCrypt hash; erased by Spring Security after login
    private final String fullName;
    private final Role role;
    private final Integer clubId;       // null for ADMIN and GOVERNMENT
    private final String clubName;      // shown in the header
    private final Integer playerId;     // only for PLAYER
    private final boolean active;
    private final boolean accountNonLocked;   // false while blocked after 5 failed logins

    public UserPrincipal(Integer id, String username, String password, String fullName, Role role,
                         Integer clubId, String clubName, Integer playerId, boolean active,
                         boolean accountNonLocked) {
        this.id = id;
        this.username = username;
        this.password = password;
        this.fullName = fullName;
        this.role = role;
        this.clubId = clubId;
        this.clubName = clubName;
        this.playerId = playerId;
        this.active = active;
        this.accountNonLocked = accountNonLocked;
    }

    /** One authority per user: "ROLE_DIRECTOR", so hasRole('DIRECTOR') works. */
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonLocked() {
        return accountNonLocked;
    }

    @Override
    public boolean isEnabled() {
        return active;
    }

    /** Removes the password hash from the session copy once the login is checked. */
    @Override
    public void eraseCredentials() {
        this.password = null;
    }

    public Integer getId() {
        return id;
    }

    public String getFullName() {
        return fullName;
    }

    public Role getRole() {
        return role;
    }

    /** "DIRECTOR" -> "Director", for the header. */
    public String getRoleLabel() {
        String name = role.name();
        return name.charAt(0) + name.substring(1).toLowerCase();
    }

    public Integer getClubId() {
        return clubId;
    }

    public String getClubName() {
        return clubName;
    }

    public Integer getPlayerId() {
        return playerId;
    }

    public boolean isActive() {
        return active;
    }

    /** Needed for "max 1 session per user": Spring compares principals with equals(). */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof UserPrincipal other)) {
            return false;
        }
        return Objects.equals(username, other.username);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(username);
    }

    @Override
    public String toString() {
        return "UserPrincipal{id=" + id + ", username=" + username + ", role=" + role + ", clubId=" + clubId + "}";
    }
}
