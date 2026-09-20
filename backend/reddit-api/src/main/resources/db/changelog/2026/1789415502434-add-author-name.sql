-- liquibase formatted sql logicalFilePath:classpath:/db/changelog/2026/1789415502434-add-author-name.sql
-- changeset kertuceitlyn:add-author-name
ALTER TABLE reddit.posts
    ADD COLUMN author_name VARCHAR(25) NOT NULL DEFAULT 'anonymous';
