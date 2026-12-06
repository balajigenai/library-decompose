-- DEV ONLY: wipes everything, including Flyway history, so the app recreates the schema on next start.
-- Stop the application first.  psql -U jarrecon -d jarrecon -f scripts/db/99-reset-dev.sql
DROP SCHEMA public CASCADE;
CREATE SCHEMA public;
