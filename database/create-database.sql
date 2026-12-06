-- One-time setup for a locally installed MySQL 8+ (not needed with compose.yaml).
-- Run as an administrative user, e.g.:  mysql -u root -p < database/create-database.sql
-- Replace the password below with the DB_PASSWORD value from your .env file.
-- Tables are NOT created here: Flyway migrations in
-- backend/src/main/resources/db/migration run automatically when the backend starts.

CREATE DATABASE IF NOT EXISTS evshare
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

CREATE USER IF NOT EXISTS 'evshare'@'localhost' IDENTIFIED BY 'change-me-local-password';
GRANT ALL PRIVILEGES ON evshare.* TO 'evshare'@'localhost';
FLUSH PRIVILEGES;
