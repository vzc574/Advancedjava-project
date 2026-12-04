package et.epl.security;

import et.epl.entity.Club;
import et.epl.entity.Player;
import et.epl.entity.User;
import et.epl.repository.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads a user from the users table for Spring Security's login check.
 * Spring Security then compares the typed password with password_hash using BCrypt.
 */
@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;
    private final LoginAttemptService loginAttemptService;

    public CustomUserDetailsService(UserRepository userRepository, LoginAttemptService loginAttemptService) {
        this.userRepository = userRepository;
        this.loginAttemptService = loginAttemptService;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        User user = userRepository.findByUsername(username == null ? "" : username.trim())
                .filter(u -> Boolean.TRUE.equals(u.getActive()))
                // Same message for "missing" and "inactive": never tell an attacker which usernames exist
                .orElseThrow(() -> new UsernameNotFoundException("Unknown or inactive user"));

        Club club = user.getClub();
        Player player = user.getPlayer();
        return new UserPrincipal(
                user.getId(),
                user.getUsername(),
                user.getPasswordHash(),
                user.getFullName(),
                user.getRole(),
                club == null ? null : club.getId(),
                club == null ? null : club.getName(),
                player == null ? null : player.getId(),
                true,
                // A blocked user is refused BEFORE the password is checked, even with the right password
                !loginAttemptService.isBlocked(user.getUsername()));
    }
}
