package et.epl;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Starts the whole application against the real database.
 * Passing means: MySQL is reachable, and every entity matches schema.sql (ddl-auto=validate).
 */
@SpringBootTest
class EplManagementApplicationTests {

    @Test
    void contextLoads() {
    }
}
