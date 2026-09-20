-- liquibase formatted sql logicalFilePath:classpath:/db/changelog/2026/1789897263347-change-post-table-allow-null-body.sql
-- changeset edgar.selihov:change-post-table-allow-null-body
ALTER TABLE reddit.posts ALTER COLUMN body DROP NOT NULL;
