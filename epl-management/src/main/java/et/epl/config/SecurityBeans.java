package et.epl.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.session.HttpSessionEventPublisher;

/**
 * Security beans used by services as well as by SecurityConfig. They live in their own class so that
 * SecurityConfig -> login handler -> AccountService -> PasswordEncoder is not a circular dependency.
 */
@Configuration
public class SecurityBeans {

    /** BCrypt: the existing "$2a$10$" hashes from schema.sql work, new hashes use cost 10 too. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    /**
     * All logged-in sessions. Used for "max 1 session per user" and by UserManagementService to end the
     * sessions of a user who is deactivated or whose password is reset.
     */
    @Bean
    public SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    /** Tells Spring Security when a session ends, needed for the session registry. */
    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }
}
