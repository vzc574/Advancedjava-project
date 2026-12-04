-- =====================================================================
--  Check the rights of the application user (run as root; read-only).
--    mysql -u root -p epl_management < db/verify_grants.sql
--  Expected: section 2 lists the INSERT-ONLY tables (audit_log, incomes, income_reversals, expense_payments,
--  ...), section 3 shows NO rows (no global or database-wide UPDATE / DELETE / DROP / ALTER / GRANT for epl_app).
-- =====================================================================

-- 1. Every grant of the user
SHOW GRANTS FOR 'epl_app'@'localhost';

-- 2. Per table: what epl_app may do beyond SELECT + INSERT ('-' = not allowed)
SELECT t.table_name                                                          AS table_name,
       IF(SUM(p.privilege_type = 'UPDATE') > 0 OR MAX(c.table_name) IS NOT NULL,
          IF(MAX(c.table_name) IS NOT NULL AND SUM(p.privilege_type = 'UPDATE') = 0,
             CONCAT('columns: ', MAX(c.cols)), 'UPDATE'), '-')               AS can_update,
       IF(SUM(p.privilege_type = 'DELETE') > 0, 'DELETE', '-')              AS can_delete,
       IF(COALESCE(SUM(p.privilege_type IN ('UPDATE','DELETE')), 0) = 0 AND MAX(c.table_name) IS NULL,
          'INSERT ONLY', '')                                                 AS note
FROM information_schema.tables t
LEFT JOIN information_schema.table_privileges p
       ON p.table_schema = t.table_schema AND p.table_name = t.table_name
      AND p.grantee = '''epl_app''@''localhost'''
LEFT JOIN (SELECT table_schema, table_name, GROUP_CONCAT(column_name ORDER BY column_name) AS cols
           FROM information_schema.column_privileges
           WHERE grantee = '''epl_app''@''localhost''' AND privilege_type = 'UPDATE'
           GROUP BY table_schema, table_name) c
       ON c.table_schema = t.table_schema AND c.table_name = t.table_name
WHERE t.table_schema = 'epl_management' AND t.table_type = 'BASE TABLE'
GROUP BY t.table_name
ORDER BY note DESC, t.table_name;

-- 3. Dangerous rights on the whole server or the whole database: must return NO rows
SELECT 'global' AS level, privilege_type FROM information_schema.user_privileges
 WHERE grantee = '''epl_app''@''localhost''' AND privilege_type <> 'USAGE'
UNION ALL
SELECT 'database', privilege_type FROM information_schema.schema_privileges
 WHERE grantee = '''epl_app''@''localhost''' AND table_schema = 'epl_management'
   AND privilege_type NOT IN ('SELECT', 'INSERT');

-- 4. Try it (as epl_app): both must fail with ERROR 1142 "... command denied to user 'epl_app'"
--    mysql -u epl_app -p epl_management -e "DELETE FROM audit_log WHERE id = -1"
--    mysql -u epl_app -p epl_management -e "UPDATE incomes SET amount = amount WHERE id = -1"
