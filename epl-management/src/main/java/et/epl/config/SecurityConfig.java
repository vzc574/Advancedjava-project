package et.epl.config;

import et.epl.security.AuditLogoutHandler;
import et.epl.security.LoginFailureHandler;
import et.epl.security.PasswordChangeRequiredFilter;
import et.epl.security.RoleBasedSuccessHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

/**
 * Who may open which URL. The users come from the database through
 * et.epl.security.CustomUserDetailsService (found automatically because it is a @Service).
 *
 * The rules are checked from top to bottom; the first matching rule wins.
 *
 * <p>Stage 12B security headers on every response:
 * <ul>
 *   <li>Content-Security-Policy {@link #CSP}: scripts, styles, images, fonts and connections ONLY from this server.
 *       There is no inline JavaScript in any template. style-src-attr 'unsafe-inline' allows only style="..."
 *       ATTRIBUTES (progress-bar widths and club colours computed on the server), never &lt;style&gt; blocks or scripts.</li>
 *   <li>X-Content-Type-Options: nosniff; X-Frame-Options: DENY (+ frame-ancestors 'none');
 *       Referrer-Policy: strict-origin-when-cross-origin; Permissions-Policy: no microphone, location, payment; the camera
 *       only for this site (Stage 15A gate scanning).</li>
 *   <li>Strict-Transport-Security only in the prod profile (app.security.hsts=true), because it needs HTTPS.</li>
 * </ul>
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final RoleBasedSuccessHandler successHandler;
    private final LoginFailureHandler failureHandler;
    private final AuditLogoutHandler auditLogoutHandler;
    private final boolean hsts;

    public static final String CSP = "default-src 'self'; script-src 'self'; style-src 'self'; "
            + "img-src 'self' data:; font-src 'self'; connect-src 'self'; "
            + "object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'";
    /** Stage 15A: the camera only for this site (gate/scan reads ticket QR codes); everything else stays off. */
    public static final String PERMISSIONS_POLICY = "camera=(self), microphone=(), geolocation=(), payment=(), usb=()";

    public SecurityConfig(RoleBasedSuccessHandler successHandler, LoginFailureHandler failureHandler,
                          AuditLogoutHandler auditLogoutHandler,
                          @Value("${app.security.hsts:false}") boolean hsts) {
        this.successHandler = successHandler;
        this.failureHandler = failureHandler;
        this.auditLogoutHandler = auditLogoutHandler;
        this.hsts = hsts;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, SessionRegistry sessionRegistry) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                // static files and error pages
                .requestMatchers("/css/**", "/js/**", "/images/**", "/favicon.ico").permitAll()
                // uploaded photos and logos (receipts are NOT here: they are private)
                .requestMatchers("/uploads/**").permitAll()
                .requestMatchers("/error", "/error/**").permitAll()
                // uptime check: UP / DOWN only (application.properties: no details, every other endpoint is off)
                .requestMatchers("/actuator/health").permitAll()
                .requestMatchers("/actuator/**").denyAll()
                // public pages
                .requestMatchers("/", "/clubs", "/club/**", "/fixtures", "/standings", "/transparency",
                        "/transparency.csv", "/news/**").permitAll()
                // Stage 13: public player profiles, statistics and trophies
                .requestMatchers("/players", "/players/**", "/stats", "/trophies").permitAll()
                // Stage 15A: public ticket sale (no login; rate-limited by TicketRateLimiter)
                .requestMatchers("/tickets", "/tickets/**").permitAll()
                // Stage 16A: integrity reporting is open to everyone (anonymous reports)
                .requestMatchers("/integrity", "/integrity/**").permitAll()
                .requestMatchers("/login").permitAll()
                // role areas
                .requestMatchers("/player/**").hasRole("PLAYER")
                .requestMatchers("/manager/**").hasRole("MANAGER")
                .requestMatchers("/director/**").hasRole("DIRECTOR")
                // the admin and government menus also link to the transfer history (read-only)
                .requestMatchers("/market/transfer-history").hasAnyRole("DIRECTOR", "MANAGER", "ADMIN", "GOVERNMENT")
                // Stage 10: managers follow the market read-only; every change (list, bid, offer, terms) is a director's
                .requestMatchers("/market/direct-transfer", "/market/direct-transfer/**").hasRole("DIRECTOR")
                .requestMatchers(org.springframework.http.HttpMethod.POST, "/market/**").hasRole("DIRECTOR")
                .requestMatchers("/market/**").hasAnyRole("DIRECTOR", "MANAGER")
                // Stage 10: WebSocket handshake of the live auction (STOMP messages are checked in WebSocketSecurityConfig)
                .requestMatchers("/ws", "/ws/**").hasAnyRole("DIRECTOR", "MANAGER")
                .requestMatchers("/admin/**").hasRole("ADMIN")
                .requestMatchers("/government/**").hasRole("GOVERNMENT")
                // Stage 15A: ticket scanning at the stadium gates
                .requestMatchers("/gate", "/gate/**").hasRole("GATE")
                .requestMatchers("/referee", "/referee/**").hasRole("REFEREE")
                // Stage 16B: medical staff portal; the club checks are in MedicalService
                .requestMatchers("/medical", "/medical/**").hasRole("MEDICAL")
                // Stage 17A: youth academy (academy staff and the club director); the club checks are in AcademyService
                .requestMatchers("/academy", "/academy/**").hasAnyRole("ACADEMY", "DIRECTOR")
                // any logged-in user
                .requestMatchers("/profile", "/profile/**", "/dashboard").authenticated()
                // everything not listed above: must be logged in
                .anyRequest().authenticated())

            .formLogin(form -> form
                .loginPage("/login")                 // GET  /login -> LoginController
                .loginProcessingUrl("/login")        // POST /login -> checked by Spring Security
                .usernameParameter("username")
                .passwordParameter("password")
                .successHandler(successHandler)
                .failureHandler(failureHandler)
                .permitAll())

            .logout(logout -> logout
                .logoutUrl("/logout")                // POST only, because CSRF is on
                .addLogoutHandler(auditLogoutHandler)
                .logoutSuccessUrl("/login?logout")
                .invalidateHttpSession(true)
                .clearAuthentication(true)
                .deleteCookies("EPLSESSION", "JSESSIONID")
                .permitAll())

            .headers(headers -> {
                headers.contentSecurityPolicy(csp -> csp.policyDirectives(CSP))
                        .frameOptions(frame -> frame.deny())
                        .contentTypeOptions(org.springframework.security.config.Customizer.withDefaults())
                        .referrerPolicy(ref -> ref.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .addHeaderWriter(new StaticHeadersWriter("Permissions-Policy", PERMISSIONS_POLICY));
                if (hsts) {
                    headers.httpStrictTransportSecurity(h -> h.includeSubDomains(true).maxAgeInSeconds(31_536_000));
                } else {
                    headers.httpStrictTransportSecurity(h -> h.disable());
                }
            })

            // logged in but wrong role -> our 403 page (ErrorPageController)
            .exceptionHandling(ex -> ex.accessDeniedPage("/error/403"))

            .sessionManagement(session -> session
                // a new session id after login, so a stolen pre-login id is useless
                .sessionFixation(fix -> fix.changeSessionId())
                // one session per user: logging in again ends the older session
                .maximumSessions(1)
                .sessionRegistry(sessionRegistry)
                .expiredUrl("/login?expired"))

            // a user with a temporary password can only open /profile until he changes it
            .addFilterAfter(new PasswordChangeRequiredFilter(), AuthorizationFilter.class);

        // CSRF protection is ON (the default). Thymeleaf adds the token to every form with th:action.
        return http.build();
    }
}
