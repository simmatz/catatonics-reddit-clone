-- liquibase formatted sql logicalFilePath:classpath:/db/changelog/2026/1792340000000-add-is-private-to-posts.sql
-- changeset kertuceitlyn:add-is-private-to-posts

ALTER TABLE reddit.posts
ADD COLUMN is_private BOOLEAN NOT NULL DEFAULT FALSE;
