-- =====================================================================
--  Flyway callback: rights of the APPLICATION user, run after every migrate that applied at least one migration
--  (a new database, or a new V10__...). Runs as the Flyway user (FLYWAY_USER, needs GRANT OPTION on the database,
--  see db/create_database.sql). ${app_user} / ${app_host} come from spring.flyway.placeholders.*
--
--  The rights make most finance tables INSERT ONLY (no UPDATE / DELETE): corrections are new rows.
--  GRANT and REVOKE are repeatable, so running this file again changes nothing.
--  Check the result with db/verify_grants.sql.
-- =====================================================================


-- ---- rights from the old schema.sql
GRANT SELECT, INSERT ON ${flyway:database}.* TO '${app_user}'@'${app_host}';
GRANT UPDATE, DELETE ON ${flyway:database}.stadiums TO '${app_user}'@'${app_host}';
GRANT UPDATE, DELETE ON ${flyway:database}.clubs TO '${app_user}'@'${app_host}';
GRANT UPDATE, DELETE ON ${flyway:database}.players TO '${app_user}'@'${app_host}';
GRANT UPDATE, DELETE ON ${flyway:database}.users TO '${app_user}'@'${app_host}';
GRANT UPDATE ON ${flyway:database}.contracts TO '${app_user}'@'${app_host}';
GRANT UPDATE ON ${flyway:database}.wage_payments TO '${app_user}'@'${app_host}';
GRANT UPDATE ON ${flyway:database}.complaints TO '${app_user}'@'${app_host}';
GRANT UPDATE ON ${flyway:database}.expenses TO '${app_user}'@'${app_host}';
GRANT UPDATE, DELETE ON ${flyway:database}.budgets TO '${app_user}'@'${app_host}';
GRANT UPDATE, DELETE ON ${flyway:database}.sponsorship_contracts TO '${app_user}'@'${app_host}';
GRANT UPDATE ON ${flyway:database}.commercial_payments TO '${app_user}'@'${app_host}';
GRANT UPDATE, DELETE ON ${flyway:database}.ad_spaces TO '${app_user}'@'${app_host}';
GRANT UPDATE, DELETE ON ${flyway:database}.fixtures TO '${app_user}'@'${app_host}';
GRANT UPDATE, DELETE ON ${flyway:database}.discipline_records TO '${app_user}'@'${app_host}';
GRANT UPDATE, DELETE ON ${flyway:database}.stadium_bookings TO '${app_user}'@'${app_host}';
GRANT UPDATE ON ${flyway:database}.trips TO '${app_user}'@'${app_host}';
GRANT UPDATE ON ${flyway:database}.hotel_bookings TO '${app_user}'@'${app_host}';
GRANT UPDATE ON ${flyway:database}.transport_bookings TO '${app_user}'@'${app_host}';
GRANT UPDATE ON ${flyway:database}.per_diems TO '${app_user}'@'${app_host}';
GRANT UPDATE, DELETE ON ${flyway:database}.meal_plans TO '${app_user}'@'${app_host}';
GRANT UPDATE ON ${flyway:database}.inventory_items TO '${app_user}'@'${app_host}';
GRANT UPDATE, DELETE ON ${flyway:database}.agents TO '${app_user}'@'${app_host}';
GRANT UPDATE ON ${flyway:database}.transfer_listings TO '${app_user}'@'${app_host}';
GRANT UPDATE ON ${flyway:database}.transfers TO '${app_user}'@'${app_host}';

-- ---- rights from the old migration_v2.sql
GRANT UPDATE (adjusted_rating, adjustment_reason) ON ${flyway:database}.player_match_stats TO '${app_user}'@'${app_host}';
GRANT DELETE ON ${flyway:database}.match_goals TO '${app_user}'@'${app_host}';
GRANT DELETE ON ${flyway:database}.player_awards TO '${app_user}'@'${app_host}';
GRANT DELETE ON ${flyway:database}.club_trophies TO '${app_user}'@'${app_host}';
GRANT UPDATE ON ${flyway:database}.player_club_history TO '${app_user}'@'${app_host}';

-- ---- rights from the old migration_v4.sql
GRANT SELECT, INSERT, UPDATE, DELETE ON ${flyway:database}.news TO '${app_user}'@'${app_host}';

-- ---- rights from the old migration_v7.sql
GRANT SELECT, INSERT ON ${flyway:database}.transfer_windows TO '${app_user}'@'${app_host}';
REVOKE DELETE ON ${flyway:database}.agents FROM '${app_user}'@'${app_host}';

-- ---- rights from the old migration_v8.sql
GRANT DELETE ON ${flyway:database}.match_goals TO '${app_user}'@'${app_host}';
GRANT UPDATE, DELETE ON ${flyway:database}.discipline_records TO '${app_user}'@'${app_host}';
GRANT DELETE ON ${flyway:database}.player_match_stats TO '${app_user}'@'${app_host}';
GRANT SELECT, INSERT ON ${flyway:database}.alert_reviews TO '${app_user}'@'${app_host}';
REVOKE DELETE ON ${flyway:database}.clubs FROM '${app_user}'@'${app_host}';

-- ---- rights from the old migration_v9.sql
GRANT SELECT, INSERT, UPDATE ON ${flyway:database}.system_settings TO '${app_user}'@'${app_host}';
GRANT SELECT, INSERT, UPDATE ON ${flyway:database}.club_profile_requests TO '${app_user}'@'${app_host}';

-- ---- V10 (Stage 13): admin/trophies edits trophy names and descriptions
GRANT UPDATE ON ${flyway:database}.trophies TO '${app_user}'@'${app_host}';

-- ---- V11 (Stage 15A): ticketing
--  categories: price / seats can be changed (and sold raised) by the home club; unsold categories can be removed
GRANT UPDATE, DELETE ON ${flyway:database}.ticket_categories TO '${app_user}'@'${app_host}';
--  orders: only the payment and status columns change (buyer, amounts and dates never)
GRANT UPDATE (status, payment_method, payment_reference, confirmed_by, paid_at) ON ${flyway:database}.ticket_orders TO '${app_user}'@'${app_host}';
--  tickets: only scanning and cancelling
GRANT UPDATE (status, scanned_at, scanned_by, gate) ON ${flyway:database}.tickets TO '${app_user}'@'${app_host}';
--  ticket_settlements: INSERT ONLY (the SELECT, INSERT on the whole database above)

-- ---- V12 (Stage 16A): referees and integrity reporting
GRANT UPDATE (grade, home_city, status) ON ${flyway:database}.referees TO '${app_user}'@'${app_host}';
GRANT DELETE ON ${flyway:database}.referee_conflicts TO '${app_user}'@'${app_host}';
--  assignments: never deleted (history of every change, alert on late changes); only status, response, fee payment, publication
GRANT UPDATE (status, decline_reason, responded_at, fee_paid, fee_reference, fee_paid_at, published) ON ${flyway:database}.referee_assignments TO '${app_user}'@'${app_host}';
--  match reports: only the admin's verification; cards are insert only
GRANT UPDATE (status, verified_by, verified_at) ON ${flyway:database}.match_reports TO '${app_user}'@'${app_host}';
--  integrity reports: only status and outcome change; never deleted
GRANT UPDATE (status, outcome_note, updated_at) ON ${flyway:database}.integrity_reports TO '${app_user}'@'${app_host}';
--  referee_ratings: INSERT ONLY (one rating per referee and match)

-- ---- V13 (Stage 16B): medical records (most sensitive data)
--  records: the medical content can be corrected (UPDATE); never deleted (retention review is manual)
GRANT UPDATE (body_part, severity, diagnosis_encrypted, treatment_encrypted, expected_return, actual_return, updated_at)
    ON ${flyway:database}.medical_records TO '${app_user}'@'${app_host}';
--  medical_documents, fitness_tests, medical_clearances, medical_access_log: INSERT ONLY

-- ---- V14 (Stage 17A): youth academy (minors' data)
GRANT UPDATE (team_id, guardian_name_encrypted, guardian_phone_encrypted, school_name, position, status, consent_given,
              consent_date, consent_document_path, promoted_player_id)
    ON ${flyway:database}.academy_players TO '${app_user}'@'${app_host}';
GRANT UPDATE (head_coach_id) ON ${flyway:database}.academy_teams TO '${app_user}'@'${app_host}';
GRANT UPDATE (opponent, score) ON ${flyway:database}.academy_sessions TO '${app_user}'@'${app_host}';
GRANT UPDATE (present) ON ${flyway:database}.academy_attendance TO '${app_user}'@'${app_host}';
GRANT UPDATE (to_date) ON ${flyway:database}.academy_history TO '${app_user}'@'${app_host}';
GRANT UPDATE (reviewed_by, reviewed_at, review_note) ON ${flyway:database}.academy_fraud_warnings TO '${app_user}'@'${app_host}';
--  academy_evaluations and academy_access_log: INSERT ONLY; nothing of the academy is deleted
