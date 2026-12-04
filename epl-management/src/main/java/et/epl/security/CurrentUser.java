package et.epl.security;

import et.epl.entity.enums.Role;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * The one place controllers and services get the logged-in user from.
 *
 * RULE: a club id ALWAYS comes from here (currentUser.clubId()), NEVER from a form field
 * or URL parameter. That is what stops a director from reading or changing another club.
 *
 * Usage:
 * <pre>
 * private final CurrentUser currentUser;            // constructor injection
 * Integer clubId = currentUser.clubId();             // throws 403 if the user has no club
 * Integer userId = currentUser.id();
 * </pre>
 * Alternative in a controller method parameter: {@code @AuthenticationPrincipal UserPrincipal user}.
 */
@Component
public class CurrentUser {

    /** The logged-in user, or empty for a visitor who is not logged in. */
    public Optional<UserPrincipal> find() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserPrincipal principal) {
            return Optional.of(principal);
        }
        return Optional.empty();
    }

    /** The logged-in user. Throws if nobody is logged in. */
    public UserPrincipal get() {
        return find().orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Not logged in"));
    }

    public Integer id() {
        return get().getId();
    }

    public Role role() {
        return get().getRole();
    }

    public boolean hasRole(Role role) {
        return find().map(u -> u.getRole() == role).orElse(false);
    }

    /** The user's own club id. Throws AccessDeniedException (403) for users without a club (ADMIN, GOVERNMENT). */
    public Integer clubId() {
        Integer clubId = get().getClubId();
        if (clubId == null) {
            throw new AccessDeniedException("This account is not linked to a club");
        }
        return clubId;
    }

    /** The user's player id. Throws AccessDeniedException (403) if the user is not a player. */
    public Integer playerId() {
        Integer playerId = get().getPlayerId();
        if (playerId == null) {
            throw new AccessDeniedException("This account is not linked to a player");
        }
        return playerId;
    }
}
