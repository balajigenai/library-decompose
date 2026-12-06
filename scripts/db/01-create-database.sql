-- Run once as a PostgreSQL superuser:  psql -U postgres -f scripts/db/01-create-database.sql
-- Change the password before using this anywhere but a laptop.
CREATE ROLE jarrecon LOGIN PASSWORD 'jarrecon';
CREATE DATABASE jarrecon OWNER jarrecon ENCODING 'UTF8';
\connect jarrecon
GRANT ALL ON SCHEMA public TO jarrecon;
