-- liquibase formatted sql logicalFilePath:classpath:/db/changelog/2026/1789897265000-add-anonymous-column.sql
-- changeset simonmanuel:add-anonymous-column
ALTER TABLE reddit.posts ADD COLUMN anonymous BOOLEAN DEFAULT FALSE;
