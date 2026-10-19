-- liquibase formatted sql logicalFilePath:classpath:/db/changelog/2026/1792426300000-anonymous-not-null.sql
-- changeset edgar.selihov:anonymous-not-null
UPDATE reddit.posts SET anonymous = FALSE WHERE anonymous IS NULL;
ALTER TABLE reddit.posts ALTER COLUMN anonymous SET NOT NULL;
