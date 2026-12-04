package et.epl.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.time.ZoneId;

/**
 * - Clock: "now" for the whole application, in Ethiopian time. Services use LocalDate.now(clock),
 *   so tests can use a fixed clock.
 * - @EnableScheduling: turns on @Scheduled jobs (PayrollScheduler).
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(AppProperties.class)
public class AppConfig {

    public static final ZoneId ETHIOPIA = ZoneId.of("Africa/Addis_Ababa");

    /** "Now" in the time zone of app.timezone. */
    @Bean
    public Clock clock(AppProperties app) {
        return Clock.system(app.timezone());
    }
}
