package et.epl;

import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The database rights of the application user, on the Testcontainers MySQL (rights from the Flyway callback
 * db/migration/afterMigrateApplied.sql): finance and audit tables are INSERT ONLY, nothing can be dropped.
 */
class GrantsTest {

    /** Tables the application may only add rows to (corrections are new rows). */
    private static final List<String> INSERT_ONLY = List.of("audit_log", "incomes", "government_funding",
            "tv_distributions", "alert_reviews", "transfer_windows", "bids", "stock_movements", "ticket_settlements",
            "referee_ratings", "match_report_cards",
            // Stage 16B: medical documents, fitness tests, clearances and the medical access log
            "medical_documents", "fitness_tests", "medical_clearances", "medical_access_log",
            // Stage 17A: academy evaluations and the academy access log
            "academy_evaluations", "academy_access_log");

    private Connection app() throws SQLException {
        return DriverManager.getConnection(TestDatabase.start(), "epl_app", TestDatabase.APP_PASSWORD);
    }

    private static void denied(Statement st, String sql) {
        try {
            st.executeUpdate(sql);
            fail("epl_app was allowed to run: " + sql);
        } catch (SQLException e) {
            // 1142 = command denied to user, 1143 = column command denied
            assertTrue(e.getErrorCode() == 1142 || e.getErrorCode() == 1143,
                    sql + " failed for another reason: " + e.getErrorCode() + " " + e.getMessage());
        }
    }

    @Test
    void financeAndAuditTablesAreInsertOnly() throws Exception {
        try (Connection con = app(); Statement st = con.createStatement()) {
            for (String table : INSERT_ONLY) {
                // MySQL answers "denied" even for a table that does not exist: check that it exists first
                try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table)) {
                    assertTrue(rs.next(), table);
                }
                denied(st, "DELETE FROM " + table + " WHERE id = -1");
                denied(st, "UPDATE " + table + " SET id = id WHERE id = -1");
            }
        }
    }

    @Test
    void ratingsOnlyTheAdjustmentColumnsCanBeChanged() throws Exception {
        try (Connection con = app(); Statement st = con.createStatement()) {
            assertEquals(0, st.executeUpdate("UPDATE player_match_stats SET adjusted_rating = adjusted_rating WHERE id = -1"));
            denied(st, "UPDATE player_match_stats SET minutes_played = 0 WHERE id = -1");
            denied(st, "DELETE FROM clubs WHERE id = -1");
        }
    }

    /** Stage 15A: a ticket can only be scanned / cancelled; an order only changes status and payment data. */
    @Test
    void ticketsOnlyScanAndPaymentColumnsCanBeChanged() throws Exception {
        try (Connection con = app(); Statement st = con.createStatement()) {
            assertEquals(0, st.executeUpdate("UPDATE tickets SET status = 'USED', scanned_at = NOW(), gate = 'A' WHERE id = -1"));
            denied(st, "UPDATE tickets SET ticket_code = 'x' WHERE id = -1");
            denied(st, "UPDATE tickets SET order_id = 1 WHERE id = -1");
            denied(st, "DELETE FROM tickets WHERE id = -1");
            assertEquals(0, st.executeUpdate("UPDATE ticket_orders SET status = 'PAID', payment_reference = 'r' WHERE id = -1"));
            denied(st, "UPDATE ticket_orders SET total = 0 WHERE id = -1");
            denied(st, "UPDATE ticket_orders SET buyer_phone = 'x' WHERE id = -1");
            denied(st, "DELETE FROM ticket_orders WHERE id = -1");
            assertEquals(0, st.executeUpdate("UPDATE ticket_categories SET sold = sold WHERE id = -1"));
        }
    }

    /** Stage 17A: youth players keep name, birth date and birth certificate; nothing of the academy is deleted. */
    @Test
    void academyColumnRights() throws Exception {
        try (Connection con = app(); Statement st = con.createStatement()) {
            assertEquals(0, st.executeUpdate("UPDATE academy_players SET consent_given = TRUE, consent_date = CURDATE(), "
                    + "guardian_name_encrypted = NULL, status = 'LEFT' WHERE id = -1"));
            denied(st, "UPDATE academy_players SET date_of_birth = '2010-01-01' WHERE id = -1");
            denied(st, "UPDATE academy_players SET first_name = 'x' WHERE id = -1");
            denied(st, "UPDATE academy_players SET birth_document_path = 'x' WHERE id = -1");
            denied(st, "DELETE FROM academy_players WHERE id = -1");
            assertEquals(0, st.executeUpdate("UPDATE academy_history SET to_date = CURDATE() WHERE id = -1"));
            denied(st, "UPDATE academy_history SET person_key = 'x' WHERE id = -1");
            denied(st, "DELETE FROM academy_history WHERE id = -1");
            denied(st, "UPDATE academy_fraud_warnings SET detail = 'x' WHERE id = -1");
            denied(st, "DELETE FROM academy_fraud_warnings WHERE id = -1");
        }
    }

    /** Stage 16B: medical records - only the medical content can be corrected; never re-assigned or deleted. */
    @Test
    void medicalRecordColumnRights() throws Exception {
        try (Connection con = app(); Statement st = con.createStatement()) {
            assertEquals(0, st.executeUpdate("UPDATE medical_records SET diagnosis_encrypted = NULL, actual_return = NULL, "
                    + "updated_at = NOW() WHERE id = -1"));
            denied(st, "UPDATE medical_records SET player_id = 1 WHERE id = -1");
            denied(st, "UPDATE medical_records SET club_id = 1 WHERE id = -1");
            denied(st, "UPDATE medical_records SET created_by = 1 WHERE id = -1");
            denied(st, "DELETE FROM medical_records WHERE id = -1");
        }
    }

    /** Stage 16A: assignments are never deleted and keep referee / fee; integrity reports keep their content and reporter data. */
    @Test
    void refereeAndIntegrityColumnRights() throws Exception {
        try (Connection con = app(); Statement st = con.createStatement()) {
            assertEquals(0, st.executeUpdate("UPDATE referee_assignments SET status = 'REPLACED', fee_paid = TRUE, "
                    + "fee_reference = 'r' WHERE id = -1"));
            denied(st, "UPDATE referee_assignments SET referee_id = 1 WHERE id = -1");
            denied(st, "UPDATE referee_assignments SET fee = 0 WHERE id = -1");
            denied(st, "DELETE FROM referee_assignments WHERE id = -1");
            assertEquals(0, st.executeUpdate("UPDATE match_reports SET status = 'VERIFIED' WHERE id = -1"));
            denied(st, "UPDATE match_reports SET home_score = 0 WHERE id = -1");
            assertEquals(0, st.executeUpdate("UPDATE integrity_reports SET status = 'CLOSED', outcome_note = 'x' WHERE id = -1"));
            denied(st, "UPDATE integrity_reports SET description = 'x' WHERE id = -1");
            denied(st, "UPDATE integrity_reports SET reporter_contact_encrypted = NULL WHERE id = -1");
            denied(st, "DELETE FROM integrity_reports WHERE id = -1");
            assertEquals(0, st.executeUpdate("DELETE FROM referee_conflicts WHERE id = -1"));
        }
    }

    @Test
    void noStructureChangesAndNoRightsOutsideTheDatabase() throws Exception {
        try (Connection con = app(); Statement st = con.createStatement()) {
            denied(st, "DROP TABLE audit_log");
            denied(st, "ALTER TABLE incomes ADD COLUMN x INT");
            denied(st, "CREATE TABLE hack (id INT)");
            denied(st, "TRUNCATE TABLE audit_log");
        }
        try (Connection con = TestDatabase.rootConnection(); Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SELECT privilege_type FROM information_schema.user_privileges "
                     + "WHERE grantee = '''epl_app''@''%''' AND privilege_type <> 'USAGE'")) {
            List<String> global = new ArrayList<>();
            while (rs.next()) {
                global.add(rs.getString(1));
            }
            assertTrue(global.isEmpty(), "global rights of epl_app: " + global);
        }
    }

    @Test
    void normalWorkIsAllowed() throws Exception {
        try (Connection con = app(); Statement st = con.createStatement()) {
            assertEquals(0, st.executeUpdate("UPDATE wage_payments SET status = status WHERE id = -1"));
            assertEquals(0, st.executeUpdate("UPDATE expenses SET status = status WHERE id = -1"));
            assertEquals(0, st.executeUpdate("DELETE FROM news WHERE id = -1"));
            try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM audit_log")) {
                assertTrue(rs.next() && rs.getLong(1) > 0);
            }
        }
    }
}
