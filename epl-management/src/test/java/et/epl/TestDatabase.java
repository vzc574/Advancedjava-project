package et.epl;

import org.flywaydb.core.Flyway;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.testcontainers.mysql.MySQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;

/**
 * Every Spring test runs on ONE real MySQL 8.4 in Docker (Testcontainers), started once per test JVM:
 * <ol>
 *   <li>the user 'epl_app'@'%' (like db/create_database.sql);</li>
 *   <li>Flyway V1..V9 (src/main/resources/db/migration) + the demo data V9_1 (db/demo), as root; the callback
 *       afterMigrateApplied.sql gives epl_app the SAME insert-only rights as production;</li>
 *   <li>the application connects as epl_app; Boot's own Flyway (as root) then only validates the history.</li>
 * </ol>
 * Registered in src/test/resources/META-INF/spring.factories. Needs Docker.
 */
public class TestDatabase implements EnvironmentPostProcessor {

    public static final String APP_PASSWORD = "TestOnly!epl_app_2026";
    private static final String ROOT_PASSWORD = "TestOnly!root_2026";
    private static final String LOCATIONS = "classpath:db/migration,classpath:db/demo";
    private static final String URL_PARAMS = "?useSSL=false&allowPublicKeyRetrieval=true&connectionTimeZone=%2B03:00"
            + "&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8";

    private static MySQLContainer mysql;

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String url = start();
        environment.getPropertySources().addFirst(new MapPropertySource("testcontainers-mysql", Map.of(
                "spring.datasource.url", url,
                "spring.datasource.username", "epl_app",
                "spring.datasource.password", APP_PASSWORD,
                "spring.flyway.url", url,
                "spring.flyway.user", "root",
                "spring.flyway.password", ROOT_PASSWORD,
                "spring.flyway.locations", LOCATIONS,
                "spring.flyway.placeholders.app_host", "%")));
    }

    /** The JDBC url of the started and migrated database. */
    public static synchronized String start() {
        if (mysql == null) {
            MySQLContainer c = new MySQLContainer("mysql:8.4")
                    .withDatabaseName("epl_management")
                    .withUsername("root")
                    .withPassword(ROOT_PASSWORD)
                    .withEnv("TZ", "Africa/Addis_Ababa")
                    .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_unicode_ci");
            c.start();
            String url = "jdbc:mysql://" + c.getHost() + ":" + c.getMappedPort(3306) + "/epl_management" + URL_PARAMS;
            execute(url, "CREATE USER IF NOT EXISTS 'epl_app'@'%' IDENTIFIED BY '" + APP_PASSWORD + "'");
            Flyway.configure().dataSource(url, "root", ROOT_PASSWORD).locations(LOCATIONS.split(","))
                    .placeholders(Map.of("app_user", "epl_app", "app_host", "%")).load().migrate();
            mysql = c;
        }
        return "jdbc:mysql://" + mysql.getHost() + ":" + mysql.getMappedPort(3306) + "/epl_management" + URL_PARAMS;
    }

    private static void execute(String url, String sql) {
        try (Connection con = DriverManager.getConnection(url, "root", ROOT_PASSWORD); Statement st = con.createStatement()) {
            st.execute(sql);
        } catch (SQLException e) {
            throw new IllegalStateException("Test database set-up failed: " + sql, e);
        }
    }

    /** A root connection for tests that check the database rights themselves. */
    public static Connection rootConnection() throws SQLException {
        return DriverManager.getConnection(start(), "root", ROOT_PASSWORD);
    }
}
