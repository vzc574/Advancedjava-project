# Old SQL scripts (history only, do NOT run them)

`schema.sql` and `migration_v2.sql` … `migration_v9.sql` are the scripts of Stages 1–12A. Since Stage 12B the
database is created and changed ONLY by Flyway:

| Old file | Now |
|---|---|
| schema.sql (tables) | `src/main/resources/db/migration/V1__schema.sql` |
| migration_v2 … v9 (tables, reference data) | `V2__…` … `V9__…` in the same folder |
| demo rows of every file | `src/main/resources/db/demo/V9_1__demo_data.sql` (dev and test profiles only) |
| CREATE USER / GRANT / REVOKE | `db/grants.sql` (run by root after Flyway) |

A database created with these scripts is recognised by Flyway (baseline at version 9, or 9.1 in the dev profile)
and nothing is run again. See docs/DEPLOYMENT.md.
