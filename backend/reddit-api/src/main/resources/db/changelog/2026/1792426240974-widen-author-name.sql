-- liquibase formatted sql logicalFilePath:classpath:/db/changelog/2026/1792426240974-widen-author-name.sql
-- changeset edgar.selihov:widen-author-name
ALTER TABLE reddit.posts ALTER COLUMN author_name TYPE VARCHAR(255);
