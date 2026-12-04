package et.epl;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Starts the application. This class is in the package "et.epl" so Spring finds
 * every sub-package: entity, repository, service, controller, config, security, dto.
 */
@SpringBootApplication
public class EplManagementApplication {

    /** Ethiopian time for the whole JVM (dates in reports, LocalDate.now() in libraries); the cron jobs name the zone too. */
    public static final String TIME_ZONE = "Africa/Addis_Ababa";

    public static void main(String[] args) {
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(TIME_ZONE));
        SpringApplication.run(EplManagementApplication.class, args);
    }
}
